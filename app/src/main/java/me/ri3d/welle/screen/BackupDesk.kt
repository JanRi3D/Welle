package me.ri3d.welle.screen

import me.ri3d.welle.data.Backup
import me.ri3d.welle.data.Backups

/** What came of the last work on a backup. */
internal sealed class BackupNews {
    class Saved(val toUsb: Boolean) : BackupNews()
    object NotSaved : BackupNews()
    object NoStick : BackupNews()
    class Restored(val at: Long) : BackupNews()
    object NotRestored : BackupNews()
}

/**
 * What goes on with the backups, apart from the page: restoring one may change the language or the
 * colours, and then the page is built anew in the middle of it.
 *
 * [findStick] tells whether there is a stick to save to, but not at once. [say] is for news that no
 * page shows.
 */
internal class BackupDesk(
    private val backups: Backups,
    private val findStick: (tell: (Boolean) -> Unit) -> Unit,
    private val say: (BackupNews) -> Unit,
) {
    enum class Work { SAVING, RESTORING }

    /** What runs now. Only one thing can. */
    var work: Work? = null
        private set
    var news: BackupNews? = null
        private set

    /** Null as long as nobody has looked. */
    var hasStick: Boolean? = null
        private set

    /** Whether the listener allows Welle to use files. Null as long as they were not asked. */
    var isAllowed: Boolean? = null

    /** The backup that the listener still has to say yes to. */
    var question: Backup? = null
        private set

    /** Tells the page that something here is different. Null while there is none on the screen. */
    var changed: (() -> Unit)? = null

    /** Looks for backups, and for a stick. */
    fun look() {
        backups.look()
        findStick {
            hasStick = it
            changed?.invoke()
        }
    }

    fun save(toUsb: Boolean) = start(Work.SAVING) {
        if (toUsb) saveToStick() else write(false)
    }

    /** There may be another answer than at the last look: car radios do not always tell when a stick comes or goes. */
    private fun saveToStick() = findStick { isThere ->
        hasStick = isThere
        if (isThere) {
            write(true)
        } else {
            end(null)
            say(BackupNews.NoStick)
        }
    }

    private fun write(toUsb: Boolean) = backups.save(toUsb) { ok -> end(if (ok) BackupNews.Saved(toUsb) else BackupNews.NotSaved) }

    /** The page that is on the screen asks. That may be another one than before, if the listener was away to pick a file. */
    fun ask(backup: Backup) {
        question = backup
        changed?.invoke()
    }

    /** The dialog about a backup was closed. If that was only because its page went away, the next one asks again. */
    fun closed(backup: Backup) {
        if (changed != null && question === backup) question = null
    }

    fun restore(backup: Backup) = start(Work.RESTORING) {
        backups.restore(backup) { ok -> end(if (ok) BackupNews.Restored(backup.at) else BackupNews.NotRestored) }
    }

    /** The listener does something else now, so the last news are old. */
    fun forgetNews() {
        news = null
    }

    private fun start(work: Work, run: () -> Unit) {
        if (this.work != null) return
        this.work = work
        news = null
        changed?.invoke()
        run()
    }

    private fun end(news: BackupNews?) {
        work = null
        this.news = news
        changed?.invoke() ?: news?.let(say)
    }
}
