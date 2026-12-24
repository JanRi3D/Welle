package me.ri3d.welle.screen

import android.util.Log
import me.ri3d.welle.R
import me.ri3d.welle.look.Palette
import me.ri3d.welle.ui.Host
import me.ri3d.welle.ui.Key
import me.ri3d.welle.ui.Label
import me.ri3d.welle.ui.Place
import me.ri3d.welle.ui.Weight
import java.io.IOException

/** What in Welle was made by others, and the licences for it, which can be read here in full. */
class LicencesScreen(host: Host, private val place: Place.Licences = Place.Licences()) :
    AboutPageText(host, R.string.about_licences, Style(size = 28f, line = 36f, below = 0f, between = 26f)) {

    /** [file] is in the assets. [note] says what in Welle the licence is for. */
    internal enum class Licence(val title: String, val file: String, val note: Int) {
        LGPL("GNU LGPL 2.1", "LGPL-2.1-irtdab.txt", R.string.licences_lgpl_note),
        OFL("SIL Open Font License 1.1", "OFL-Barlow.txt", R.string.licences_ofl_note),
        APACHE("Apache License 2.0", "Apache-2.0.txt", R.string.licences_apache_note),
        MPL("Mozilla Public License 2.0", "MPL-2.0-cacerts.txt", R.string.licences_mpl_note),
        BORINGSSL("BoringSSL", "BoringSSL.txt", R.string.licences_boringssl_note),
    }

    private val keys = Licence.entries.map(::key)

    init {
        lay(Column(kit).apply {
            paragraphs(
                listOf(R.string.licences_irt to R.string.licences_irt_text),
                listOf(
                    R.string.licences_fec to R.string.licences_fec_text,
                    R.string.licences_barlow to R.string.licences_barlow_text,
                    R.string.licences_kotlin to R.string.licences_kotlin_text,
                ),
                listOf(
                    R.string.licences_conscrypt to R.string.licences_conscrypt_text,
                    R.string.licences_roots to R.string.licences_roots_text,
                    R.string.licences_boringssl to R.string.licences_boringssl_text,
                ),
            )
            heading(text(R.string.licences_in_full), above = 20f)
            val all = LookCards(kit, keys, GAP, ::across, { KEY })
            part(all, above = 4f, high = all::tall)
        })
        (place.kept as Licence?)?.let(::show)
    }

    private fun key(licence: Licence): Key = plainKey(licence.title) { open(licence) }.apply { textSize = 23f }

    /** As many keys side by side as their names leave room for. */
    private fun across(width: Float): Int {
        val wide = keys.maxOf { it.wide() } + 20
        return ((width + GAP) / (wide + GAP)).toInt().coerceIn(1, keys.size)
    }

    private fun open(licence: Licence) {
        place.kept = licence
        show(licence)
        focus()
    }

    private fun show(licence: Licence) {
        val full = Label(kit, 21f, Weight.REGULAR, 29f, Palette.PROSE, maxLines = 2000)
        val scroll = lay(Column(kit).apply {
            title(licence.title)
            words(text(licence.note))
            part(full, above = 26f, high = full::tall)
        })
        read(licence.file) { text ->
            full.text = text
            scroll.refresh()
        }
    }

    /** Closes a licence that is open. */
    override fun back(): Boolean {
        val licence = place.kept as Licence? ?: return false
        place.kept = null
        lift()
        keys[licence.ordinal].requestFocus()
        return true
    }

    private fun read(file: String, done: (String) -> Unit) {
        val activity = host.activity
        Thread({
            val text = try {
                activity.assets.open("licenses/$file").bufferedReader().useLines { lines -> lines.joinToString("\n") { it.replace("\t", "        ") } }
            } catch (e: IOException) {
                Log.e("Welle", "Cannot read $file: $e")
                ""
            }
            activity.runOnUiThread { done(text) }
        }, "licence").start()
    }

    private companion object {
        const val KEY = 68f
        const val GAP = 12f
    }
}
