package me.ri3d.welle.screen

import android.text.format.DateFormat
import me.ri3d.welle.R
import me.ri3d.welle.data.Backup
import me.ri3d.welle.data.errands
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Scroll
import me.ri3d.welle.ui.Segments
import me.ri3d.welle.ui.Sheet
import me.ri3d.welle.ui.Weight
import me.ri3d.welle.ui.allowFiles

/** Saves all that is the listener's own in a file, and brings it back. */
class BackupPage(host: Host, place: Place = Place.Settings(Page.BACKUP)) : SettingsScreen(host, Page.BACKUP, host.kit.text(R.string.backup_title)) {
    private val desk = place.kept as? BackupDesk
        ?: BackupDesk(app.backups, { tell -> findStick(host, tell) }, { host.say(it.text(host)) }).also { place.kept = it }
    private val backups = app.backups
    private val prefs = app.prefs

    private val choice = Segments(kit, listOf(false, true).map { where(host, it) }, 0, size = if (narrow) 20f else 22f, pad = if (narrow) 12f else 15f) {
        prefs.backupToUsb = it == 1
        desk.forgetNews()
        desk.look()
        show()
    }
    private val key = strongKey("", tap = ::save)
    private val line = Label(kit, 23f, Weight.MEDIUM, 30f, P.muted, maxLines = 4)
    private val list = BackupList(kit, { i -> backups.found.getOrNull(i)?.let(desk::ask) }, ::pickOther)
    private val columns = listOf(saving(), restoring())
    private val scroll = Columns(kit, columns, if (narrow) 40f else 72f).let { body.add(Scroll(kit, it, it::high)) }

    private var hasLooked = false

    /** The backup that the open dialog is about. */
    private var asked: Backup? = null

    private val onFound: (List<Backup>) -> Unit = {
        hasLooked = true
        showFound()
        show()
    }
    private val sticks = StickWatch(desk::look)

    init {
        body.arranged { w, h -> scroll.at(0f, 0f, w, h) }
    }

    private fun saving() = Column(kit).apply {
        heading(text(R.string.backup_save))
        prose(text(R.string.backup_what), above = 0f, size = 23f, line = 30f, color = Palette.PROSE)
        val row = Row(kit, text(R.string.backup_to), "", choice, choice.wide, choice.tall)
        part(row, above = 14f, most = Column.MOST, high = row::high)
        part(key, above = 18f) { 104f }
        part(line, above = 16f) { line.tall(it) }
    }

    private fun restoring() = Column(kit).apply {
        heading(text(R.string.backup_restore))
        part(list, most = Float.MAX_VALUE, high = list::high)
    }

    override fun shown() {
        desk.changed = ::show
        backups.changes += onFound
        sticks.start(host.activity)
        showFound()
        show()
        if (desk.isAllowed != null) return desk.look()
        // Once for each time the page is opened, whatever the answer is.
        desk.isAllowed = true
        host.allowFiles { granted ->
            desk.isAllowed = granted
            desk.look()
        }
    }

    override fun hidden() {
        desk.changed = null
        backups.changes -= onFound
        sticks.stop(host.activity)
        if (asked != null) host.hideSheet()
    }

    private fun showFound() {
        val dates = dates(host)
        val times = backups.found.map { it.at }
        list.show(
            backups.found.map { dates.name(it.at, times) to note(it) },
            text(if (desk.isAllowed == false) R.string.app_no_files else if (hasLooked) R.string.backup_none else R.string.backup_looking),
        )
        arrange()
    }

    private fun show() {
        val label = when (desk.work) {
            null -> R.string.backup_save_now
            BackupDesk.Work.SAVING -> R.string.backup_saving
            BackupDesk.Work.RESTORING -> R.string.backup_restoring
        }
        key.showLarge(text(label), runs = desk.work != null)
        key.isClickable = desk.work == null
        // Restoring brings back this choice, too.
        choice.chosen = if (prefs.backupToUsb) 1 else 0
        line.text = line()
        arrange()
        desk.question?.let { if (it !== asked && desk.work == null) ask(it) }
    }

    private fun arrange() {
        columns.forEach(Column::rearrange)
        scroll.refresh()
    }

    private fun line(): String {
        desk.news?.let { return it.text(host) }
        if (prefs.backupToUsb && desk.hasStick == false) return text(R.string.backup_no_stick)
        // One that another car or an earlier installation made counts as well.
        val last = prefs.lastBackup.toLongOrNull() ?: backups.found.maxOfOrNull { it.at } ?: return text(R.string.backup_never)
        return text(R.string.backup_last, dates(host).name(last))
    }

    private fun note(backup: Backup): String {
        val stations = kit.count(R.plurals.backup_stations, backup.stations, backup.stations)
        val presets = kit.count(R.plurals.backup_presets, backup.presets, backup.presets)
        return "$stations, $presets · " + where(host, backup.onUsb)
    }

    private fun save() = host.allowFiles { granted ->
        desk.isAllowed = granted
        if (granted) desk.save(prefs.backupToUsb) else host.say(text(R.string.app_no_files))
    }

    private fun pickOther() = host.pickFile(listOf("zip")) { file ->
        host.say(text(R.string.backup_reading))
        backups.check(file) { backup ->
            if (backup == null) host.say(text(R.string.backup_no_backup, file.name)) else desk.ask(backup)
        }
    }

    private fun ask(backup: Backup) {
        val restore = Triple(text(R.string.backup_restore), Sheet.Style.STRONG) {
            host.hideSheet()
            desk.restore(backup)
        }
        val cancel = Triple(text(R.string.app_cancel), Sheet.Style.PLAIN, host::hideSheet)
        val name = dates(host).name(backup.at, backups.found.map { it.at })
        val sheet = Sheet(kit).title(text(R.string.backup_ask, name))
            .prose(text(R.string.backup_ask_text)).buttons(restore, cancel, above = 26f)
        sheet.closed = {
            asked = null
            desk.closed(backup)
        }
        host.show(sheet)
        asked = backup
    }

    private companion object {
        val background = errands("sticks")

        /** Some sticks take their time to answer. */
        fun findStick(host: Host, tell: (Boolean) -> Unit) = background {
            val isThere = host.app.storage.hasUsb
            host.activity.runOnUiThread { tell(isThere) }
        }

        fun dates(host: Host) = host.kit.run { BackupDates(texts(R.array.backup_dates), locale, DateFormat.is24HourFormat(context), host.app.now()) }

        fun BackupNews.text(host: Host): String = when (this) {
            is BackupNews.Saved -> host.kit.text(R.string.backup_saved, where(host, toUsb))
            BackupNews.NotSaved -> host.kit.text(R.string.app_not_saved)
            BackupNews.NoStick -> host.kit.text(R.string.backup_no_stick)
            is BackupNews.Restored -> host.kit.text(R.string.backup_restored, dates(host).name(at))
            BackupNews.NotRestored -> host.kit.text(R.string.backup_not_restored)
        }

        fun where(host: Host, isUsb: Boolean) = host.kit.text(if (isUsb) R.string.app_usb_stick else R.string.app_this_device)
    }
}
