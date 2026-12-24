package me.ri3d.welle.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaylistReaderTest {
    private fun read(text: String, base: String = "http://host/lists/all.m3u") =
        PlaylistReader.read(text, base)?.map { it.name to it.url }

    @Test fun readsM3u() = assertEquals(
        listOf(
            "Radio One" to "http://one/live",
            "" to "http://host/lists/two.mp3",
            "Rock, Pop & more" to "https://three/a?b=1",
        ),
        read("\uFEFF#EXTM3U\r\n#EXTINF:-1,Radio One\r\nhttp://one/live\r\n\r\n#comment\r\ntwo.mp3\r\n#EXTINF:0 , Rock, Pop & more\r\nhttps://three/a?b=1"),
    )

    @Test fun skipsQuotedAttributes() = assertEquals(
        listOf("Four" to "http://four/"),
        read("#EXTM3U x-tvg-url=\"a,b\"\n#EXTINF:-1 tvg-id=\"4\" group-title=\"Rock, Pop\",Four\n#EXTVLCOPT:network-caching=1000\nhttp://four"),
    )

    @Test fun aNameBelongsToOneEntryOnly() = assertEquals(
        listOf("One" to "http://one/", "" to "http://two/"),
        read("#EXTM3U\n#EXTINF:-1,One\nhttp://one\nhttp://two\n"),
    )

    @Test fun readsPls() = assertEquals(
        listOf("Groove (#1)" to "https://ice6/salad", "" to "http://host/lists/b.mp3", "Tenth" to "http://ten/"),
        read(
            "[Playlist]\nnumberofentries=3\nFile10=http://ten\nTitle10=Tenth\nfile1 = https://ice6/salad\nTitle1=Groove (#1)\n" +
                "Length1=-1\nFile2=b.mp3\nVersion=2\n",
        ),
    )

    @Test fun readsPlsWithoutItsFirstLine() = assertEquals(
        listOf("" to "http://one/a=b"),
        read("NumberOfEntries=1\nFile1=http://one/a=b\n"),
    )

    @Test fun leavesOutWhatIsNotOnTheWeb() {
        assertEquals(listOf("" to "http://a/"), read("#EXTM3U\nmms://b/c\nC:\\Music\\d.mp3\nhttp://a\n"))
        assertEquals(listOf("" to "http://a/"), read("#EXTM3U\nmusic/d.mp3\nhttp://a\n", base = ""))
        assertEquals(emptyList<Any>(), read("#EXTM3U\n"))
    }

    @Test fun readsBareAddresses() {
        assertEquals(listOf("" to "http://a/", "" to "https://b/c"), read("http://a\rhttps://b/c\r"))
        assertEquals(listOf("" to "http://a/"), read("# my stations\n\n  http://a  \n"))
    }

    @Test fun readsNoMoreThanItMust() {
        val long = PlaylistReader.read("#EXTM3U\n" + "http://h/a\n".repeat(400_000), "")!!
        assertEquals(49_999, long.size)
        assertEquals("a list of thousands", 7_000, PlaylistReader.read("#EXTM3U\n" + "#EXTINF:-1,Radio\nhttp://h/a\n\n".repeat(7_000), "")!!.size)
    }

    @Test fun knowsWhatIsNoPlaylist() {
        assertNull(read(""))
        assertNull(read("  \n \n"))
        assertNull(read("<html>\nhttp://a\n</html>"))
        assertNull(read("Hello\nWorld"))
        assertNull(read("#EXTM3U\n#EXT-X-TARGETDURATION:10\n#EXTINF:10,\na.ts\n"))
        assertNull(read("#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=64000\na.m3u8\n"))
    }
}
