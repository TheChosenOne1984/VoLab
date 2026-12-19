package de.volab.app.domain.sync

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class WebDavDiscoveryTest {
    @Test
    fun `IServ address of the web interface - webdav host comes first`() {
        val c = WebDavDiscovery.candidates("https://schule-beispiel.de/iserv/webdav/Files", "vorname.nachname")
        assertThat(c.first()).isEqualTo("https://webdav.schule-beispiel.de/")
        assertThat(c).containsAtLeast(
            "https://schule-beispiel.de/remote.php/dav/files/vorname.nachname/",
            "https://schule-beispiel.de/remote.php/webdav/",
            "https://schule-beispiel.de/webdav/",
        )
    }

    @Test
    fun `subdomain - webdav host of the parent domain too, www is dropped`() {
        assertThat(WebDavDiscovery.candidates("https://iserv.schule.de/", "a"))
            .containsAtLeast("https://webdav.iserv.schule.de/", "https://webdav.schule.de/").inOrder()
        assertThat(WebDavDiscovery.candidates("https://www.schule.de/", "a")).contains("https://webdav.schule.de/")
    }

    @Test
    fun `stays with the entered domain`() {
        val hosts = WebDavDiscovery.candidates("https://cloud.example.org/login", "anna").map { java.net.URI(it).host }
        assertThat(hosts.all { it.endsWith("example.org") }).isTrue()
    }

    @Test
    fun `user name is encoded, the entered address is not repeated`() {
        val c = WebDavDiscovery.candidates("https://cloud.example.org/webdav/", "anna maria@x")
        assertThat(c).contains("https://cloud.example.org/remote.php/dav/files/anna%20maria%40x/")
        assertThat(c).doesNotContain("https://cloud.example.org/webdav/")
    }

    @Test
    fun `webdav host itself - its root is tried, no webdav dot webdav`() {
        val c = WebDavDiscovery.candidates("https://webdav.schule.de/Files/", "a")
        assertThat(c).contains("https://webdav.schule.de/")
        assertThat(c.none { it.contains("webdav.webdav.") }).isTrue()
    }

    @Test
    fun `no guesses for garbage or plain http on the internet`() {
        assertThat(WebDavDiscovery.candidates("kein link", "a")).isEmpty()
        assertThat(WebDavDiscovery.candidates("http://schule.de/", "a")).isEmpty()
    }

    @Test
    fun `local IP - only paths on the same address`() {
        val c = WebDavDiscovery.candidates("http://192.168.1.20/", "a")
        assertThat(c).isNotEmpty()
        assertThat(c.all { it.startsWith("http://192.168.1.20/") }).isTrue()
    }
}
