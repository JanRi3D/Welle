package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.data.inOneLine
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.net.WebSearch
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Place

/** Adds a station whose address the listener knows, and plays it. */
class WebAddPage(host: Host, place: Place.Web) : WebPage(host, place) {
    private val name = WebField(kit, text(R.string.web_name), desk.name)
    private val stream = WebField(kit, WebField.HTTPS, desk.stream, isAddress = true, done = ::add)
    private val form = body.add(
        WebForm(
            kit,
            listOf(WebNamed(kit, text(R.string.web_own_name), name) to 1f, WebNamed(kit, text(R.string.web_stream), stream) to 1.7f),
            strongKey(text(R.string.web_add_and_play), tap = ::add),
            text(R.string.web_then_listed),
        ),
    )

    init {
        name.leadTo(stream)
        stream.typed = { form.complaint = "" }
        body.arranged { w, h -> form.at(0f, 0f, w, h) }
    }

    private fun add() {
        stream.leave()
        val address = WebSearch.address(stream.text)
        if (address == null) {
            form.complaint = text(R.string.web_wrong_address)
            return
        }
        val hit = WebHit(name.text.inOneLine(), address)
        // One that is in the list already keeps its logo, and its name unless another was typed.
        val known = hit.station().let { app.library[it.id] ?: it }
        // A station needs a name; where it comes from says more than nothing.
        val station = known.copy(name = hit.name.ifEmpty { known.name.ifEmpty { hit.host } })
        app.library.add(station)
        app.radio.play(station)
        host.radio()
    }

    override fun hidden() {
        super.hidden()
        desk.name = name.text
        desk.stream = stream.text
    }
}
