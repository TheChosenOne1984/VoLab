package de.volab.app.domain.sync

import de.volab.app.domain.ai.BaseUrlPolicy
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element

/**
 * WebDAV with OkHttp (Nextcloud, ownCloud, IServ, …): PROPFIND to list, GET, PUT, MKCOL, DELETE, with Basic auth.
 * Nothing is logged (no logging interceptor). Only HTTPS, or HTTP to an address in the local network.
 */
class OkHttpWebDav internal constructor(
    baseUrl: String,
    user: String,
    password: String,
    folder: String,
    private val client: OkHttpClient,
) : WebDav {
    private val auth = Credentials.basic(user, password, Charsets.UTF_8)
    private val folderUrl = baseUrl.trim().trimEnd('/') + "/" + folder + "/"
    private val allowed = BaseUrlPolicy.isAllowed(baseUrl)

    override suspend fun list(): List<RemoteFile> {
        val body = PROPFIND_BODY.toRequestBody(XML)
        return call(request(folderUrl).method("PROPFIND", body).header("Depth", "1")) { r ->
            when (r.code) {
                207 -> parse(r.body.bytes())
                else -> fail(r.code)
            }
        }
    }

    override suspend fun get(name: String): ByteArray = call(request(fileUrl(name)).get()) { r ->
        if (r.code != 200) fail(r.code)
        if (r.body.contentLength() > SyncFiles.MAX_PLAIN) throw SyncError.Format()
        r.body.bytes()
    }

    override suspend fun put(name: String, bytes: ByteArray) = call(request(fileUrl(name)).put(bytes.toRequestBody(BINARY))) { r ->
        if (r.code !in 200..299) fail(r.code)
    }

    override suspend fun makeFolder() = call(request(folderUrl).method("MKCOL", null as RequestBody?)) { r ->
        // 405: the folder is there already.
        if (r.code !in 200..299 && r.code != 405) fail(if (r.code == 409) 404 else r.code)
    }

    override suspend fun delete(name: String) = call(request(fileUrl(name)).delete()) { r ->
        if (r.code !in 200..299 && r.code != 404) fail(r.code)
    }

    private fun fileUrl(name: String): String {
        require(SyncFiles.isDeviceFile(name))
        return folderUrl + name
    }

    private fun request(url: String) = Request.Builder().url(url).header("Authorization", auth)

    private suspend fun <T> call(builder: Request.Builder, handle: (Response) -> T): T = withContext(Dispatchers.IO) {
        if (!allowed) throw SyncError.Address()
        val request = try {
            builder.build()
        } catch (_: IllegalArgumentException) {
            throw SyncError.Address()
        }
        try {
            client.newCall(request).execute().use(handle)
        } catch (e: SyncError) {
            throw e
        } catch (_: IOException) {
            throw SyncError.Network()
        }
    }

    private fun fail(code: Int): Nothing = throw when (code) {
        401 -> SyncError.Auth()
        404 -> SyncError.NotFound()
        else -> SyncError.Server(code)
    }

    companion object {
        private val XML = "application/xml; charset=utf-8".toMediaType()
        private val BINARY = "application/octet-stream".toMediaType()
        private const val DAV = "DAV:"
        private const val PROPFIND_BODY =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/><d:resourcetype/></d:prop></d:propfind>"""

        /** Files (not folders) of a PROPFIND answer: last path segment of each href and its ETag. */
        internal fun parse(xml: ByteArray): List<RemoteFile> {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                // No DTDs or external entities from the server.
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                isExpandEntityReferences = false
            }
            val doc = try {
                factory.newDocumentBuilder().parse(ByteArrayInputStream(xml))
            } catch (_: Exception) {
                throw SyncError.Format()
            }
            val responses = doc.getElementsByTagNameNS(DAV, "response")
            val result = ArrayList<RemoteFile>()
            for (i in 0 until responses.length) {
                val response = responses.item(i) as Element
                val href = response.first("href")?.textContent?.trim() ?: continue
                if (response.first("collection") != null) continue
                val name = URLDecoder.decode(href.trimEnd('/').substringAfterLast('/'), "UTF-8")
                val etag = response.first("getetag")?.textContent?.trim()?.takeIf { it.isNotEmpty() }
                result += RemoteFile(name, etag)
            }
            return result
        }

        private fun Element.first(local: String): Element? = getElementsByTagNameNS(DAV, local).item(0) as? Element

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}

@Singleton
class OkHttpWebDavFactory internal constructor(private val client: OkHttpClient) : WebDavFactory {
    @Inject constructor() : this(OkHttpWebDav.defaultClient())

    override fun create(url: String, user: String, password: String, folder: String): WebDav =
        OkHttpWebDav(url, user, password, folder, client)
}
