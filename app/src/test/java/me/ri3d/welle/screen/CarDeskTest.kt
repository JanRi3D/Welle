package me.ri3d.welle.screen

import me.ri3d.welle.data.Backup
import me.ri3d.welle.data.Backups
import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.PickedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarDeskTest {
    private class SlowBackups : Backups {
        override val found = emptyList<Backup>()
        override val changes = Changes<List<Backup>>()
        val asked = ArrayList<String>()
        lateinit var done: (Boolean) -> Unit

        override fun look() {
            asked += "look"
        }

        override fun check(file: PickedFile, done: (Backup?) -> Unit) = Unit
        override fun save(toUsb: Boolean, done: (Boolean) -> Unit) {
            asked += if (toUsb) "save to stick" else "save"
            this.done = done
        }

        override fun restore(backup: Backup, done: (Boolean) -> Unit) {
            asked += "restore"
            this.done = done
        }
    }

    private val backups = SlowBackups()
    private val said = ArrayList<BackupNews>()

    /** Answers the last question for a stick. */
    private var stick: (Boolean) -> Unit = {}
    private val desk = BackupDesk(backups, { stick = it }, { said += it })
    private val backup = Backup(object : PickedFile {
        override val name = "a.zip"
        override fun open() = throw UnsupportedOperationException()
    }, 42, 15, 14, false)

    @Test
    fun doesOneThingAtATime() {
        desk.save(toUsb = true)
        desk.save(toUsb = true)
        desk.restore(backup)
        assertEquals(emptyList<String>(), backups.asked)
        assertEquals(BackupDesk.Work.SAVING, desk.work)
        stick(true)
        desk.save(toUsb = false)
        assertEquals(listOf("save to stick"), backups.asked)
        assertEquals(BackupDesk.Work.SAVING, desk.work)
        backups.done(true)
        assertNull(desk.work)
        desk.restore(backup)
        assertEquals(listOf("save to stick", "restore"), backups.asked)
    }

    @Test
    fun showsWhatRunsAndHowItEnded() {
        val seen = ArrayList<Pair<BackupDesk.Work?, BackupNews?>>()
        desk.changed = { seen += desk.work to desk.news }
        desk.save(toUsb = false)
        assertEquals(BackupDesk.Work.SAVING to null, seen.single())
        backups.done(true)
        assertNull(desk.work)
        assertEquals(false, (seen.last().second as BackupNews.Saved).toUsb)
        desk.restore(backup)
        assertEquals(BackupDesk.Work.RESTORING to null, seen.last())
        backups.done(false)
        assertEquals(BackupNews.NotRestored, desk.news)
        assertTrue(said.isEmpty())
    }

    /** A restored language or theme builds the page anew before the restoring has ended. */
    @Test
    fun tellsTheNewPage() {
        var old = 0
        var new = 0
        desk.changed = { old++ }
        desk.restore(backup)
        desk.changed = null
        desk.changed = { new++ }
        backups.done(true)
        assertEquals(1, old)
        assertEquals(1, new)
        assertEquals(42, (desk.news as BackupNews.Restored).at)
        assertTrue(said.isEmpty())
    }

    @Test
    fun hasTheNewsToldElsewhereWhenThePageIsGone() {
        desk.changed = {}
        desk.save(toUsb = false)
        desk.changed = null
        backups.done(false)
        assertEquals(listOf<BackupNews>(BackupNews.NotSaved), said)
    }

    @Test
    fun asksAgainIfThePageWentAwayWithTheQuestion() {
        var shown = 0
        desk.changed = { shown++ }
        desk.ask(backup)
        assertEquals(1, shown)
        desk.changed = null
        desk.closed(backup)
        assertEquals(backup, desk.question)
        desk.changed = {}
        desk.closed(backup)
        assertNull(desk.question)
    }

    @Test
    fun aQuestionMayTakeThePlaceOfAnother() {
        val other = backup.copy(at = 43)
        desk.changed = {}
        desk.ask(backup)
        desk.ask(other)
        desk.closed(backup)
        assertEquals(other, desk.question)
    }

    @Test
    fun savesToAStickOnlyIfThereIsOne() {
        var changes = 0
        desk.changed = { changes++ }
        desk.look()
        assertNull(desk.hasStick)
        stick(true)
        assertEquals(true, desk.hasStick)
        // Somebody pulled it out since.
        desk.save(toUsb = true)
        stick(false)
        assertEquals(listOf("look"), backups.asked)
        assertEquals(false, desk.hasStick)
        assertNull(desk.work)
        assertNull(desk.news)
        assertEquals(listOf<BackupNews>(BackupNews.NoStick), said)
        assertEquals(3, changes)
    }
}
