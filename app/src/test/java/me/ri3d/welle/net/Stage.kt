package me.ri3d.welle.net

import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.data.Loop
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketException
import java.util.Collections
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger

/** A main thread whose time passes only when a test says so. The test is the main thread. */
internal class FakeLoop : Loop {
    private class Task(val at: Long, val action: () -> Unit, var isRest: Boolean)
    private class Posted(val action: () -> Unit, val isByLoader: Boolean)

    private val posted = ConcurrentLinkedQueue<Posted>()
    private val tasks = ArrayList<Task>()
    private var isByLoader = false

    @Volatile
    override var now = 5_000_000L
        private set

    override fun post(action: () -> Unit) {
        posted += Posted(action, Thread.currentThread().name == "Welle stream")
    }

    override fun later(ms: Long, action: () -> Unit): () -> Unit {
        val task = Task(now + ms, action, isByLoader)
        tasks += task
        return { tasks -= task }
    }

    /** A loader waits for time to pass. */
    val isRest get() = tasks.any { it.isRest }
    fun forgetRests() = tasks.forEach { it.isRest = false }

    fun runPosted(): Boolean {
        val next = posted.poll() ?: return false
        isByLoader = next.isByLoader
        next.action()
        isByLoader = false
        return true
    }

    /** Lets time pass up to a moment, but only until something happens. False if nothing did. */
    fun step(until: Long): Boolean {
        val task = tasks.filter { it.at <= until }.minByOrNull { it.at }
        now = maxOf(now, task?.at ?: until)
        if (task == null) return false
        tasks -= task
        task.action()
        return true
    }
}

/** A web that answers as a test wants it to. */
internal class FakeHttp(private val loop: Loop) : Http {
    class Question(val at: Long, val url: String, val headers: Map<String, String>)

    /** A body that is filled while it is read. */
    class Feed(vararg parts: ByteArray, private var isOver: Boolean = false) : InputStream() {
        private val parts = ArrayList(parts.asList())
        private var at = 0
        private var problem: IOException? = null

        /** Somebody has read everything and wants more. */
        var isHungry = false
            get() = synchronized(this) { field }
            private set

        fun send(vararg bytes: ByteArray) = change { parts += bytes }
        fun end() = change { isOver = true }
        fun fail() = change { problem = SocketException("Connection reset") }
        override fun close() = change { problem = problem ?: SocketException("Closed") }

        private fun change(what: () -> Unit) = synchronized(this) {
            what()
            isHungry = false
            (this as Object).notifyAll()
        }

        override fun read(): Int = throw AssertionError("One by one?")

        override fun read(into: ByteArray, from: Int, count: Int): Int = synchronized(this) {
            while (parts.isEmpty()) {
                problem?.let { throw it }
                if (isOver) return -1
                isHungry = true
                try {
                    (this as Object).wait()
                } catch (e: InterruptedException) {
                    throw InterruptedIOException()
                }
            }
            problem?.takeIf { it.message == "Closed" }?.let { throw it }
            val n = minOf(count, parts[0].size - at)
            System.arraycopy(parts[0], at, into, from, n)
            at += n
            if (at == parts[0].size) {
                parts.removeAt(0)
                at = 0
            }
            n
        }
    }

    val questions: MutableList<Question> = Collections.synchronizedList(ArrayList<Question>())
    val urls get() = synchronized(questions) { questions.map { it.url } }
    val open = AtomicInteger()

    @Volatile
    var feed: Feed? = null

    /** How each question is answered. */
    @Volatile
    var answer: (Question) -> Http.Reply = { throw IOException("Nobody there") }

    override fun get(url: String, headers: Map<String, String>, timeoutMs: Int): Http.Reply {
        val question = Question(loop.now, url, headers)
        questions += question
        return answer(question)
    }

    fun reply(body: Feed, type: String = "", status: Int = 200, address: String = "", headers: Map<String, String> = emptyMap()): Http.Reply {
        open.incrementAndGet()
        feed = body
        var isOpen = true
        val closer = Closeable {
            synchronized(body) {
                if (isOpen) open.decrementAndGet()
                isOpen = false
            }
            body.close()
        }
        return Http.Reply(status, headers + ("content-type" to type), body, address, closer)
    }

    fun reply(bytes: ByteArray, type: String = "", status: Int = 200, address: String = "", headers: Map<String, String> = emptyMap()) =
        reply(Feed(bytes, isOver = true), type, status, address, headers)

    fun reply(text: String, type: String = "", address: String = "") = reply(text.toByteArray(), type, address = address)
    fun refusal(status: Int) = reply("No".toByteArray(), "text/html", status)
}

/** Writes down what comes out of a stream. */
internal class Ears(private val loop: Loop) : Sink, WebStream.Listener {
    private val began = loop.now
    val events: MutableList<String> = Collections.synchronizedList(ArrayList<String>())
    val marks: MutableList<Int> = Collections.synchronizedList(ArrayList<Int>())
    val texts get() = synchronized(events) { events.filter { it.startsWith("text ") }.map { it.drop(5) } }
    var bytes = 0L

    /** The events of the listener, with the time in milliseconds since the beginning. */
    val told get() = synchronized(events) { events.filter { it[0].isDigit() } }

    override fun format(format: Format) = note("format ${format.codec} ${format.rate}")
    override fun frame(data: ByteArray) {
        marks += Made.mark(data)
    }

    override fun text(text: RadioText) = note("text ${text.text}")
    override fun slide(slide: Slide) = throw AssertionError()
    override fun startOver() = note("start over")

    override fun connected(info: StreamInfo) = note("${loop.now - began} connected $info")
    override fun lost() = note("${loop.now - began} lost")
    override fun failed() = note("${loop.now - began} failed")
    override fun loaded(bytes: Long) {
        this.bytes += bytes
    }

    private fun note(what: String) {
        events += what
    }
}

/** A [NetStream] between a made-up web and a made-up main thread. */
internal class Stage {
    val loop = FakeLoop()
    val web = FakeHttp(loop)

    @Volatile
    var networks = setOf("10.0.0.2")
    val stream = NetStream(web, loop) { networks }
    var ears = Ears(loop)
    private val began = loop.now

    /** When the questions came, in milliseconds since the beginning. */
    val times get() = synchronized(web.questions) { web.questions.map { it.at - began } }

    fun open(url: String, quality: me.ri3d.welle.data.Quality = me.ri3d.welle.data.Quality.MEDIUM) {
        loop.forgetRests()
        web.feed = null
        stream.open(url, quality, ears, ears)
        settle()
    }

    fun hold(on: Boolean) {
        loop.forgetRests()
        web.feed = null
        stream.hold = on
        if (!on) settle()
    }

    /** Waits until the loader has nothing left to do before time passes or something comes. */
    fun settle() {
        val limit = System.nanoTime() + 5_000_000_000
        while (true) {
            while (loop.runPosted()) Unit
            if (stream.hold || loop.isRest || web.feed?.isHungry == true || ears.told.lastOrNull()?.endsWith("failed") == true) {
                if (!loop.runPosted()) return
            }
            check(System.nanoTime() < limit) { "The loader does not come to rest: ${ears.events}" }
            Thread.yield()
        }
    }

    fun pass(ms: Long) {
        val until = loop.now + ms
        while (loop.step(until)) settle()
    }

    fun send(vararg bytes: ByteArray) {
        web.feed!!.send(*bytes)
        settle()
    }
}
