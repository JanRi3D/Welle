package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Page
import me.ri3d.welle.ui.Place

/** Which server is asked for web stations. */
class SearchServicePage(host: Host, private val place: Place.SearchService) : SettingsScreen(host, Page.WEB, host.kit.text(R.string.web_service_title)) {
    private val address = WebField(kit, WebField.HTTPS, place.kept as? String ?: app.prefs.searchService, isAddress = true, done = ::save)
    private val form = body.add(
        WebForm(
            kit, listOf(WebNamed(kit, text(R.string.web_service_address), address) to 1f),
            strongKey(text(R.string.web_save), tap = ::save), text(R.string.web_service_note),
        ),
    )

    init {
        val cancel = plainKey(text(R.string.app_cancel)) { host.back() }
        head(cancel.centred(kit, 68f), cancel.wide() + 72)
        address.typed = { form.complaint = "" }
        body.arranged { w, h -> form.at(0f, 0f, w, h) }
    }

    private fun save() {
        address.leave()
        // Nothing means the service that Welle comes with.
        val service = if (address.text.isBlank()) Prefs(Prefs.Memory()).searchService else WebSearch.address(address.text, "https://")
        if (service == null) {
            form.complaint = text(R.string.web_wrong_address)
            return
        }
        app.prefs.searchService = service
        host.back()
    }

    override fun hidden() {
        place.kept = address.text
    }
}
