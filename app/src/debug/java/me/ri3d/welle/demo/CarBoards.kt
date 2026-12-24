package me.ri3d.welle.demo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import me.ri3d.welle.R
import me.ri3d.welle.data.Backup
import me.ri3d.welle.data.Backups
import me.ri3d.welle.data.Job
import me.ri3d.welle.data.LogoLoad
import me.ri3d.welle.data.LogoNote
import me.ri3d.welle.data.ScanMode
import me.ri3d.welle.data.Station
import me.ri3d.welle.screen.BackupDesk
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Kit
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Tile
import java.util.Calendar

/** Steering wheel, station logos and backup. */
val carBoards: Boards = mapOf(
    "Wheel" to { shot(Page.WHEEL) },
    "WheelAsk" to { shot(Page.WHEEL) { ask(it, Job.BACK) } },
    "WheelHas" to { shot(Page.WHEEL) { ask(it, Job.KEEP) } },
    "WheelGot" to { shot(Page.WHEEL) { ask(it, Job.BACK, 1091) } },
    "WheelTaken" to { shot(Page.WHEEL) { ask(it, Job.BACK, 1087) } },

    "Logos" to { afterDownload(12) },
    "LogosLoad" to { afterDownload(9, isRunning = true) },
    "LogoAsk" to { afterDownload(12) { pressCard(it, "radio3") } },
    "LogoAskNew" to { afterDownload(12) { pressCard(it, "Antenne Brandenburg") } },
    "LogosFirst" to { shot(Page.LOGOS) },
    "LogosAgain" to { afterDownload(12) { logos.load = LogoLoad() } },
    "LogosLost" to { afterDownload(5) },
    "LogosSilent" to { afterDownload(0) },
    "LogosEmpty" to {
        empty()
        shot(Page.LOGOS)
    },
    "LogosMany" to {
        library.merge(List(300) { Station.web("${list[it % list.size].station.name} $it", "https://example.org/$it") }, ScanMode.ADD)
        shot(Page.LOGOS)
    },

    "Backup" to { withBackups() },
    "BackupAsk" to { withBackups { pressLine(it, "12") } },
    "BackupSaving" to { withBackups(work = { it.save(toUsb = false) }) },
    "BackupRestoring" to { withBackups(work = { it.restore(backups.found[0]) }) },
    "BackupSaved" to {
        withBackups { host ->
            press(host, host.kit.text(R.string.backup_save_now))
            backups.found = listOf(Backup(NoFile(""), now, 15, 14, onUsb = false)) + backups.found
            backups.changes.tell(backups.found)
        }
    },
    "BackupRestored" to {
        withBackups { host ->
            pressLine(host, "12")
            press(host, host.kit.text(R.string.backup_restore))
        }
    },
    "BackupLook" to { shot(Page.BACKUP) },
    "BackupNone" to { shot(Page.BACKUP) { backups.changes.tell(emptyList()) } },
    "BackupStick" to {
        prefs.backupToUsb = true
        storage.hasUsb = false
        withBackups()
    },
    "BackupMany" to { withMany() },
    "BackupAskLong" to { withMany { pressLine(it, "28") } },
)

private fun shot(page: Page, then: (Host) -> Unit = {}) = Shot(Place.Settings(page), then = then)

/** The whole name of the line or card that begins so. They say their note, too. */
private fun find(view: View, start: String): String? = when {
    view.isClickable && view.contentDescription?.startsWith(start) == true -> view.contentDescription.toString()
    view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), start) }
    else -> null
}

private fun pressLine(host: Host, start: String) =
    press(host, find(host.activity.window.decorView, start) ?: error("No line begins with $start"))

/** The cards are only there after the first layout. */
private fun pressCard(host: Host, start: String) {
    val window = host.activity.window.decorView
    val kit = host.kit
    window.postDelayed(object : Runnable {
        override fun run() {
            // By then another board may be on the screen.
            if (host.kit !== kit) return
            val card = find(window, start)
            if (card != null) press(host, card) else window.postDelayed(this, 50)
        }
    }, 50)
}

/** Taps the line of a job, and then presses a button on the steering wheel. */
private fun World.ask(host: Host, job: Job, key: Int? = null) {
    pressLine(host, host.kit.texts(R.array.wheel_jobs)[job.ordinal])
    if (key != null) wheel.learner?.invoke(key)
}

/** The logos of the twelve DAB stations when the download has looked at so many of them. Two have none. */
private fun World.afterDownload(done: Int, isRunning: Boolean = false, then: (Host) -> Unit = {}): Shot {
    val stations = list.map { it.station }.filter { !it.isWeb }
    for (entry in list) if (entry.station.isWeb) library.remove(entry.station.id)
    stations.forEachIndexed { slot, station -> library.setPreset(slot, station.id) }
    return shot(Page.LOGOS) { host ->
        val notes = HashMap<String, LogoNote>()
        stations.forEachIndexed { i, station ->
            if (i >= done) {
                if (isRunning) notes[station.id] = LogoNote.WAITING
            } else if (i == 5 || i == 10) {
                notes[station.id] = LogoNote.NOT_FOUND
            } else {
                notes[station.id] = LogoNote.SET
                logos.pictures[station.id] = picture(station, host.kit)
                logos.changes.tell(station.id)
            }
        }
        logos.load = LogoLoad(isRunning, done, stations.size, logos.pictures.size, notes)
        then(host)
    }
}

/** A logo that looks like the letters of the station, as in the design. */
private fun picture(station: Station, kit: Kit): Bitmap {
    val side = Math.round(kit.px(74f))
    val exactly = View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY)
    val tile = Tile(kit, 0f, 28f)
    tile.station = station
    tile.measure(exactly, exactly)
    tile.layout(0, 0, side, side)
    return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also { tile.draw(Canvas(it)) }
}

/** The two backups of the design. The [work] on them never ends. */
private fun World.withBackups(work: ((BackupDesk) -> Unit)? = null, then: (Host) -> Unit = {}): Shot {
    backups.found = listOf(backup(Calendar.DECEMBER, 12), backup(Calendar.OCTOBER, 3).copy(onUsb = true))
    prefs.lastBackup = backups.found[0].at.toString()
    val place = Place.Settings(Page.BACKUP)
    if (work != null) place.kept = BackupDesk(Endless(backups), { tell -> tell(true) }, {}).also(work)
    return Shot(place, then = then)
}

/** Backups of today, of yesterday and of last year, there two on each day. */
private fun World.withMany(then: (Host) -> Unit = {}) = withBackups { host ->
    backups.found = listOf(now - 3_600_000, now - 86_400_000).map { at -> backups.found[0].copy(at = at) } + backups.found +
        List(8) { i -> backup(Calendar.SEPTEMBER, 28 - i / 2, year = 2025).let { it.copy(at = it.at - i * 3_600_000, stations = 1, presets = 1) } }
    backups.changes.tell(backups.found)
    then(host)
}

private fun backup(month: Int, day: Int, year: Int = 2026) =
    Backup(NoFile("welle-backup.zip"), Calendar.getInstance().apply { set(year, month, day, 18, 40 + day % 7) }.timeInMillis, 15, 14, onUsb = false)

private class Endless(backups: Backups) : Backups by backups {
    override fun save(toUsb: Boolean, done: (Boolean) -> Unit) = Unit
    override fun restore(backup: Backup, done: (Boolean) -> Unit) = Unit
}
