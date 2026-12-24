package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Backdrop
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Segments

/** How the pictures of the stations are shown, and what is seen behind them or in their place. */
class PicturePage(host: Host) : SettingsScreen(host, Page.PICTURE, host.kit.text(R.string.picture_title)) {
    private val prefs = app.prefs
    private val own = OwnPicture(app.ownPicture)
    private val cards = Backdrop.entries.map { backdrop ->
        PictureCard(kit, backdrop, kit.texts(R.array.picture_backdrops)[backdrop.ordinal]).apply { onTap { choose(this) } }
    }
    private val onSetting: (String) -> Unit = { name ->
        when (name) {
            Prefs::backdrop.name -> mark()
            Prefs::ownPicture.name -> readOwn()
        }
    }

    init {
        // On a narrower page than that of the design the four choices of the left column need a larger part of it.
        val wide = host.width >= kit.px(1600f)
        columns(
            Column(kit, if (wide) 1f else 1.1f, LEAST).apply {
                heading(text(R.string.picture_slideshow))
                switch(text(R.string.picture_station), text(R.string.picture_station_note), prefs::slideshow)
                row(seeThrough())
                switch(text(R.string.picture_dim), "", prefs::dimAtNight)
                choice(text(R.string.picture_brightness), "", prefs::nightBrightness, listOf(25, 50, 75).map { percent(it) to it }, pad = 10f)
            },
            Column(kit, if (wide) 1.75f else 1f, LEAST).apply {
                heading(text(R.string.picture_behind))
                val all = LookCards(kit, cards, 12f, { if (it < 560) 3 else 4 }, { PictureCard.LEAST })
                part(all, most = 495f, high = all::tall)
                prose(text(R.string.picture_behind_note), above = 14f, size = 20f, line = 27f)
            },
        )
    }

    /** Four choices are closer together than elsewhere, so that their name still fits beside them. */
    private fun seeThrough(): Row {
        val choices = listOf(0, 25, 50, 75)
        val names = choices.map { if (it == 0) text(R.string.picture_off) else percent(it) }
        val segments = Segments(kit, names, choices.indexOf(prefs.seeThrough), pad = 8f, least = 54f) { prefs.seeThrough = choices[it] }
        return Row(kit, text(R.string.picture_see_through), "", segments, segments.wide, segments.tall)
    }

    private fun percent(value: Int) = text(R.string.picture_percent, value)

    private fun mark() = cards.forEach { it.chosen = it.backdrop == prefs.backdrop }

    private fun readOwn() = own.read(Math.round(kit.px(136f))) { picture -> cards[Backdrop.OWN.ordinal].photo = picture }

    private fun choose(card: PictureCard) {
        when {
            card.backdrop != Backdrop.OWN -> prefs.backdrop = card.backdrop
            // A tap on the own picture while it is the chosen one means that the listener wants another.
            card.chosen -> pick()
            else -> own.exists { if (it) prefs.backdrop = Backdrop.OWN else if (view.isShown) pick() }
        }
    }

    /** While the listener is looking for a file, this page may be built again. So nothing here changes the page itself. */
    private fun pick() = host.pickFile(ENDINGS) { file ->
        val stopWaiting = MainLoop().later(SLOW_MS) { host.say(text(R.string.picture_moment)) }
        own.take(file) { outcome ->
            stopWaiting()
            when (outcome) {
                OwnPicture.Outcome.KEPT -> {
                    prefs.ownPicture++
                    prefs.backdrop = Backdrop.OWN
                }
                OwnPicture.Outcome.NO_PICTURE -> host.say(text(R.string.picture_no_picture))
                OwnPicture.Outcome.NOT_SAVED -> host.say(text(R.string.app_not_saved))
            }
        }
    }

    /** A picture may have been kept while another app was in front. */
    override fun shown() {
        prefs.changes += onSetting
        mark()
        readOwn()
    }

    override fun hidden() {
        prefs.changes -= onSetting
    }

    private companion object {
        /** The width that the choices of each column need. */
        const val LEAST = 370f

        /** Most pictures are there before a message could be read. */
        const val SLOW_MS = 700L
        val ENDINGS = listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
    }
}
