package me.ri3d.welle.demo

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.os.Build
import me.ri3d.welle.audio.Codec
import me.ri3d.welle.audio.Format
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Sink
import me.ri3d.welle.dab.Tuner
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import java.nio.ByteBuffer
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * An adapter that does not exist, to try the whole app without one. It receives the stations of the
 * design, each with a chord of its own, and does what the computer says:
 *
 *     adb shell setprop debug.welle.tuner on      before Welle starts; "none", "denied" and "unsupported" are what it finds then
 *     adb shell am broadcast -a <package>.TUNER --es do lost
 *
 * lost, weak, strong: the reception. unplug, plug. traffic, over: rbb24 Inforadio has traffic news; "traffic Fritz": Fritz.
 * "only 7D" and "all": which channels can be received.
 */
class SimTuner(context: Context, private val loop: Loop, private var finds: String) : Tuner {
    private class Programme(val station: Station, val text: String, val art: Int, val number: Int)

    private val programmes = World(context).list.filter { !it.station.isWeb }.mapIndexed { i, entry -> Programme(numbered(entry.station), entry.text, entry.art, i) }
    private val sounds = HashMap<Int, List<ByteArray>>()

    /** The first station is on two frequencies, so that there is something to follow. */
    private val second = Spot(229072, 0x10A9, "rbb Brandenburg")

    /** With their real numbers, these stations are found on the internet, too. */
    private fun numbered(station: Station): Station {
        val sid = mapOf("Deutschlandfunk" to 0xD210, "Dlf Kultur" to 0xD220, "Dlf Nova" to 0xD230)[station.name] ?: return station
        return station.copy(id = Station.dabId(sid), sid = sid)
    }

    override var state = TunerState.NONE
        private set
    override var listener: Tuner.Listener? = null
    override val newsOn = LinkedHashSet<Int>()

    @Volatile private var level = 4
    @Volatile private var only = ""

    /** Stations send in the old format, which few devices can play. */
    @Volatile private var old = false
    @Volatile private var turn = 0
    private var next: () -> Unit = {}

    init {
        listenToTheComputer(context)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun listenToTheComputer(context: Context) {
        val commands = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = obey(intent.getStringExtra("do").orEmpty())
        }
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(commands, IntentFilter(context.packageName + ".TUNER"), Context.RECEIVER_EXPORTED)
        else context.registerReceiver(commands, IntentFilter(context.packageName + ".TUNER"))
    }

    private fun obey(command: String) {
        when (command) {
            "lost" -> level = 0
            "weak" -> level = 1
            "strong" -> level = 4
            "unplug" -> {
                halt()
                finds = "none"
                if (state != TunerState.NONE) become(TunerState.LOST)
            }
            "plug" -> {
                finds = "on"
                search()
            }
            "traffic" -> beginNews(programmes[3])
            "over" -> endNews()
            "all" -> only = ""
            "mp2" -> old = true
            "aac" -> old = false
            else -> when {
                command.startsWith("only ") -> only = command.substring(5)
                command.startsWith("traffic ") -> programmes.find { it.station.name == command.substring(8) }?.let(::beginNews)
            }
        }
    }

    private fun beginNews(from: Programme) {
        newsOn += from.station.sid
        listener?.trafficNews(from.station.sid, true)
    }

    private fun endNews() {
        val sids = newsOn.toList()
        newsOn.clear()
        for (sid in sids) listener?.trafficNews(sid, false)
    }

    private fun become(now: TunerState) {
        state = now
        listener?.tunerChanged(now)
    }

    override fun search() {
        if (state == TunerState.READY || state == TunerState.STARTING) return
        when (finds) {
            "none" -> become(TunerState.NONE)
            "unsupported" -> become(TunerState.UNSUPPORTED)
            "denied" -> {
                become(TunerState.ASKING)
                next = loop.later(3000) { become(TunerState.DENIED) }
            }
            else -> {
                become(TunerState.STARTING)
                next = loop.later(1500) { become(TunerState.READY) }
            }
        }
    }

    override fun release() {
        halt()
        state = TunerState.NONE
    }

    private fun halt() {
        turn++
        next()
        next = {}
    }

    override fun stop() = halt()

    override fun tune(station: Station, spot: Spot, sink: Sink) {
        halt()
        if (state != TunerState.READY) return
        val mine = turn
        val programme = programmes.find { it.station.id == station.id }
        tellSignal(spot)
        thread(name = "SimTuner") {
            val frames = programme?.let { synchronized(sounds) { sounds.getOrPut(it.number) { chord(it.number) } } } ?: return@thread
            Thread.sleep(600)
            var told = false
            val start = System.nanoTime()
            var count = 0
            while (turn == mine) {
                if (hears(spot)) {
                    if (!told) sink.format(if (old) OLD_FORMAT else FORMAT)
                    told = true
                    if (count % 47 == 0 && count / 47 % 12 == 1) sayWhatIsOn(programme, count / 47, sink)
                    // A weak signal loses some frames.
                    if (level > 1 || count % 50 > 20) sink.frame(frames[count % frames.size].copyOf())
                }
                count++
                val wait = start + count * FORMAT.frameUs * 1000 - System.nanoTime()
                if (wait > 0) Thread.sleep(wait / 1_000_000, (wait % 1_000_000).toInt())
            }
        }
    }

