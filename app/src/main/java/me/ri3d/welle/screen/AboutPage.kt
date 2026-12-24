package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.dab.TunerState
import me.ri3d.welle.data.MainLoop
import me.ri3d.welle.radio.RadioState
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight

/** Which version this is, whether it has an adapter, and the way to the privacy page and to the licences. */
class AboutPage(host: Host) : SettingsScreen(host, Page.ABOUT, host.kit.text(R.string.about_title)) {
    private val loop = MainLoop()
    private lateinit var adapter: Row

    /** Set for a moment after a tap on "Search again", which often changes nothing that one could see. */
    private var searching: (() -> Unit)? = null
    private val follow: (RadioState) -> Unit = { showAdapter() }

    init {
        columns(
            Column(kit).apply {
                heading(text(R.string.about_app))
                val version = Label(kit, 25f, Weight.SEMIBOLD, 30f, P.fg).apply { text = version() }
                row(Row(kit, text(R.string.about_version), "", version, version.wide() + 1, 30f))
                val again = plainKey(text(R.string.about_search), tap = ::search).apply {
                    radius = 18f
                    textSize = 22f
                }
                adapter = row(Row(kit, text(R.string.about_adapter), "", again, again.wide() + 56, 60f))
                link(text(R.string.about_privacy), text(R.string.about_privacy_note)) { host.go(Place.Privacy()) }
                link(text(R.string.about_licences)) { host.go(Place.Licences()) }
            },
            Column(kit, 1.3f).apply { part(AboutPageLogo(kit), most = 1000f) { 380f } },
        )
    }

    private fun version(): String = with(host.activity) { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }

    private fun search() {
        app.radio.search()
        searching?.invoke()
        searching = loop.later(1000) {
            searching = null
            showAdapter()
        }
        showAdapter()
    }

    private fun showAdapter() {
        val words = text(if (searching != null) R.string.about_searching else words(app.radio.state))
        // The state of the radio changes all the time, the adapter seldom does.
        if (adapter.hint == words) return
        adapter.hint = words
        adapter.refit()
    }

    private fun words(state: RadioState) = when (state.tuner) {
        TunerState.NONE -> if (state.searched) R.string.about_none else R.string.about_not_searched
        TunerState.ASKING -> R.string.about_asking
        TunerState.DENIED -> R.string.about_denied
        TunerState.UNSUPPORTED -> R.string.about_unsupported
        TunerState.STARTING -> R.string.about_starting
        TunerState.READY -> R.string.about_ready
        TunerState.LOST -> R.string.about_lost
    }

    override fun shown() {
        app.radio.changes += follow
        showAdapter()
    }

    override fun hidden() {
        app.radio.changes -= follow
        searching?.invoke()
        searching = null
    }
}
