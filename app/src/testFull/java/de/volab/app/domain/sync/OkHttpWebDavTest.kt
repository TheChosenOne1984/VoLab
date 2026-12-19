package de.volab.app.domain.sync

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

/** The WebDAV client against a local mock server (no real network). */
class OkHttpWebDavTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun dav(base: String = server.url("/dav/files/anna/").toString()) =
        OkHttpWebDav(base, "anna", "pä55", "VoLab-ABCDEFGH", OkHttpWebDav.defaultClient())

    private fun response(code: Int, body: String = "") = MockResponse.Builder().code(code).body(body).build()

    private val multistatus = """<?xml version="1.0"?>
        <d:multistatus xmlns:d="DAV:">
          <d:response><d:href>/dav/files/anna/VoLab-ABCDEFGH/</d:href>
            <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
          <d:response><d:href>/dav/files/anna/VoLab-ABCDEFGH/abcdefghijklmnop.vls</d:href>
            <d:propstat><d:prop><d:getetag>"e1"</d:getetag><d:resourcetype/></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
          <d:response><d:href>/dav/files/anna/VoLab-ABCDEFGH/Notiz%20alt.txt</d:href>
            <d:propstat><d:prop><d:resourcetype/></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>
        </d:multistatus>"""

    @Test
    fun `list sends PROPFIND depth 1 with login and returns files only`() = runTest {
        server.enqueue(response(207, multistatus))
        val files = dav().list()
        assertThat(files).containsExactly(RemoteFile("abcdefghijklmnop.vls", "\"e1\""), RemoteFile("Notiz alt.txt", null))
        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("PROPFIND")
        assertThat(req.url.encodedPath).isEqualTo("/dav/files/anna/VoLab-ABCDEFGH/")
        assertThat(req.headers["Depth"]).isEqualTo("1")
        assertThat(req.headers["Authorization"]).isEqualTo(okhttp3.Credentials.basic("anna", "pä55", Charsets.UTF_8))
    }

    @Test
    fun `put, get, mkcol and delete`() = runTest {
        server.enqueue(response(201))
        server.enqueue(response(200, "abc"))
        server.enqueue(response(405))
        server.enqueue(response(404))
        dav().put("abcdefghijklmnop.vls", byteArrayOf(1, 2, 3))
        assertThat(String(dav().get("abcdefghijklmnop.vls"))).isEqualTo("abc")
        dav().makeFolder()
        dav().delete("abcdefghijklmnop.vls")
        val put = server.takeRequest()
        assertThat(put.method).isEqualTo("PUT")
        assertThat(put.body!!.toByteArray()).isEqualTo(byteArrayOf(1, 2, 3))
        assertThat(server.takeRequest().method).isEqualTo("GET")
        assertThat(server.takeRequest().method).isEqualTo("MKCOL")
        assertThat(server.takeRequest().method).isEqualTo("DELETE")
    }

    @Test
    fun `errors are mapped`() = runTest {
        server.enqueue(response(401))
        assertThrows(SyncError.Auth::class.java) { kotlinx.coroutines.runBlocking { dav().list() } }
        server.enqueue(response(404))
        assertThrows(SyncError.NotFound::class.java) { kotlinx.coroutines.runBlocking { dav().list() } }
        server.enqueue(response(409))
        assertThrows(SyncError.NotFound::class.java) { kotlinx.coroutines.runBlocking { dav().makeFolder() } }
        server.enqueue(response(507))
        val e =
            assertThrows(SyncError.Server::class.java) {
                kotlinx.coroutines.runBlocking { dav().put("abcdefghijklmnop.vls", ByteArray(1)) }
            }
        assertThat(e.code).isEqualTo("server_507")
        server.enqueue(response(207, "<not xml"))
        assertThrows(SyncError.Format::class.java) { kotlinx.coroutines.runBlocking { dav().list() } }
    }

    @Test
    fun `plain http outside the local network is refused before sending`() = runTest {
        assertThrows(SyncError.Address::class.java) { kotlinx.coroutines.runBlocking { dav("http://cloud.example.com/dav/").list() } }
        assertThat(server.requestCount).isEqualTo(0)
    }

    @Test
    fun `server-chosen names cannot leave the folder`() = runTest {
        assertThrows(IllegalArgumentException::class.java) { kotlinx.coroutines.runBlocking { dav().get("../../secret.vls") } }
    }

    @Test
    fun `no network becomes a network error`() = runTest {
        val port = server.port
        server.close()
        assertThrows(SyncError.Network::class.java) {
            kotlinx.coroutines.runBlocking { dav("http://localhost:$port/dav/").list() }
        }
    }

    @Test
    fun `a redirect to a login page is not followed and reported as not WebDAV`() = runTest {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/iserv/auth/login").build())
        assertThrows(SyncError.NotWebDav::class.java) { kotlinx.coroutines.runBlocking { dav().list() } }
        assertThat(server.requestCount).isEqualTo(1)
        server.enqueue(response(200, "<html>login</html>"))
        assertThrows(SyncError.NotWebDav::class.java) { kotlinx.coroutines.runBlocking { dav().list() } }
    }

    @Test
    fun `subfolders of the entered address, without itself and hidden ones`() = runTest {
        server.enqueue(
            response(
                207,
                """<?xml version="1.0"?>
                <d:multistatus xmlns:d="DAV:">
                  <d:response><d:href>/dav/files/anna/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                  <d:response><d:href>/dav/files/anna/Home/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                  <d:response><d:href>https://x.example/dav/files/anna/Eigene%20Dateien/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                  <d:response><d:href>/dav/files/anna/.trash/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
                  <d:response><d:href>/dav/files/anna/notes.txt</d:href><d:propstat><d:prop><d:resourcetype/></d:prop></d:propstat></d:response>
                </d:multistatus>""",
            ),
        )
        assertThat(dav().subfolders()).containsExactly("Home", "Eigene Dateien").inOrder()
        val req = server.takeRequest()
        assertThat(req.method).isEqualTo("PROPFIND")
        assertThat(req.url.encodedPath).isEqualTo("/dav/files/anna/")
    }

    @Test
    fun `probe finds WebDAV by its answer, without sending a password`() = runTest {
        val dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest) = when (request.url.encodedPath) {
                "/dav/" -> MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Basic realm=\"sabre/dav\"").build()
                "/multi/" -> response(207, multistatus)
                "/login/" -> MockResponse.Builder().code(302).addHeader("Location", "/iserv/login").build()
                "/page/" -> response(200, "<html></html>")
                "/plain401/" -> response(401)
                else -> response(404)
            }
        }
        server.dispatcher = dispatcher
        val urls = listOf("/login/", "/dav/", "/page/", "/missing/", "/multi/", "/plain401/").map { server.url(it).toString() }
        val found = OkHttpWebDavFactory(OkHttpWebDav.defaultClient()).findWebDav(urls)
        assertThat(found).containsExactly(server.url("/dav/").toString(), server.url("/multi/").toString()).inOrder()
        repeat(urls.size) {
            val req = server.takeRequest()
            assertThat(req.method).isEqualTo("PROPFIND")
            assertThat(req.headers["Authorization"]).isNull()
        }
    }
}
