package de.volab.app.domain.sync

import de.volab.app.domain.ai.BaseUrlPolicy
import de.volab.app.domain.net.CleartextGuard
import de.volab.app.domain.net.CleartextNotLocalException
import de.volab.app.domain.net.ResponseTooBigException
import de.volab.app.domain.net.bytesAtMost
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    private val baseUrl = baseUrl.trim().trimEnd('/') + "/"
    private val folderUrl = this.baseUrl + folder + "/"
    private val allowed = BaseUrlPolicy.isAllowed(baseUrl)

    override suspend fun list(): List<RemoteFile> {
        val body = PROPFIND_BODY.toRequestBody(XML)
        return call(request(folderUrl).method("PROPFIND", body).header("Depth", "1")) { r ->
            when (r.code) {
                207 -> parseEntries(r.body.bytesAtMost(MAX_LISTING_BYTES)).filterNot { it.isFolder }.map { RemoteFile(it.name, it.etag) }
                else -> fail(r.code)
            }
        }
    }

    override suspend fun subfolders(): List<String> {
        val body = PROPFIND_BODY.toRequestBody(XML)
        return call(request(baseUrl).method("PROPFIND", body).header("Depth", "1")) { r ->
            if (r.code != 207) fail(r.code)
            val basePath = runCatching { java.net.URI(baseUrl).path }.getOrNull().orEmpty().trimEnd('/')
            parseEntries(r.body.bytesAtMost(MAX_LISTING_BYTES))
                .filter { it.isFolder && it.path.trimEnd('/') != basePath && !it.name.startsWith(".") && it.name.isNotBlank() }
                .map { it.name }
                .distinct()
                .take(MAX_SUGGESTIONS)
        }
    }

    override suspend fun get(name: String): ByteArray = call(request(fileUrl(name)).get()) { r ->
        if (r.code != 200) fail(r.code)
        r.body.bytesAtMost(SyncFiles.MAX_PLAIN.toLong())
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
        } catch (_: CleartextNotLocalException) {
            throw SyncError.Address()
        } catch (_: ResponseTooBigException) {
            throw SyncError.Format()
        } catch (_: IOException) {
            throw SyncError.Network()
        }
    }

    private fun fail(code: Int): Nothing = throw when (code) {
        // Redirects are not followed: a WebDAV folder does not redirect, a web page (login) does. Plain 200 to
        // PROPFIND is a web page too.
        in 300..399, 200 -> SyncError.NotWebDav()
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

        private const val MAX_SUGGESTIONS = 20

        /** A folder listing is a few KB; a huge answer is not a WebDAV folder of ours. */
        private const val MAX_LISTING_BYTES = 2L * 1024 * 1024

        internal data class Entry(val path: String, val name: String, val etag: String?, val isFolder: Boolean)

        /** Files (not folders) of a PROPFIND answer: last path segment of each href and its ETag. */
        internal fun parse(xml: ByteArray): List<RemoteFile> =
            parseEntries(xml).filterNot { it.isFolder }.map { RemoteFile(it.name, it.etag) }

        /** All entries of a PROPFIND answer: path, last path segment, ETag, folder or not. */
        internal fun parseEntries(xml: ByteArray): List<Entry> {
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
            val result = ArrayList<Entry>()
            for (i in 0 until responses.length) {
                val response = responses.item(i) as Element
                val href = response.first("href")?.textContent?.trim() ?: continue
                // href may be a full URL or a path; both are percent-encoded.
                val path = URLDecoder.decode(runCatching { java.net.URI(href).rawPath }.getOrNull() ?: href, "UTF-8")
                val name = path.trimEnd('/').substringAfterLast('/')
                val etag = response.first("getetag")?.textContent?.trim()?.takeIf { it.isNotEmpty() }
                result += Entry(path, name, etag, response.first("collection") != null)
            }
            return result
        }

        private fun Element.first(local: String): Element? = getElementsByTagNameNS(DAV, local).item(0) as? Element

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .addNetworkInterceptor(CleartextGuard)
            .followRedirects(false)
            .followSslRedirects(false)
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

    /** Short timeouts: these are guesses, a slow or missing host should not keep the user waiting. */
    private val probeClient by lazy {
        client.newBuilder().connectTimeout(PROBE_SECONDS, TimeUnit.SECONDS).readTimeout(PROBE_SECONDS, TimeUnit.SECONDS).build()
    }

    /**
     * PROPFIND (Depth 0) without a password to each address, all at once. WebDAV answers 207, or 401 with a login
     * challenge; web pages answer with a redirect or 200, missing paths with 404.
     */
    override suspend fun findWebDav(urls: List<String>): List<String> = coroutineScope {
        urls.map { url -> async(Dispatchers.IO) { url.takeIf { probe(it) } } }.awaitAll().filterNotNull()
    }

    private fun probe(url: String): Boolean {
        if (!BaseUrlPolicy.isAllowed(url)) return false
        val request = try {
            Request.Builder().url(url).method("PROPFIND", PROBE_BODY.toRequestBody(PROBE_XML)).header("Depth", "0").build()
        } catch (_: IllegalArgumentException) {
            return false
        }
        return try {
            probeClient.newCall(request).execute().use { r ->
                r.code == 207 || (r.code == 401 && r.header("WWW-Authenticate") != null)
            }
        } catch (_: IOException) {
            false
        }
    }

    private companion object {
        const val PROBE_SECONDS = 6L
        val PROBE_XML = "application/xml; charset=utf-8".toMediaType()
        const val PROBE_BODY =
            """<?xml version="1.0" encoding="utf-8"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
    }
}
