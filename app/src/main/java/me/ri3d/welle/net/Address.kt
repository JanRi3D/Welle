package me.ri3d.welle.net

import java.net.IDN
import java.net.URLDecoder

/**
 * A web address in its parts. Stations use addresses that Android's own classes refuse, or read differently
 * from version to version: with spaces, with umlauts, with a question mark right after the host.
 */
internal class Address private constructor(
    val secure: Boolean,
    /** "name:password", or empty as in nearly all addresses. */
    val login: String,
    val host: String,
    val port: Int,
    /** Path and query, as they go to the server. */
    val path: String,
) {
    /** Host and port the way the server wants to be called. */
    val server: String
        get() {
            val name = if (':' in host) "[$host]" else host
            return if (port == usualPort(secure)) name else "$name:$port"
        }

    override fun toString() =
        (if (secure) "https://" else "http://") + (if (login.isEmpty()) "" else "$login@") + server + path

    /** Where a link in a document from here leads. Null if that is not on the web. */
    fun resolve(link: String): Address? {
        val to = link.trim()
        val document = path.substringBefore('?')
        return when {
            to.startsWith("//") -> of((if (secure) "https:" else "http:") + to)?.let(::withLogin)
            SCHEME.find(to) != null -> of(to)?.let(::withLogin)
            to.startsWith("/") -> at(to)
            to.startsWith("?") -> at(document + to)
            to.isEmpty() || to.startsWith("#") -> this
            else -> at(document.substringBeforeLast('/') + "/" + to)
        }
    }

    private fun at(path: String) = Address(secure, login, host, port, clean(path))

    /** The login is also good for other addresses on this server, and must not go to any other. */
    private fun withLogin(to: Address) =
        if (to.login.isEmpty() && to.secure == secure && to.host == host && to.port == port) at(to.path) else to

    /** The [login] as the server knows it. In an address, "%40" stands for "@". */
    val credentials: String
        get() = try {
            URLDecoder.decode(login.replace("+", "%2B"), "UTF-8")
        } catch (e: IllegalArgumentException) {
            login // The listener has typed a "%" that is meant to be one.
        }

    companion object {
        private val SCHEME = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")
        private const val NOT_AS_IS = "\"<>`{}"

        /** For messages. The whole address may have a password in it. */
        fun hostOf(text: String): String = of(text)?.host ?: "an address that is none"

        /** Null if this is no http or https address with a host. */
        fun of(text: String): Address? {
            val whole = text.trim()
            val secure = whole.startsWith("https://", ignoreCase = true)
            if (!secure && !whole.startsWith("http://", ignoreCase = true)) return null
            val rest = whole.substring(if (secure) 8 else 7)
            val end = rest.indexOfAny(charArrayOf('/', '?', '#', '\\')).let { if (it < 0) rest.length else it }
            val server = rest.substring(0, end)
            val name = server.substringAfterLast('@')
            // The colons of an IPv6 address stand between brackets.
            val colon = name.indexOf(':', name.indexOf(']') + 1)
            val port = if (colon < 0 || colon == name.lastIndex) usualPort(secure) else name.substring(colon + 1).toIntOrNull()
            if (port == null || port !in 1..65535) return null
            val host = ascii(if (colon < 0) name else name.substring(0, colon)) ?: return null
            return Address(secure, server.substringBeforeLast('@', ""), host, port, clean(rest.substring(end)))
        }

        private fun usualPort(secure: Boolean) = if (secure) 443 else 80

        private fun ascii(host: String): String? = try {
            val name = if (host.all { it < '\u0080' }) host else IDN.toASCII(host)
            name.removeSurrounding("[", "]").lowercase().takeIf { it.isNotEmpty() && it.none { c -> c <= ' ' } }
        } catch (e: IllegalArgumentException) {
            null
        }

        /** Without the part after "#" and without detours, and in characters that may be sent. */
        private fun clean(path: String): String {
            val asked = path.substringBefore('#').replaceFirst('\\', '/')
            return escape(straight(if (asked.startsWith("/")) asked else "/$asked"))
        }

        /** Walks the "." and ".." of a path. */
        private fun straight(path: String): String {
            val end = path.indexOf('?').let { if (it < 0) path.length else it }
            val steps = path.substring(0, end).split('/')
            if (steps.none { it == "." || it == ".." }) return path
            val way = ArrayList<String>()
            for ((i, step) in steps.withIndex()) {
                if (step == ".." && way.size > 1) way.removeAt(way.lastIndex)
                if (step != "." && step != "..") way += step else if (i == steps.lastIndex) way += ""
            }
            return way.joinToString("/") + path.substring(end)
        }

        private fun escape(path: String): String {
            if (path.all { it in '!'..'~' && it !in NOT_AS_IS }) return path
            val out = StringBuilder(path.length + 16)
            for (byte in path.toByteArray()) {
                val c = byte.toInt() and 0xff
                if (c in 0x21..0x7e && c.toChar() !in NOT_AS_IS) out.append(c.toChar())
                else out.append('%').append("0123456789ABCDEF"[c shr 4]).append("0123456789ABCDEF"[c and 15])
            }
            return out.toString()
        }
    }
}
