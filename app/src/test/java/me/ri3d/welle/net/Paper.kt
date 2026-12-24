package me.ri3d.welle.net

import android.content.SharedPreferences
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Source
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.lang.reflect.Proxy
import java.net.UnknownHostException
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamException
import javax.xml.stream.XMLStreamReader

/** The main thread of a test. What was posted happens in [run], and time only goes by in [pass]. */
internal class PaperLoop : Loop {
    private class Later(val at: Long, val action: () -> Unit)

    private val posted = ConcurrentLinkedQueue<() -> Unit>()
    private val later = ArrayList<Later>()

    override var now = 1_000_000L
        private set

    override fun post(action: () -> Unit) {
        posted += action
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val entry = Later(now + ms, action)
        later += entry
        return { later -= entry }
    }

    fun run() {
        while (true) (posted.poll() ?: return)()
    }

    fun pass(ms: Long) {
        val end = now + ms
        run()
        while (true) {
            val next = later.filter { it.at <= end }.minByOrNull { it.at } ?: break
            later -= next
            now = next.at
            next.action()
            run()
        }
        now = end
    }

    /** For work on real threads. */
    fun runUntil(isDone: () -> Boolean) {
        val end = System.nanoTime() + 5_000_000_000
        while (!isDone()) {
            check(System.nanoTime() < end) { "Nothing happened" }
            run()
            Thread.sleep(1)
        }
    }
}

/** A web that has nothing but its [pages]. */
internal class PaperWeb : Http {
    private val pages = HashMap<String, () -> Http.Reply>()
    val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    var isDown = false
    var open = 0

    fun put(url: String, body: ByteArray, type: String = "", status: Int = 200, headers: Map<String, String> = emptyMap(), address: String = url) {
        put(url) { reply(ByteArrayInputStream(body), type, status, headers, address) }
    }

    fun put(url: String, text: String) = put(url, text.toByteArray())

    fun put(url: String, page: () -> Http.Reply) {
        pages[url] = page
    }

    fun reply(body: InputStream, type: String = "", status: Int = 200, headers: Map<String, String> = emptyMap(), address: String = ""): Http.Reply {
        open++
        return Http.Reply(status, if (type.isEmpty()) headers else headers + ("content-type" to type), body, address) {
            open--
            body.close()
        }
    }

    override fun get(url: String, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
        asked += url
        if (isDown) throw UnknownHostException(url)
        return pages[url]?.invoke() ?: reply(ByteArrayInputStream(ByteArray(0)), status = 404)
    }
}

/** A name system that has nothing but [aliases] and [services]. */
internal class PaperNames : Names {
    val aliases = HashMap<String, String>()
    val services = HashMap<String, List<Names.Host>>()
    val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    var isDown = false

    override fun alias(name: String): String? {
        ask(name)
        return aliases[name]
    }

    override fun hosts(service: String): List<Names.Host> {
        ask(service)
        return services[service].orEmpty()
    }

    private fun ask(name: String) {
        asked += name
        if (isDown) throw Names.Silence()
    }
}

/** A settings file that only lives in memory. */
internal class PaperStore : SharedPreferences {
    val values = HashMap<String, Any?>()
    var writes = 0

    override fun getAll() = values
    override fun getString(key: String, default: String?) = values[key] as String? ?: default
    override fun getStringSet(key: String, default: Set<String>?) = default
    override fun getInt(key: String, default: Int) = values[key] as Int? ?: default
    override fun getLong(key: String, default: Long) = values[key] as Long? ?: default
    override fun getFloat(key: String, default: Float) = values[key] as Float? ?: default
    override fun getBoolean(key: String, default: Boolean) = values[key] as Boolean? ?: default
    override fun contains(key: String) = key in values
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) = Unit

    override fun edit() = object : SharedPreferences.Editor {
        private val next = HashMap(values)
        private fun put(key: String, value: Any?) = apply { next[key] = value }

        override fun putString(key: String, value: String?) = put(key, value)
        override fun putStringSet(key: String, value: Set<String>?) = put(key, value)
        override fun putInt(key: String, value: Int) = put(key, value)
        override fun putLong(key: String, value: Long) = put(key, value)
        override fun putFloat(key: String, value: Float) = put(key, value)
        override fun putBoolean(key: String, value: Boolean) = put(key, value)
        override fun remove(key: String) = apply { next.remove(key) }
        override fun clear() = apply { next.clear() }
        override fun commit(): Boolean {
            values.clear()
            values.putAll(next)
            writes++
            return true
        }

        override fun apply() {
            commit()
        }
    }
}

/** Java's own XML reader in the clothes of Android's, which is not there on the computer. */
internal fun paperParser(): XmlPullParser {
    var reader: XMLStreamReader? = null
    var depth = 0
    var isClosing = false
    return Proxy.newProxyInstance(XmlPullParser::class.java.classLoader, arrayOf(XmlPullParser::class.java)) { _, method, args ->
        try {
            when (method.name) {
                "setFeature" -> null
                "setInput" -> {
                    val factory = XMLInputFactory.newInstance()
                    factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, false)
                    factory.setProperty(XMLInputFactory.SUPPORT_DTD, false)
                    reader = factory.createXMLStreamReader(args[0] as InputStream)
                    null
                }
                "next" -> {
                    if (isClosing) depth--
                    val event = reader!!.next()
                    isClosing = event == XMLStreamReader.END_ELEMENT
                    if (event == XMLStreamReader.START_ELEMENT) depth++
                    when (event) {
                        XMLStreamReader.START_ELEMENT -> XmlPullParser.START_TAG
                        XMLStreamReader.END_ELEMENT -> XmlPullParser.END_TAG
                        XMLStreamReader.END_DOCUMENT -> XmlPullParser.END_DOCUMENT
                        else -> XmlPullParser.TEXT
                    }
                }
                "getDepth" -> depth
                "getName" -> reader!!.localName
                "getAttributeValue" -> (0 until reader!!.attributeCount).find { reader!!.getAttributeLocalName(it) == args[1] }?.let(reader!!::getAttributeValue)
                else -> throw UnsupportedOperationException(method.name)
            }
        } catch (e: XMLStreamException) {
            throw e.nestedException as? IOException ?: XmlPullParserException(e.message)
        }
    } as XmlPullParser
}

/** A DAB station of Germany that is on the air in the [ensembles]. */
internal fun dab(name: String, sid: Int, vararg ensembles: Int, ecc: Int = 0xE0, scids: Int = 0) =
    Station(Station.dabId(sid), name, Source.DAB, sid = sid, ecc = ecc, scids = scids, spots = ensembles.map { Spot(178_352, it, "") })