    private fun hears(spot: Spot) = level > 0 && (only.isEmpty() || Band.channel(spot.khz) == only)

    private fun tellSignal(spot: Spot) {
        next = loop.later(1000) {
            listener?.signal(if (hears(spot)) level else 0)
            tellSignal(spot)
        }
    }

    private fun sayWhatIsOn(programme: Programme, second: Int, sink: Sink) {
        val parts = programme.text.split(" – ")
        val line = if (second < 12) programme.text else "${programme.text} (${second / 12})"
        sink.text(if (parts.size == 2) RadioText(line, parts[1] + if (second < 12) "" else " ${second / 12}", parts[0]) else RadioText(line))
        sink.slide(Art.slide((programme.art + second / 12) % 6))
    }

    override fun scan(from: Int) {
        halt()
        step(from)
    }

    private fun step(index: Int) {
        if (index >= Band.channels.size) return listener?.scanDone() ?: Unit
        listener?.scanning(index)
        val khz = Band.channels[index].second
        val here = programmes.mapNotNull { programme ->
            val station = programme.station
            if (khz == second.khz && programme.number == 0) station.copy(spots = listOf(second)) else station.takeIf { it.spots.first().khz == khz }
        }.filter { hears(it.spots.first()) }
        next = loop.later(if (here.isEmpty()) 150 else 900) {
            here.forEach { listener?.found(it) }
            step(index + 1)
        }
    }

    override fun stopScan() = halt()

    /** Two seconds of sound, packed as AAC with headers. */
    private fun chord(number: Int): List<ByteArray> {
        val root = 110 * 2.0.pow(number * 2 / 12.0)
        val tones = listOf(root, root * 1.26, root * 1.5, root * 4, root * 12)
        val loud = .12 + number % 4 * .1
        val pcm = ShortArray(RATE * 2 * 2)
        for (i in 0 until RATE * 2) {
            val t = i / RATE.toDouble()
            val beat = .4 + .6 * (1 - t * 2 % 1)
            val value = tones.withIndex().sumOf { (n, f) -> sin(2 * PI * f * t) / (n + 1) } * loud * beat
            for (side in 0..1) pcm[2 * i + side] = (value.coerceIn(-1.0, 1.0) * 32767).toInt().toShort()
        }
        return pack(pcm)
    }

    @Suppress("DEPRECATION")
    private fun pack(pcm: ShortArray): List<ByteArray> {
        val format = MediaFormat.createAudioFormat("audio/mp4a-latm", RATE, 2).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
        }
        val coder = MediaCodec.createEncoderByType("audio/mp4a-latm")
        val frames = ArrayList<ByteArray>()
        try {
            coder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            coder.start()
            val inputs = coder.inputBuffers
            var outputs = coder.outputBuffers
            val info = MediaCodec.BufferInfo()
            var at = 0
            var ended = false
            while (true) {
                if (!ended) {
                    val slot = coder.dequeueInputBuffer(10_000)
                    if (slot >= 0) {
                        val buffer: ByteBuffer = inputs[slot].apply { clear() }
                        val count = minOf(buffer.remaining() / 2, pcm.size - at, 2048)
                        buffer.order(java.nio.ByteOrder.nativeOrder()).asShortBuffer().put(pcm, at, count)
                        ended = count == 0
                        coder.queueInputBuffer(slot, 0, count * 2, at / 2 * 1_000_000L / RATE, if (ended) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        at += count
                    }
                }
                val slot = coder.dequeueOutputBuffer(info, 10_000)
                if (slot == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) outputs = coder.outputBuffers
                if (slot < 0) continue
                if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.size > 0) {
                    val unit = ByteArray(info.size)
                    outputs[slot].apply { position(info.offset) }.get(unit)
                    frames += header(info.size + 7) + unit
                }
                coder.releaseOutputBuffer(slot, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return frames
            }
        } finally {
            coder.release()
        }
    }

    /** ADTS: AAC-LC, 48 kHz, stereo. */
    private fun header(size: Int) = byteArrayOf(
        0xFF.toByte(), 0xF1.toByte(), (1 shl 6 or (3 shl 2)).toByte(), (2 shl 6 or (size shr 11)).toByte(),
        (size shr 3).toByte(), (size and 7 shl 5 or 0x1F).toByte(), 0xFC.toByte(),
    )

    companion object {
        private const val RATE = 48_000
        private val FORMAT = Format(Codec.AAC, RATE, 2)
        private val OLD_FORMAT = Format(Codec.MP2, RATE, 2)

        /** The simulated adapter if the computer asked for one. */
        fun wanted(context: Context, loop: Loop): Tuner? {
            val finds = Runtime.getRuntime().exec(arrayOf("getprop", "debug.welle.tuner")).inputStream.bufferedReader().use { it.readText().trim() }
            return if (finds.isEmpty()) null else SimTuner(context, loop, finds)
        }
    }
}
