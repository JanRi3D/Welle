package me.ri3d.welle.screen

import me.ri3d.welle.data.Changes
import me.ri3d.welle.data.PickedFile
import me.ri3d.welle.data.Prefs
import me.ri3d.welle.data.Station
import me.ri3d.welle.net.Playlist
import me.ri3d.welle.net.StreamInfo
import me.ri3d.welle.net.WebHit
import me.ri3d.welle.net.WebSearch

/**
 * What was typed, found and tested on the pages for web radio. It goes with the listener from tab to tab and
 * outlives the screens, see [me.ri3d.welle.ui.Place.kept].
 *
 * [home] is the code of the listener's country, or empty if it is not known.
 */
class WebDesk(search: WebSearch, prefs: Prefs, home: String) {
    val finding = WebFinding(search, prefs, home)
    val opening = WebOpening(search)
    val tests = WebTests(search)

    /** What stands in the fields of the page By hand. */
    var name = ""
    var stream = ""
}

/**
 * Something that the search service is asked for one page. When the page goes away while there is no answer yet, the
 * question ends, and it is asked again as soon as the page is back. [changed] runs when it is asked and when it is answered.
 */
class WebQuestion(private val search: WebSearch, private val changed: () -> Unit) {
    private var open: (() -> Unit)? = null
    private var isShown = false

    /** There is no answer yet. */
    val isOpen get() = open != null

    /** [put] asks the service; what it is given takes the answer. A new question takes the place of the one before. */
    fun <A> ask(put: ((A) -> Unit) -> Unit, answered: (A) -> Unit) {
        open = {
            put { answer ->
                open = null
                answered(answer)
                changed()
            }
        }
        changed()
        if (isShown) open?.invoke()
    }

    fun shown() {
        isShown = true
        open?.invoke()
    }

    fun hidden() {
        isShown = false
        if (isOpen) search.cancel()
    }
}

/**
 * The search on the page Find. Without a name, a country and a genre it finds what is popular at [home]; that is
 * also what the page begins with.
 */
class WebFinding(private val search: WebSearch, private val prefs: Prefs, val home: String) {
    /** What stands in the field for the name. */
    var words = ""

    /** The code of a country, empty for all. */
    var country = ""

    /** The tag of a genre, empty for all. */
    var genre = ""

    /** Null if the service did not answer. */
    var hits: List<WebHit>? = emptyList()
        private set

    /** The hits are the popular stations. */
    var isPopular = true
        private set

    /** The first of the hits that can be seen, to come back to it. */
    var first = 0

    val changes = Changes<WebFinding>()
    private val question = WebQuestion(search) { changes.tell(this) }

    /** The service that was asked last. */
    private var asked: String? = null

    val isSearching get() = question.isOpen

    fun search() {
        val name = words.trim()
        val genre = genre
        isPopular = name.isEmpty() && country.isEmpty() && genre.isEmpty()
        val country = if (isPopular) home else country
        asked = prefs.searchService
        hits = emptyList()
        first = 0
        question.ask({ search.find(name, country, genre, it) }) { hits = it }
    }

    fun shown() {
        question.shown()
        // Whoever chose another service because this one did not answer wants to know whether that helped.
        if (asked == null || hits == null && asked != prefs.searchService) search()
    }

    fun hidden() = question.hidden()
}

/** The playlist on the page Playlist. */
class WebOpening(private val search: WebSearch) {
    enum class Origin { NONE, FILE, ADDRESS }

    /** What stands in the field for the address. */
    var address = ""

    /** Where the last playlist was looked for. */
    var origin = Origin.NONE
        private set

    /** Null as long as there is none, and if none was found. */
    var playlist: Playlist? = null
        private set

    /** The first of the stations that can be seen, to come back to it. */
    var first = 0

    val changes = Changes<WebOpening>()
    private val question = WebQuestion(search) { changes.tell(this) }

    val isLoading get() = question.isOpen

    fun open(file: PickedFile) = ask(Origin.FILE) { search.open(file, it) }
    fun open(address: String) = ask(Origin.ADDRESS) { search.open(address, it) }

    private fun ask(origin: Origin, put: ((Playlist?) -> Unit) -> Unit) {
        this.origin = origin
        playlist = null
        first = 0
        question.ask(put) { playlist = it }
    }

    fun shown() = question.shown()
    fun hidden() = question.hidden()
}

/** Finds out whether the listener's own stations answer, one at a time. Stations go by their id. */
class WebTests(private val search: WebSearch) {
    private val results = HashMap<String, StreamInfo?>()
    private var current = ""

    /** The first of the stations that can be seen, to come back to it. */
    var first = 0

    val changes = Changes<WebTests>()
    private val question = WebQuestion(search) { changes.tell(this) }

    fun test(station: Station) {
        current = station.id
        results.remove(station.id)
        question.ask({ search.test(station, it) }) { results[station.id] = it }
    }

    fun isRunning(id: String) = question.isOpen && id == current

    fun isDone(id: String) = id in results

    /** What the station sends, or null if it did not answer. */
    fun result(id: String): StreamInfo? = results[id]

    fun shown() = question.shown()
    fun hidden() = question.hidden()
}
