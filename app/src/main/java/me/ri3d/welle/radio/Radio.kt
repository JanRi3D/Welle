package me.ri3d.welle.radio

import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.audio.Slide
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Song
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station

/** What to tell the listener instead of the station's own text. */
enum class Status {
    /** Nothing: the text of the station shows. */
    NONE,

    /** Another app has the sound. */
    MUTED,
    TUNING,
    NO_SIGNAL,

    /** No signal, and the mobile data of this month is used up, too. The radio goes on waiting for a signal. */
    NO_SIGNAL_NO_DATA,

    /** No signal; the station's stream is being opened instead. */
    GOING_ONLINE,
    CONNECTING,

    /** [RadioState.percent] of what is needed is there. */
    BUFFERING,
    RECONNECTING,
    NO_ANSWER,

    /** The sound comes in a format that this device has no decoder for, as that of the first DAB stations. */
    UNPLAYABLE,

    /** The mobile data of this month is used up, and the listener wants the radio to stop then. */
    DATA_USED_UP,
    PAUSED,
}

enum class ScanPhase { READY, RUNNING, PAUSED, DONE }

data class ScanState(
    val phase: ScanPhase = ScanPhase.READY,
    val mode: ScanMode = ScanMode.RENEW,
    /** The entry of [me.ri3d.welle.data.Band.channels] the scan has reached. */
    val index: Int = 0,
    val percent: Int = 0,
    /** In the order they were found. */
    val found: List<Station> = emptyList(),
    /** [ScanPhase.DONE]: how many of them were not in the list before. */
    val fresh: Int = 0,
)

/** What the radio is doing. It never changes; when something happens, [Radio.changes] tells a new one. */
data class RadioState(
    /** The chosen station, also while it is silent or while traffic news from another one is on. */
    val station: Station? = null,

    /** The listener wants sound. False means paused: the main button shows "Play". */
    val on: Boolean = false,
    val status: Status = Status.NONE,
    val percent: Int = 0,

    /** From the station, at the place in time that is heard. */
    val text: RadioText? = null,
    val slide: Slide? = null,

    /** DAB reception, 0 to 4. */
    val signal: Int = 0,

    /** The frequency in use, null for web radio. */
    val spot: Spot? = null,

    /** What a web station sends, "MP3 128 kbps", or empty. */
    val stream: String = "",

    /** A DAB station that comes over the internet, because there is no signal. */
    val online: Boolean = false,

    /** Seconds behind live; 0 is live. */
    val behind: Int = 0,

    /** Seconds that can be gone back. */
    val kept: Int = 0,

    /** The station whose traffic news is on. */
    val traffic: Station? = null,

    val tuner: TunerState = TunerState.NONE,

    /** The adapter was looked for since Welle started. False only while the search at the start is switched off. */
    val searched: Boolean = false,

    val scan: ScanState = ScanState(),
) {
    /** The song that is on and can be kept. */
    fun song(now: Long): Song? = text?.takeIf { it.isSong && traffic == null }?.let { Song(it.title, it.artist, station?.name.orEmpty(), now) }

    /** The sound comes from the internet and costs mobile data. */
    val overInternet get() = online || station?.isWeb == true

    /** The sound comes from the memory, or will after the pause. For that nothing has to be received. */
    val fromMemory get() = behind > 0 || status == Status.PAUSED && kept > 0
}

/**
 * The radio as the screens, the notification and the steering wheel see it. For the main thread.
 */
interface Radio {
    val state: RadioState
    val changes: Changes<RadioState>

    fun play(station: Station)

    /** The main button: pauses, or goes on from the same place. */
    fun toggle()
    fun play()
    fun pause()

    /** Steps through the presets, or through all stations if the listener chose so or has fewer than two presets. */
    fun next()
    fun previous()

    /** 30 seconds back. */
    fun back()
    fun live()

    /** Ends traffic news and returns to the station. */
    fun skipTraffic()

    /** Looks for the USB adapter now. */
    fun search()

    /** Welle was started: looks for the adapter if the listener wants that. Harmless when called again. */
    fun start()

    /** The device has a network again: whatever waits for one tries now instead of later. */
    fun networkCame()

    /** At any time. A finished scan is applied to the station list once more, as it was before. */
    fun setScanMode(mode: ScanMode)

    /** The radio is silent during a scan, and plays again afterwards if it did before. */
    fun startScan()

    /** Stops a running scan so that [continueScan] can go on from there. The station list stays as it was. */
    fun pauseScan()
    fun continueScan()

    /** Forgets the scan, paused or done, and what it found. */
    fun discardScan()

    /** Silence, and the adapter is free for others. The next [play] starts again. */
    fun close()

    /** 24 bars, each 0 to 1, of what is heard now. False while it is silent. Cheap enough for every frame. */
    fun spectrum(into: FloatArray): Boolean
}
