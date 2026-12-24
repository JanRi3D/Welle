package me.ri3d.welle.net

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream

/**
 * Reads the documents in which broadcasters describe their stations: SI (ETSI TS 102 818) and the older XSI. They can
 * have some megabytes, so nothing is kept but what Welle needs of the station that is just being read.
 *
 * [parser] must not care for namespaces: many documents use prefixes they never explain.
 */
internal class ServiceReader(private val parser: XmlPullParser, base: String) {
    private val base = Address.of(base)
    private val names = ArrayList<DabName>()
    private val logos = ArrayList<LogoLink>()
    private val streams = ArrayList<StreamLink>()

    /** This is a document about stations, even if it has none. */
    var isDocument = false
        private set

    /** Tells [each] station that is on DAB, one after the other. Those before a mistake or a missing end are told, too. */
    @Throws(IOException::class, XmlPullParserException::class)
    fun read(document: InputStream, each: (ServiceInfo) -> Unit) {
        try {
            // Lets a forgotten "&amp;" pass.
            parser.setFeature("http://xmlpull.org/v1/doc/features.html#relaxed", true)
        } catch (e: XmlPullParserException) {
            // Then a careless document ends there.
        }
        parser.setInput(document, null)
        var inService = false
        var isComplete = false
        while (true) when (parser.next()) {
            // The parser itself does not mind when a connection ended too early.
            XmlPullParser.END_DOCUMENT -> if (isComplete) return else throw XmlPullParserException("The end is missing")
            XmlPullParser.START_TAG -> when (tag()) {
                "serviceInformation" -> isDocument = true
                "service" -> {
                    names.clear()
                    logos.clear()
                    streams.clear()
                    inService = true
                }
                "multimedia" -> if (inService) logo()
                "bearer", "serviceID" -> if (inService) bearer()
            }
            XmlPullParser.END_TAG -> {
                if (tag() == "service") {
                    inService = false
                    if (names.isNotEmpty()) each(ServiceInfo(names.toList(), logos.distinct().sortedWith(LogoLink.bestFirst).take(LOGOS), streams.distinct()))
                }
                if (parser.depth == 1) isComplete = true
            }
        }
    }

    private fun tag() = parser.name.substringAfter(':')

    private fun value(name: String): String? = parser.getAttributeValue(null, name)?.trim()

    private fun number(name: String): Int = value(name)?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** XSI has another name for it. */
    private fun mime(): String = value("mimeValue") ?: value("mime").orEmpty()

    private fun logo() {
        val url = base?.resolve(value("url") ?: return)?.toString() ?: return
        if ("svg" in mime() || url.substringBefore('?').endsWith(".svg", ignoreCase = true)) return
        val (width, height) = when (value("type")) {
            "logo_colour_square", "logo_mono_square" -> 32 to 32
            "logo_colour_rectangle", "logo_mono_rectangle" -> 112 to 32
            else -> number("width") to number("height")
        }
        logos += LogoLink(url, width, height)
    }

    private fun bearer() {
        val id = value("id") ?: return
        when {
            id.startsWith("http", ignoreCase = true) -> {
                val url = Address.of(id)?.toString() ?: return
                val kind = StreamLink.kindOf(mime(), url) ?: return
                streams += StreamLink(url, kind, number("bitrate"))
            }
            id.startsWith("dab:", ignoreCase = true) -> DabName.read(id.substring(4))?.let(names::add)
            // The oldest documents leave the "dab:" out.
            ':' !in id -> DabName.read(id)?.let(names::add)
        }
    }

    private companion object {
        /** The best ones; the others are not worth keeping. */
        const val LOGOS = 4
    }
}
