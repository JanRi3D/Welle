package me.ri3d.welle.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressTest {
    private fun parts(text: String) = Address.of(text)!!.let { listOf(it.host, it.port, it.path) }

    @Test fun takesAnAddressApart() {
        assertEquals(listOf("ice1.somafm.com", 80, "/groovesalad-128-mp3"), parts("http://ice1.somafm.com/groovesalad-128-mp3"))
        assertEquals(listOf("host", 8000, "/;stream.mp3"), parts("http://host:8000/;stream.mp3"))
        assertEquals(listOf("host", 443, "/"), parts("HTTPS://Host"))
        assertEquals(listOf("host", 80, "/?sid=1"), parts(" http://host?sid=1 "))
        assertEquals(listOf("host", 80, "/"), parts("http://host:/"))
        assertEquals(listOf("::1", 8000, "/a"), parts("http://[::1]:8000/a"))
        assertTrue(Address.of("https://a")!!.secure)
        assertFalse(Address.of("http://a")!!.secure)
    }

    @Test fun refusesWhatIsNotOnTheWeb() {
        for (text in listOf("", "host/stream", "rtsp://host/a", "mms://host", "http://", "http:///a", "http://host:x/", "http://host:70000/", "http://a b/", "C:\\Music\\a.mp3"))
            assertNull(text, Address.of(text))
    }

    @Test fun writesWhatMayBeSent() {
        assertEquals("/a%20b/%C3%BC.mp3?x=%7B1%7D&y=50%25", Address.of("http://h/a b/ü.mp3?x={1}&y=50%25#top")!!.path)
        assertEquals("/~acl=/*!hmac=a|b", Address.of("http://h/~acl=/*!hmac=a|b")!!.path)
        assertEquals("http://xn--mller-kva.de/", Address.of("http://müller.de")!!.toString())
        assertEquals("/a%0D%0AX:%201", Address.of("http://h/a\r\nX: 1")!!.path)
    }

    @Test fun keepsTheLogin() {
        val address = Address.of("http://me:pa@ss@host:81/live")!!
        assertEquals("me:pa@ss", address.login)
        assertEquals("host:81", address.server)
        assertEquals("http://me:pa@ss@host:81/live", address.toString())
        assertEquals("http://me:pa@ss@host:81/other", address.resolve("other").toString())
        assertEquals("", Address.of("http://host/a@b")!!.login)
    }

    @Test fun givesTheLoginToNobodyElse() {
        val address = Address.of("https://me:pass@host/live")!!
        fun login(link: String) = address.resolve(link)!!.login
        assertEquals("me:pass", login("https://host/other?a=b"))
        assertEquals("me:pass", login("//host:443/other"))
        assertEquals("", login("http://host/other"))
        assertEquals("", login("https://host:444/other"))
        assertEquals("", login("https://a.host/other"))
        assertEquals("you:too", login("https://you:too@host/other"))
        assertEquals("https://me:pass@host/other?a=b", address.resolve("https://host/other?a=b").toString())
    }

    @Test fun readsTheLogin() {
        fun login(text: String) = Address.of("http://$text@host/")!!.credentials
        assertEquals("me:pa@ss:wörd", login("me:pa%40ss%3Aw%C3%B6rd"))
        assertEquals("a+b:c d", login("a+b:c%20d"))
        assertEquals("me:100%", login("me:100%"))
        assertEquals("", Address.of("http://host/")!!.credentials)
    }

    @Test fun namesOnlyTheHost() {
        assertEquals("host", Address.hostOf("http://me:secret@host/live?token=1"))
        assertFalse("secret" in Address.hostOf("ftp://me:secret@host/"))
    }

    @Test fun followsLinks() {
        val from = Address.of("https://h:444/a/b/list.m3u8?token=x/y")!!
        fun to(link: String) = from.resolve(link).toString()
        assertEquals("https://h:444/a/b/64.m3u8", to("64.m3u8"))
        assertEquals("https://h:444/a/64.m3u8?q=../1", to("../64.m3u8?q=../1"))
        assertEquals("https://h:444/x", to("../../../x"))
        assertEquals("https://h:444/a/b/", to("."))
        assertEquals("https://h:444/a/", to(".."))
        assertEquals("https://h:444/c/d", to("/c/./d"))
        assertEquals("https://other/z", to("//other/z"))
        assertEquals("http://other/z", to("http://other/z"))
        assertEquals("https://h:444/a/b/list.m3u8?v=2", to("?v=2"))
        assertEquals("https://h:444/a/b/list.m3u8?token=x/y", to("#here"))
        assertNull(from.resolve("mailto:me@host"))
        assertEquals("http://h/live", Address.of("http://h")!!.resolve("live").toString())
    }

    @Test
    fun `what a listener types`() {
        assertEquals("https://example.org/live.m3u", WebSearch.address(" https://example.org/live.m3u "))
        assertEquals("http://example.org/live.m3u", WebSearch.address("example.org/live.m3u"))
        assertEquals("http://192.168.1.5:8000/live", WebSearch.address("192.168.1.5:8000/live"))
        assertEquals("https://search.example", WebSearch.address("search.example", "https://"))
        assertEquals("http://radio_host.example:8000/live", WebSearch.address("http://radio_host.example:8000/live"))
        assertEquals("http://nas/live", WebSearch.address("http://nas/live"))
        for (nonsense in listOf("", "  ", "jazz", "https://", "http:///live", "ftp://example.org/live", "two words", "jazz fm.de")) {
            assertNull(nonsense, WebSearch.address(nonsense))
        }
    }
}
