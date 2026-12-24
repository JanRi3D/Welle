package me.ri3d.welle.radio

import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.AtLimit
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.system.Focus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hours on the road with a listener who presses everything, to find what nobody thought of. */
class DriveTest {
    @Test
    fun `whatever happens, the radio stays in order`() {
        for (seed in 1..16) Drive(seed).run { repeat(MINUTES * 600) { tick(isQuiet = false) } }
    }

    @Test
    fun `a listener who does nothing hears what can be heard`() {
        for (seed in 101..112) {
            val drive = Drive(seed)
            val world = drive.world
            world.engine.play(World.STATIONS[seed % World.STATIONS.size])
            repeat(MINUTES * 600) {
                if (world.random.nextInt(200) == 0) drive.travel()
                drive.tick(isQuiet = true)
            }
            assertTrue(world.engine.state.on)
        }
    }

    @Test
    fun `when everything is fine again, every station plays`() {
        for (seed in 201..224) {
            val drive = Drive(seed)
            val world = drive.world
            repeat(6_000) { drive.tick(isQuiet = false) }
            val station = World.STATIONS[seed % World.STATIONS.size]
            world.receivable += World.SPOTS.map { it.khz }
            world.hasNetwork = true
            world.focus.isCalling = false
            world.meter.isOver = false
            world.prefs.online = true
            // News that begin or end at the last moment would mean a second of silence.
            world.prefs.traffic = false
            world.library.add(station)
            world.tuner.isPlugged = true
            world.engine.search()
            world.engine.play(station)
            // Two minutes is what a return that failed has to wait.
            repeat(1_800) { drive.tick(isQuiet = true) }
            val state = world.engine.state
            val isOnlyOnline = !station.isWeb && station.spots.isEmpty()
            assertEquals("Seed $seed: $state", Status.NONE, state.status)
            assertEquals("Seed $seed: $state", isOnlyOnline, state.online)
            assertTrue("Seed $seed", world.player.plays && world.player.volume > 0)
        }
    }

    private class Drive(private val seed: Int) {
        val world = World(seed, Prefs(Prefs.Memory(mapOf("steady" to (seed % 5 == 0).toString()))))
        private val radio = world.engine
        private val player = world.player
        private val random = world.random
        private val history = ArrayList<String>()

        /** So many ticks lie between two events: from a listener who hammers on the buttons to one who leaves time for everything. */
        private val pace = listOf(10, 50, 250, 1000)[seed % 4]
        private var last = radio.state
        private var silentTicks = 0
        private var news: Station? = null

        init {
            travel()
            radio.changes += { state ->
                assertTrue("The same was told twice", state != last)
                last = state
                verify(state)
            }
            radio.start()
        }

        fun tick(isQuiet: Boolean) {
            if (!isQuiet && random.nextInt(pace) == 0) happen()
            world.tick()
            assertEquals("A change was not told", last, radio.state)
            verify(radio.state)
            hear(radio.state)
        }

        /** Another place: other transmitters, and maybe no mobile network. */
        fun travel() {
            world.receivable.clear()
            World.SPOTS.filterTo(ArrayList()) { random.nextInt(3) > 0 }.mapTo(world.receivable) { it.khz }
            val hadNetwork = world.hasNetwork
            world.hasNetwork = random.nextInt(4) > 0
            if (world.hasNetwork && !hadNetwork) radio.networkCame()
        }

