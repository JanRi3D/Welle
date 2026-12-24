package me.ri3d.welle.screen

import me.ri3d.welle.R
import me.ri3d.welle.ui.Kit
import java.text.Collator
import java.util.Locale

/** A country or a genre to search in. The search service knows it by its [code]; an empty one stands for all. */
class WebChoice(val name: String, val code: String)

/** What the search for web stations can be narrowed to. */
object WebChoices {
    internal val COUNTRIES = listOf("DE", "AT", "CH", "GB", "IE", "FR", "NL", "BE", "LU", "IT", "ES", "PT", "PL", "CZ", "DK", "SE", "NO", "FI", "US", "CA")
    internal val GENRES = listOf(
        "pop", "rock", "news", "classical", "jazz", "electronic", "oldies", "hits", "dance", "talk", "schlager", "alternative", "metal",
        "hip hop", "country", "kids", "culture",
    )

    /** All countries first, then A to Z. The listener's own is always there. */
    fun countries(kit: Kit, home: String): List<WebChoice> =
        listOf(WebChoice(kit.text(R.string.web_all_countries), "")) + sorted(kit.texts(R.array.web_countries), home, kit.locale)

    fun genres(kit: Kit): List<WebChoice> =
        listOf(WebChoice(kit.text(R.string.web_all_genres), "")) + GENRES.zip(kit.texts(R.array.web_genres)) { code, name -> WebChoice(name, code) }

    internal fun sorted(names: Array<String>, home: String, locale: Locale): List<WebChoice> {
        val listed = COUNTRIES.zip(names) { code, name -> WebChoice(name, code) }
        val own = if (home.isEmpty() || home in COUNTRIES) emptyList() else listOf(WebChoice(Locale("", home).getDisplayCountry(locale), home))
        return (listed + own).sortedWith(compareBy(Collator.getInstance(locale)) { it.name })
    }
}
