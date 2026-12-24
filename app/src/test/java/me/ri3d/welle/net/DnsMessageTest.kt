package me.ri3d.welle.net

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Random

class DnsMessageTest {
    private val station = "0.d210.10bc.de0.dab.radiodns.org"

    /** Writes the parts of messages the way servers do. */
    private class Paper {
        private val out = ByteArrayOutputStream()
        val size get() = out.size()

        fun short(value: Int) = apply {
            out.write(value shr 8)
            out.write(value)
        }

        /** The labels of a name, and then its end or a pointer to the rest. */
        fun name(name: String, rest: Int = -1) = apply {
            for (label in name.split('.').filter { it.isNotEmpty() }) {
                out.write(label.length)
                out.write(label.toByteArray())
            }
            if (rest < 0) out.write(0) else short(0xC000 or rest)
        }

        fun question(name: String, type: Int) = name(name).short(type).short(1)

        /** A record of the name at [owner], with what [data] writes. */
        fun record(owner: Int, type: Int, data: Paper.() -> Unit) = apply {
            val content = Paper().apply(data).bytes()
            name("", rest = owner).short(type).short(1).short(0).short(3600).short(content.size)
            out.write(content)
        }

        fun bytes(): ByteArray = out.toByteArray()
    }

    private fun message(id: Int, flags: Int, questions: Int, answers: Int) =
        Paper().apply { for (value in listOf(id, flags, questions, answers, 0, 0)) short(value) }

    private fun read(message: ByteArray, id: Int = 7, name: String = station, type: Int = DnsMessage.CNAME) =
        DnsMessage.answer(message, message.size, id, name, type)

    /** As it comes from a real server: the owner is a pointer to the question, the target ends with one. */
    private fun aliasAnswer(id: Int = 7, flags: Int = 0x8180): ByteArray {
        val org = 12 + station.length - "org".length
        return message(id, flags, 1, 1).question(station, DnsMessage.CNAME)
            .record(12, DnsMessage.CNAME) { name("dlf.rdns.deutschlandradio", rest = org) }.bytes()
    }

    @Test
    fun `asks the way servers want it`() {
        val expected = byteArrayOf(0x12, 0x34, 1, 0, 0, 1, 0, 0, 0, 0, 0, 0) +
            byteArrayOf(2) + "de".toByteArray() + byteArrayOf(3) + "org".toByteArray() + byteArrayOf(0, 0, 33, 0, 1)
        assertArrayEquals(expected, DnsMessage.question(0x1234, "de.org.", DnsMessage.SRV))
    }

    @Test
    fun `refuses to ask for what is no name`() {
        for (name in listOf("", "a..b", "x".repeat(64) + ".org", List(60) { "long" }.joinToString("."))) {
            try {
                DnsMessage.question(1, name, DnsMessage.CNAME)
                throw AssertionError("Asked for $name")
            } catch (e: IOException) {
                // As it should be.
            }
        }
    }

    @Test
    fun `follows pointers in names`() {
        val answer = read(aliasAnswer())!!
        assertTrue(answer.counts)
        val record = answer.records.single()
        assertEquals(station, record.owner)
        assertEquals("dlf.rdns.deutschlandradio.org", record.target)
    }

    @Test
    fun `reads services and skips what nobody asked for`() {
        val name = "_radioepg._tcp.dewdr.radiodns.ard.de"
        val message = message(9, 0x8180, 1, 3).question(name, DnsMessage.SRV)
            .record(12, DnsMessage.SRV) { short(0).short(100).short(80).name("epg.ard.de") }
            .record(12, 1) { short(0x0102).short(0x0304) }
            .record(12, DnsMessage.SRV) { short(5).short(0).short(8080).name("") }
        val records = read(message.bytes(), 9, name, DnsMessage.SRV)!!.records
        assertEquals(listOf("epg.ard.de" to 80, "" to 8080), records.map { it.target to it.port })
        assertEquals(listOf(0 to 100, 5 to 0), records.map { it.priority to it.weight })
    }

    @Test
    fun `takes only the answer to its own question`() {
        assertNull(read(aliasAnswer(), id = 8))
        assertNull(read(aliasAnswer(), name = "0.d220.10bc.de0.dab.radiodns.org"))
        assertNull(read(aliasAnswer(), type = DnsMessage.SRV))
        assertNull("a question is no answer", read(aliasAnswer(flags = 0x0100)))
        assertNotNull("capitals do not matter", read(aliasAnswer(), name = station.uppercase()))
    }

    @Test
    fun `knows when a server knows nothing`() {
        fun answer(flags: Int) = read(message(7, flags, 1, 0).question(station, DnsMessage.CNAME).bytes())!!
        assertTrue("there is no such name", answer(0x8183).counts)
        assertTrue("there is no such record", answer(0x8180).counts)
        assertFalse("it does not ask others for us", answer(0x8100).counts)
        assertFalse("it has a problem", answer(0x8182).counts)
        assertFalse("it refuses", read(message(7, 0x8105, 0, 0).bytes())!!.counts)
    }

    @Test
    fun `is not led in circles`() {
        fun begin() = message(7, 0x8180, 1, 1).question(station, DnsMessage.CNAME)
        fun withOwner(pointer: Int) = begin().record(pointer, DnsMessage.CNAME) { name("", rest = 12) }.bytes()

        val at = begin().size
        assertNotNull(read(withOwner(12)))
        assertNull("a pointer to itself", read(withOwner(at)))
        assertNull("a pointer forwards", read(withOwner(at + 12)))
        assertNull("a pointer out of the message", read(withOwner(0x3FFF)))

        // Backwards only, but over the same letters again and again.
        assertNull(read(begin().name("abc", rest = at).short(DnsMessage.CNAME).short(1).short(0).short(1).short(2).short(0xC00C).bytes()))
    }

    @Test
    fun `gives up on damaged answers without an exception`() {
        val whole = aliasAnswer()
        for (size in whole.indices) assertNull("$size bytes", DnsMessage.answer(whole, size, 7, station, DnsMessage.CNAME))
        val random = Random(1)
        repeat(30_000) {
            val bytes = whole.copyOf()
            repeat(1 + random.nextInt(4)) { bytes[random.nextInt(bytes.size)] = random.nextInt(256).toByte() }
            read(bytes)?.records?.forEach { assertTrue(it.target.length <= 255) }
        }
    }

    @Test
    fun `keeps what is there of a truncated answer`() {
        val whole = aliasAnswer(flags = 0x8380)
        val answer = DnsMessage.answer(whole, whole.size - 4, 7, station, DnsMessage.CNAME)!!
        assertTrue(answer.truncated)
        assertTrue(answer.records.isEmpty())
    }
}
