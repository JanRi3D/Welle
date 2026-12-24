package me.ri3d.welle.screen

import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.LogoNote
import me.ri3d.welle.screen.LogosTally.State
import org.junit.Assert.assertEquals
import org.junit.Test

class CarTallyTest {
    private fun check(state: State, done: Int, total: Int, logos: Int, tally: LogosTally) =
        assertEquals("$state $done $total $logos", tally.run { "${this.state} ${this.done} ${this.total} ${this.logos}" })

    private val three = mapOf("a" to LogoNote.SET, "b" to LogoNote.NOT_FOUND, "c" to LogoNote.SET)

    @Test
    fun beforeAnyDownloadItCountsWhatIsThere() {
        check(State.RESTING, 2, 3, 2, LogosTally.of(LogoLoad(), 3, setOf("a", "c"), isStopped = false))
        check(State.EMPTY, 0, 0, 0, LogosTally.of(LogoLoad(), 0, emptySet(), isStopped = false))
    }

    @Test
    fun whileItRunsTheDownloadCounts() {
        val load = LogoLoad(true, 1, 3, 1, mapOf("a" to LogoNote.SET, "b" to LogoNote.WAITING, "c" to LogoNote.WAITING))
        val tally = LogosTally.of(load, 3, setOf("a", "c"), isStopped = false)
        check(State.RUNNING, 1, 3, 1, tally)
        assertEquals(1 / 3f, tally.part, .001f)
    }

    @Test
    fun afterwardsTheChoicesOfTheListenerCount() {
        val load = LogoLoad(false, 3, 3, 2, three)
        check(State.ENDED, 3, 3, 2, LogosTally.of(load, 3, setOf("a", "c"), isStopped = false))
        check(State.ENDED, 3, 3, 3, LogosTally.of(load, 3, setOf("a", "b", "c"), isStopped = false))
        check(State.ENDED, 3, 3, 0, LogosTally.of(load, 3, emptySet(), isStopped = false))
    }

    @Test
    fun tellsALostConnectionFromTheStopButton() {
        val some = LogoLoad(false, 2, 3, 1, three - "c")
        check(State.BROKEN_OFF, 2, 3, 1, LogosTally.of(some, 3, setOf("a", "c"), isStopped = false))
        check(State.ENDED, 2, 3, 1, LogosTally.of(some, 3, setOf("a", "c"), isStopped = true))
        val none = LogoLoad(false, 0, 3, 0)
        check(State.NO_ANSWER, 0, 3, 0, LogosTally.of(none, 3, setOf("a"), isStopped = false))
        check(State.RESTING, 1, 3, 1, LogosTally.of(none, 3, setOf("a"), isStopped = true))
    }

    @Test
    fun newStationsMakeTheLastDownloadOld() {
        check(State.RESTING, 2, 5, 2, LogosTally.of(LogoLoad(false, 3, 3, 2, three), 5, setOf("a", "c"), isStopped = false))
    }

    @Test
    fun saysHowItStandsWithEachStation() {
        val load = LogoLoad(true, 1, 3, 0, mapOf("a" to LogoNote.NOT_FOUND, "b" to LogoNote.WAITING, "c" to LogoNote.SET))
        assertEquals(LogoNote.NOT_FOUND, LogosTally.note(load, "a", hasLogo = false))
        assertEquals(LogoNote.SET, LogosTally.note(load, "a", hasLogo = true))
        assertEquals(LogoNote.WAITING, LogosTally.note(load, "b", hasLogo = true))
        assertEquals(LogoNote.NONE, LogosTally.note(load, "d", hasLogo = false))
        assertEquals(LogoNote.SET, LogosTally.note(load, "d", hasLogo = true))
    }

    /** The listener took away what the download had found. */
    @Test
    fun aRemovedLogoIsNoLongerSet() {
        assertEquals(LogoNote.NOT_FOUND, LogosTally.note(LogoLoad(false, 1, 1, 1, mapOf("a" to LogoNote.SET)), "a", hasLogo = false))
    }
}