        private fun happen() {
            val station = World.STATIONS.random(random)
            val events: List<Pair<String, () -> Unit>> = listOf(
                "travel" to ::travel,
                "travel on" to ::travel,
                "travel again" to ::travel,
                "play ${station.name}" to { radio.play(station) },
                "play" to radio::play,
                "go on" to radio::play,
                "toggle" to radio::toggle,
                "pause" to radio::pause,
                "next" to radio::next,
                "previous" to radio::previous,
                "next three times" to { repeat(3) { radio.next() } },
                "back" to radio::back,
                "live" to radio::live,
                "skip" to radio::skipTraffic,
                "scan" to radio::startScan,
                "pause scan" to radio::pauseScan,
                "continue scan" to radio::continueScan,
                "discard scan" to radio::discardScan,
                "scan mode" to { radio.setScanMode(ScanMode.values().random(random)) },
                "search" to radio::search,
                "close" to { radio.close(); radio.start() },
                "unplug" to { world.tuner.isPlugged = false; if (world.tuner.state != TunerState.NONE) world.tuner.becomes(TunerState.LOST) },
                "plug" to { world.tuner.isPlugged = true; world.tuner.search() },
                "navigation" to { world.focus.disturb(Focus.BRIEFLY_QUIET) },
                "call" to { world.focus.disturb(Focus.BRIEFLY_SILENT) },
                "other app" to { world.focus.disturb(Focus.GONE) },
                "others play" to { world.focus.othersPlay = !world.focus.othersPlay },
                "remove ${station.name}" to { world.library.remove(station.id) },
                "add ${station.name}" to { world.library.add(station) },
                "add all" to { World.STATIONS.forEach(world.library::add) },
                "preset ${station.name}" to { if (world.library[station.id] != null) world.library.setPreset(random.nextInt(60), station.id) },
                "follow" to { world.prefs.follow = !world.prefs.follow },
                "online" to { world.prefs.online = !world.prefs.online },
                "traffic" to { world.prefs.traffic = !world.prefs.traffic },
                "news in a pause" to { world.prefs.trafficWhilePaused = !world.prefs.trafficWhilePaused },
                "close for others" to { world.prefs.closeForOthers = !world.prefs.closeForOthers },
                "mute for others" to { world.prefs.muteForOthers = !world.prefs.muteForOthers },
                "step all" to { world.prefs.stepAll = !world.prefs.stepAll },
                "memory" to { world.prefs.goBack = listOf(0, 1, 10).random(random) },
                "steady" to { world.prefs.steady = !world.prefs.steady },
                "limit" to { world.prefs.atLimit = AtLimit.values().random(random) },
                "month" to { world.meter.isOver = !world.meter.isOver },
                "undecodable" to player::spoil,
            )
            val (name, event) = events.random(random)
            history += "${world.loop.now / 1000 - 1000} s: $name"
            event()
        }

        private fun fail(why: String): Nothing =
            throw AssertionError("Seed $seed: $why\n${radio.state}\n" + history.takeLast(12).joinToString("\n"))

        /** What has to be true of every state. */
        private fun verify(state: RadioState) {
            fun must(what: Boolean, why: String) = if (what) Unit else fail(why)
            must((state.station == null) == world.library.stations.isEmpty(), "A station is there or none")
            must(state.station == world.library[state.station?.id], "The station is the one of the library")
            must(!state.on || !world.prefs.paused, "It does not play and pause")
            must(!state.on || state.station != null, "It does not play nothing")
            must(state.percent == 0 || state.status == Status.BUFFERING, "Only buffering has a percentage")
            must(state.signal in 0..4 && (state.signal == 0 || world.tuner.spot != null), "Only a tuned adapter has a signal")
            must(!state.online || state.station?.isWeb == false && state.on || world.prefs.paused, "Online is a DAB station that plays or pauses")
            must((state.traffic != null) == (player.interlude != null), "Traffic news are an interlude")
            must((state.scan.phase == ScanPhase.RUNNING) == (world.tuner.scanning != null), "The scan and the tuner agree")
            must(state.scan.phase != ScanPhase.RUNNING || !state.on, "It does not play during a scan")
            must(state.tuner == world.tuner.state, "The state of the adapter is right")
            must(world.loop.waiting < 16, "${world.loop.waiting} things are still to be done")
            if (!state.on && state.traffic == null) {
                val quiet = setOf(Status.NONE, Status.PAUSED, Status.MUTED, Status.DATA_USED_UP)
                must(state.status in quiet, "Off is off")
                must(player.programme?.paused ?: true, "It is silent when it is off")
                must(player.programme != null || world.web.url == null && world.tuner.spot == null, "Nothing is loaded for nobody")
            }
            if (state.on) must(player.programme?.paused == false, "The player plays when it should")
            if (state.on && state.status == Status.MUTED) must(player.volume == 0f, "Muted is silent")
            if (state.on && state.status != Status.MUTED) must(player.volume > 0f, "What is not muted can be heard")
        }

        /** What the listener is told has to fit what comes out of the loudspeakers. */
        private fun hear(state: RadioState) {
            val shouldSound = (state.on || state.traffic != null) && state.status == Status.NONE
            silentTicks = if (shouldSound && !player.plays && state.traffic == news) silentTicks + 1 else 0
            news = state.traffic
            if (silentTicks > 100) fail("It has been silent for ten seconds and nobody says why")
            if (state.on && player.plays && state.status !in setOf(Status.NONE, Status.MUTED)) fail("It plays, but says ${state.status}")
            if (player.programme?.let { it.keep != world.prefs.goBack * 60_000 } == true) fail("The memory is not as long as the listener wants")
        }
    }

    private companion object {
        const val MINUTES = 60
    }
}
