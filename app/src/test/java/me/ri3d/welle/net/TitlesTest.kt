package me.ri3d.welle.net

import me.ri3d.welle.audio.RadioText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TitlesTest {
    private fun song(artist: String, title: String) = RadioText("$artist - $title", title, artist)

    @Test fun readsSongs() {
        assertEquals(song("Air", "La femme d'argent"), Titles.ofBlock("StreamTitle='Air - La femme d'argent';StreamUrl='http://x';\u0000\u0000"))
        assertEquals(song("The Fat Man", "Don't Stop"), Titles.ofBlock("StreamTitle='The Fat Man - Don't Stop';"))
        assertEquals(song("A", "B - C"), Titles.ofBlock("StreamTitle='A - B - C';"))
        assertEquals(song("Jay-Z", "99 Problems"), Titles.read("Jay-Z  -  99 Problems"))
    }

    @Test fun readsTexts() {
        assertEquals(RadioText("News at nine"), Titles.ofBlock("StreamTitle='News at nine';StreamUrl='';"))
        assertEquals(RadioText("Air"), Titles.ofBlock("StreamTitle='Air - ';"))
        assertEquals(RadioText("Kelly Watch the Stars"), Titles.ofBlock("StreamTitle=' - Kelly Watch the Stars';"))
        assertEquals(RadioText("99-Problems"), Titles.read("99-Problems"))
    }

    @Test fun knowsWhenThereIsNothing() {
        for (block in listOf("StreamTitle='';StreamUrl='';", "StreamTitle=' - ';", "StreamTitle='-';", "StreamUrl='http://x';", "", "\u0000\u0000", "StreamTitle='"))
            assertNull(block, Titles.ofBlock(block))
    }

    @Test fun leavesWhatIsMeantForPrograms() {
        assertNull(Titles.read("<?xml version=\"1.0\"?><RadioInfo><Table><DB_SONG_NAME>The One</DB_SONG_NAME></Table></RadioInfo>"))
        assertNull(Titles.read("{\"title\": \"The One\"}"))
        assertEquals("<PIG> - Everything", Titles.read("<PIG> - Everything")!!.text)
        for (line in listOf("adbreak_end", "Spot Block End", "Ads - Block", "9999999 - 9999999", "04.MP3", "2026")) assertNull(line, Titles.read(line))
        assertEquals(song("Smashing Pumpkins", "1979"), Titles.read("Smashing Pumpkins - 1979"))
        assertEquals(song("Кино", "Группа крови"), Titles.read("Кино - Группа крови"))
    }

    @Test fun readsOtherOrders() {
        assertEquals(
            song("Dire Straits", "So Far Away"),
            Titles.read("So Far Away~Dire Straits~~1985~~289~2026-12-24T02:19:28~2026-12-24T02:20:01~Virgin Radio Classic Rock~33.59~f632f583-1d3b"),
        )
        assertEquals(song("Sean Finn", "Pasilda [Remix]"), Titles.read("Sean Finn - Pasilda [Remix] - "))
        assertEquals(song("Prince", "Kiss"), Titles.read("Prince - Kiss.mp3"))
        assertEquals(RadioText("a~b"), Titles.read("a~b"))
    }

    @Test fun isQuickWithNonsense() {
        val start = System.nanoTime()
        for (word in listOf("a".repeat(60_000), "a=\"".repeat(20_000), "&".repeat(60_000), " ".repeat(60_000))) {
            Titles.read(word)
            Titles.song(word, word)
        }
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("$ms ms", ms < 1_000)
        assertEquals(500, Titles.read("a".repeat(60_000))!!.text.length)
    }

    @Test fun forgivesAMissingEnd() {
        assertEquals(song("A", "It's"), Titles.ofBlock("StreamTitle='A - It's'\u0000\u0000"))
        assertEquals(song("A", "B"), Titles.ofBlock("StreamTitle='A - B;\u0000"))
    }

    @Test fun decodesBothAlphabets() {
        assertEquals("Björk – Jóga", Titles.decode("Björk – Jóga".toByteArray()))
        assertEquals("Björk", Titles.decode("Björk".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("Don’t", Titles.decode(byteArrayOf('D'.code.toByte(), 'o'.code.toByte(), 'n'.code.toByte(), 0x92.toByte(), 't'.code.toByte())))
        assertEquals("ö", Titles.decode("xöx".toByteArray(), 1, 2))
    }

    @Test fun readsTheCharactersOfWebPages() {
        assertEquals(song("Simon & Garfunkel", "It's <all> right"), Titles.read("Simon &amp; Garfunkel - It&#039;s &lt;all&gt; right"))
        assertEquals(RadioText("AT&T & é"), Titles.read("AT&T &#38; &#xe9;"))
        assertEquals(RadioText("&lt;"), Titles.read("&amp;lt;"))
    }

    @Test fun readsBetweenTheMarksOfAdvertising() {
        assertEquals(
            song("Dua Lipa", "Levitating"),
            Titles.ofBlock("StreamTitle='Dua Lipa - text=\"Levitating\" song_spot=\"M\" MediaBaseId=\"2540862\" amgArtworkURL=\"null\" length=\"00:03:23\"';"),
        )
        assertEquals(
            song("Queen", "Don't Stop Me \"Now\""),
            Titles.read("title=\"Don't Stop Me \\\"Now\\\"\",artist=\"Queen\",url=\"song_spot=\\\"M\\\" MediaBaseId=\\\"1\\\"\""),
        )
        assertNull(Titles.read(" - text=\"Spot Block End\" song_spot=\"T\" spotInstanceId=\"-1\""))
        assertNull(Titles.read("Station - text=\"Commercial\" song_spot=\"F\""))
        assertEquals(RadioText("The Morning Show"), Titles.read("Elvis - text=\"The Morning Show\" song_spot=\"T\""))
    }
}
