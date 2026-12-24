package me.ri3d.welle.demo

import android.content.Context
import me.ri3d.welle.Welle
import me.ri3d.welle.audio.RadioText
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.Band
import me.ri3d.welle.data.Library
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Monogram
import me.ri3d.welle.ui.Place
import java.io.File
import java.util.Calendar

/** Where a board of the design is: the places one would have gone through, and what is open on top. */
class Shot(vararg place: Place, val size: String = "", val then: (Host) -> Unit = {}) {
    val places = place.toList()
}

typealias Boards = Map<String, World.() -> Shot>

/** The stations, presets and texts of the design, and fakes that behave like the real parts. */
class World(context: Context) {
    /** 24 December 2026, 14:12, wherever the device is. */
    val now: Long = Calendar.getInstance().apply {
        clear()
        set(2026, Calendar.DECEMBER, 24, 14, 12)
    }.timeInMillis

    class Entry(val station: Station, val text: String, val art: Int, val stream: String = "")

    val list: List<Entry> = listOf(
        dab("radioeins", BERLIN, 0, "Night Drive – Long Way Home", 0),
        dab("Fritz", BERLIN, 1, "Paper Planes – Saturday", 1),
        dab("rbb 88.8", BERLIN, 2, "Good evening, Berlin. Next: the weather for tomorrow", 2),
        dab("rbb24 Inforadio", BERLIN, 3, "News every 20 minutes. Traffic: A 100 slow between Kreuz Schöneberg and Funkturm", 3),
        dab("radio3", BERLIN, 4, "Franz Schubert – String Quintet in C major", 4),
        dab("Antenne Brandenburg", BERLIN, 3, "The best songs for Brandenburg", 5),
        dab("Deutschlandfunk", COUNTRY, 5, "Information and background. Next: the news at 15:00", 3),
        dab("Dlf Kultur", COUNTRY, 2, "Studio 9 – Culture and politics", 2),
        dab("Dlf Nova", COUNTRY, 1, "Late Train – Window Seat", 1),
        dab("Klassik Radio", COUNTRY, 4, "Clara Schumann – Three Romances", 4),
        dab("Schwarzwaldradio", COUNTRY, 5, "Songs from five decades", 5),
        dab("sunshine live", COUNTRY, 0, "Electronic music, day and night", 0),
        web("Groove Salad", "https://ice1.somafm.com/groovesalad", 5, "Slow River – Low Tide", 4, "MP3 128 kbps"),
        web("Radio Paradise", "https://stream.radioparadise.com/aac", 1, "Harbour Lights – Blue Hour", 1, "AAC 320 kbps"),
        web("FIP", "https://icecast.radiofrance.fr/fip", 0, "Petite Rue – Dimanche", 2, "AAC 192 kbps"),
    )

    val prefs = Prefs(Prefs.Memory(mapOf("fitted" to "true", "welcomed" to "true")))
    val library = Library(null)
    val radio = FakeRadio(this)
    val logos = FakeLogos()
    val looks = FakeLooks()
    val search = FakeSearch()
    val meter = FakeMeter()
    val wheel = FakeWheel()
    val backups = FakeBackups()
    val storage = FakeStorage()

    val welle = Welle(
        context, prefs, library, logos, looks, radio, search, meter, wheel, backups, storage,
        ownPicture = File(context.cacheDir, "demo-picture"),
        now = { now },
    )

    init {
        for (entry in list) library.add(entry.station)
        PRESETS.forEachIndexed { slot, index -> library.setPreset(slot, list[index].station.id) }
        play(0)
    }

    /** No stations and no presets, as after the first start. */
    fun empty() {
        for (entry in list) library.remove(entry.station.id)
        radio.set(RadioState(tuner = TunerState.READY, searched = true))
    }

    fun play(index: Int) = radio.set(playing(list[index].station))

    fun playing(station: Station): RadioState {
        val index = list.indexOfFirst { it.station.id == station.id }
        val entry = list.getOrNull(index)
        val text = entry?.text.orEmpty()
        val (title, artist) = if (index in SONGS) text.split(" – ") else listOf("", "")
        return RadioState(
            station = station, on = true, text = RadioText(text, title, artist), slide = entry?.let { Art.slide(it.art) },
            signal = if (station.isWeb) 0 else if (index < 6) 4 else 3, spot = station.spots.firstOrNull(),
            stream = entry?.stream.orEmpty(), kept = 30, tuner = TunerState.READY, searched = true,
        )
    }

    /** A station whose tile gets the colour it has in the design. */
    private fun dab(name: String, spot: Spot, tint: Int, text: String, art: Int): Entry {
        val sid = generateSequence(0xD201 + name.length * 64) { it + 1 }.first { Monogram.tint(Station.dabId(it)) == tint }
        val station = Station(Station.dabId(sid), name, me.ri3d.welle.data.Source.DAB, sid = sid, ecc = 0xE0, kbps = 96, spots = listOf(spot))
        return Entry(station, text, art)
    }

    private fun web(name: String, url: String, tint: Int, text: String, art: Int, stream: String): Entry {
        val address = generateSequence(1) { it + 1 }.map { "$url/$it" }.first { Monogram.tint(Station.webId(it)) == tint }
        return Entry(Station.web(name, address), text, art, stream)
    }

    private companion object {
        val BERLIN = Spot(194064, 0x10A1, "rbb Berlin")
        val COUNTRY = Spot(178352, 0x10BC, "DR Deutschland")
        val PRESETS = listOf(0, 1, 2, 3, 4, 6, 7, 8, 9, 12, 13, 14, 5, 11)
        val SONGS = setOf(0, 1, 4, 8, 9, 12, 13, 14)

        fun Monogram.tint(id: String) = me.ri3d.welle.look.Palette.TINTS.indexOf(tint(Station(id, "", me.ri3d.welle.data.Source.DAB)))
    }
}

/** The number of a channel on the dial, for the scan boards. */
fun channelIndex(name: String) = Band.channels.indexOfFirst { it.first == name }
