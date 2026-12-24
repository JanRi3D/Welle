package me.ri3d.welle.net

import java.io.ByteArrayOutputStream
import java.io.IOException

/** Questions to name servers and their answers as they go over the wire (RFC 1035, and RFC 2782 for services). */
internal object DnsMessage {
    const val CNAME = 5
    const val SRV = 33
    private const val INTERNET = 1

    private const val NO_ERROR = 0
    private const val NO_SUCH_NAME = 3

    /** [priority], [weight] and [port] are only there for services. */
    class Record(val owner: String, val type: Int, val target: String, val priority: Int, val weight: Int, val port: Int)

    class Answer(private val code: Int, private val recursive: Boolean, val truncated: Boolean, val records: List<Record>) {
        /** The server knows, even if it knows that there is nothing. Otherwise another one may know more. */
        val counts get() = code == NO_SUCH_NAME || code == NO_ERROR && (recursive || records.isNotEmpty())
    }

    @Throws(IOException::class)
    fun question(id: Int, name: String, type: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun short(value: Int) {
            out.write(value shr 8)
            out.write(value)
        }
        short(id)
        short(0x0100) // Please ask others, too.
        short(1)
        repeat(3) { short(0) }
        for (label in name.trimEnd('.').split('.')) {
            val bytes = label.toByteArray(Charsets.ISO_8859_1)
            if (bytes.size !in 1..63) throw IOException("No name: $name")
            out.write(bytes.size)
            out.write(bytes, 0, bytes.size)
        }
        out.write(0)
        if (out.size() > 12 + 255) throw IOException("Name too long: $name")
        short(type)
        short(INTERNET)
        return out.toByteArray()
    }

    /** Reads the first [size] bytes of a message. Null when it is damaged or answers another question. */
    fun answer(message: ByteArray, size: Int, id: Int, name: String, type: Int): Answer? {
        val reader = Reader(message, size)
        try {
            if (reader.short() != id) return null
            val flags = reader.short()
            val isAnswer = flags and 0xF800 == 0x8000
            val code = flags and 0xF
            val questions = reader.short()
            val answers = reader.short()
            reader.skip(4)
            if (!isAnswer) return null
            if (questions == 1) {
                if (!reader.name().equals(name.trimEnd('.'), ignoreCase = true)) return null
                if (reader.short() != type || reader.short() != INTERNET) return null
            } else if (questions != 0 || code == NO_ERROR) {
                // Only a server that refuses may leave the question out.
                return null
            }
            val truncated = flags and 0x0200 != 0
            val records = ArrayList<Record>()
            try {
                repeat(answers) { reader.record()?.let(records::add) }
            } catch (e: Damaged) {
                if (!truncated) return null
            }
            return Answer(code, flags and 0x0080 != 0, truncated, records)
        } catch (e: Damaged) {
            return null
        }
    }

    private class Damaged : Exception()

    private class Reader(private val data: ByteArray, private val size: Int) {
        private var at = 0

        private fun byte(index: Int): Int = if (index < size) data[index].toInt() and 0xFF else throw Damaged()

        fun short(): Int = (byte(at) shl 8 or byte(at + 1)).also { at += 2 }

        fun skip(count: Int) {
            at += count
            if (at > size) throw Damaged()
        }

        /** A name may end with a pointer to an earlier place where the rest of it was written before. */
        fun name(): String {
            val name = StringBuilder()
            var place = at
            var jumped = false
            while (true) {
                val length = byte(place)
                if (length == 0) {
                    if (!jumped) at = place + 1
                    return name.toString()
                }
                if (length < 0x40) {
                    if (name.isNotEmpty()) name.append('.')
                    for (i in place + 1..place + length) name.append(byte(i).toChar())
                    // Pointers that lead in a circle over some letters end here, too.
                    if (name.length > 255) throw Damaged()
                    place += length + 1
                } else {
                    val target = length and 0x3F shl 8 or byte(place + 1)
                    if (length < 0xC0 || target >= place) throw Damaged()
                    if (!jumped) at = place + 2
                    jumped = true
                    place = target
                }
            }
        }

        /** Null for a kind of record nobody asked for. */
        fun record(): Record? {
            val owner = name()
            val type = short()
            val inInternet = short() == INTERNET
            skip(4) // How long it is valid.
            val length = short()
            val end = at + length
            if (end > size) throw Damaged()
            val record = when {
                !inInternet -> null
                type == CNAME -> Record(owner, type, name(), 0, 0, 0)
                type == SRV -> {
                    val priority = short()
                    val weight = short()
                    val port = short()
                    Record(owner, type, name(), priority, weight, port)
                }
                else -> null
            }
            if (record != null && at != end) throw Damaged()
            at = end
            return record
        }
    }
}
