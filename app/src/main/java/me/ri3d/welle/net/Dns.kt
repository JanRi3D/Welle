package me.ri3d.welle.net

import android.content.Context
import java.io.DataInputStream
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Random

/** Looks up what the name system knows beyond plain addresses. All calls block. */
interface Names {
    /** The name that [name] is an alias for, or null when it is none. */
    @Throws(IOException::class)
    fun alias(name: String): String?

    /** Where a service such as "_radioepg._tcp.example.org" is offered, the preferred host first. */
    @Throws(IOException::class)
    fun hosts(service: String): List<Host>

    data class Host(val name: String, val port: Int)

    /** Nobody answered, so there is no network, or a very bad one. */
    class Silence : IOException("No name server answers")
}

/**
 * A small DNS client, because Android has no API for aliases (CNAME) and services (SRV) before version 10. It asks the
 * servers of the network, and public ones when those do not answer.
 */
class Dns internal constructor(private val servers: () -> List<InetAddress>) : Names {
    constructor(context: Context) : this({ NameServers.of(context) })

    private val random = Random()

    /** The server that answered last, and the servers there were to choose from. */
    @Volatile
    private var best: Pair<List<InetAddress>, InetAddress>? = null

    override fun alias(name: String): String? =
        ask(name, DnsMessage.CNAME).find { it.type == DnsMessage.CNAME && it.owner.equals(name, ignoreCase = true) }?.target

    override fun hosts(service: String): List<Names.Host> {
        var name = service
        repeat(MAX_DETOURS) {
            val records = ask(name, DnsMessage.SRV)
            val end = follow(records, name)
            val offers = records.filter { it.type == DnsMessage.SRV && it.owner.equals(end, ignoreCase = true) }
            if (offers.isNotEmpty() || end == name) {
                // An empty target says that the service is not offered.
                return offers.filter { it.target.isNotEmpty() && it.port != 0 }
                    .sortedWith(compareBy({ it.priority }, { -it.weight }))
                    .map { Names.Host(it.target, it.port) }
            }
            name = end
        }
        return emptyList()
    }

    /** Where the aliases in an answer lead to. */
    private fun follow(records: List<DnsMessage.Record>, start: String): String {
        var name = start
        repeat(MAX_DETOURS) {
            name = records.find { it.type == DnsMessage.CNAME && it.owner.equals(name, ignoreCase = true) }?.target ?: return name
        }
        return name
    }

    /** Asks one server after the other, twice if need be. While it waits for one, late answers of the others are welcome. */
    private fun ask(name: String, type: Int): List<DnsMessage.Record> {
        val id = random.nextInt(0x10000)
        val question = DnsMessage.question(id, name, type)
        val known = servers()
        val choice = (listOfNotNull(best?.takeIf { it.first == known }?.second) + known.take(3) + PUBLIC).distinct()
        val useless = HashSet<InetAddress>()
        var answered = false
        val socket = DatagramSocket()
        try {
            for (patience in PATIENCE_MS) for (server in choice) {
                if (server in useless) continue
                try {
                    socket.send(DatagramPacket(question, question.size, server, PORT))
                } catch (e: IOException) {
                    useless += server
                    continue
                }
                val end = System.nanoTime() + patience * 1_000_000L
                while (server !in useless) {
                    val packet = receive(socket, end) ?: break
                    if (packet.address !in choice || packet.port != PORT) continue
                    var answer = DnsMessage.answer(packet.data, packet.length, id, name, type) ?: continue
                    answered = true
                    if (answer.truncated) {
                        val whole = askOverTcp(packet.address, question)
                        answer = whole?.let { DnsMessage.answer(it, it.size, id, name, type) } ?: answer
                    }
                    if (answer.counts) {
                        best = known to packet.address
                        return answer.records
                    }
                    useless += packet.address
                }
            }
        } finally {
            socket.close()
        }
        throw if (answered) IOException("No name server knows $name") else Names.Silence()
    }

    private fun receive(socket: DatagramSocket, end: Long): DatagramPacket? {
        val left = (end - System.nanoTime()) / 1_000_000
        if (left <= 0) return null
        socket.soTimeout = left.toInt()
        val packet = DatagramPacket(ByteArray(MAX_SIZE), MAX_SIZE)
        return try {
            socket.receive(packet)
            packet
        } catch (e: SocketTimeoutException) {
            null
        }
    }

    /** For answers that do not fit into a packet. */
    private fun askOverTcp(server: InetAddress, question: ByteArray): ByteArray? {
        // Sockets are not Closeable on Android 4.
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(server, PORT), TCP_MS)
            socket.soTimeout = TCP_MS
            socket.getOutputStream().write(byteArrayOf((question.size shr 8).toByte(), question.size.toByte()) + question)
            val input = DataInputStream(socket.getInputStream())
            ByteArray(input.readUnsignedShort()).also(input::readFully)
        } catch (e: IOException) {
            null
        } finally {
            try {
                socket.close()
            } catch (e: IOException) {
                // It is of no use any more.
            }
        }
    }

    private companion object {
        const val PORT = 53
        const val MAX_SIZE = 4096
        const val MAX_DETOURS = 8
        const val TCP_MS = 3000
        val PATIENCE_MS = intArrayOf(1000, 1500)

        /** Quad9 and Cloudflare. */
        val PUBLIC: List<InetAddress> = listOf(byteArrayOf(9, 9, 9, 9), byteArrayOf(1, 1, 1, 1)).map(InetAddress::getByAddress)
    }
}
