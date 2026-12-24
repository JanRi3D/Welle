package me.ri3d.welle.net

import me.ri3d.welle.audio.RadioText
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Reads the texts that web stations send between their sound. */
internal object Titles {
    /** Latin-1 as everyone writes it, with quotation marks where the standard has nothing. */
    private val latin: Charset = Charset.forName("windows-1252")

    private val space = Regex("[\\s\\u0000-\\u001f\\u00a0]+")
    private val entity = Regex("&(#\\d{2,5}|#x[0-9a-fA-F]{2,4}|amp|quot|apos|lt|gt|nbsp);")
    private val field = Regex("(\\w+)=\"((?:[^\"\\\\]|\\\\.)*)\"")
    private val spot = Regex("song_spot=\\\\*\"(\\w*)")
    private val pause = Regex("ad_?break\\w*|spot block( end)?|ads - block", RegexOption.IGNORE_CASE)
    private val ending = Regex("\\.(mp3|aac|m4a|wav|wma|flac|ogg)$", RegexOption.IGNORE_CASE)
    private val advert = Regex("\\b(spot|advert\\w*|commercials?|promo)\\b", RegexOption.IGNORE_CASE)

    /** Stations write UTF-8 or Latin-1 and do not say which. */
    fun decode(bytes: ByteArray, from: Int = 0, count: Int = bytes.size - from): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes, from, count)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, from, count, latin)
    }

    /** The title in a block like "StreamTitle='Artist - Title';StreamUrl='';". */
    fun ofBlock(block: String): RadioText? {
        val start = block.indexOf(TITLE, ignoreCase = true)
        if (start < 0) return null
        val rest = block.substring(start + TITLE.length)
        // The title may have apostrophes of its own.
        val end = rest.indexOf("';")
        return read(if (end >= 0) rest.substring(0, end) else rest.trimEnd('\u0000', ' ', ';').removeSuffix("'"))
    }

    /** "Artist - Title" is a song, anything else a text. Null if there is nothing to read. */
    fun read(all: String): RadioText? {
        val line = all.take(LONGEST)
        if (line.startsWith("<?xml") || line.startsWith("{\"") || pause.matches(line.trim())) return null // meant for a program
        // Some write Title~Artist~Album~1985~... with the time in it, which goes on.
        val parts = line.split('~')
        if (parts.size > 6) return song(parts[1], parts[0])

        val fields = field.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
        val title = fields["title"] ?: fields["text"]
        if (title == null) {
            val text = clean(line)
            return if (" - " in text) made(text.substringBefore(" - "), text.substringAfter(" - ")) else plain(text)
        }
        // What advertising systems write: Artist - text="Title" song_spot="M" length="00:03:24"
        val artist = fields["artist"] ?: line.substring(0, field.find(line)!!.range.first).trimEnd(' ', '-')
        val music = spot.find(line)?.groupValues?.get(1).let { it == null || it == "M" }
        return when {
            music -> song(unquote(artist), unquote(title))
            artist.isBlank() || advert.containsMatchIn(title) -> null
            else -> plain(clean(unquote(title)))
        }
    }

    fun song(artist: String, title: String): RadioText? = made(clean(artist), clean(title))

    private fun made(artist: String, title: String): RadioText? {
        val by = artist.trim(' ', '-')
        val name = title.trimStart().trimEnd(' ', '-')
        return if (by.isEmpty() || name.isEmpty()) plain(by + name) else RadioText("$by - $name", name, by).takeIf(::isReadable)
    }

    private fun plain(text: String) = RadioText(text.trim(' ', '-')).takeIf(::isReadable)

    /** Some stations send nothing but numbers of theirs. */
    private fun isReadable(text: RadioText) = text.text.any(Char::isLetter)

    private fun unquote(text: String) = text.replace("\\\"", "\"").replace("\\'", "'")

    /** One line without the ending of a file, and with the characters that some stations write as in a web page. */
    private fun clean(text: String): String =
        entity.replace(text.take(LONGEST)) {
            when (val name = it.groupValues[1]) {
                "amp" -> "&"
                "quot" -> "\""
                "apos" -> "'"
                "lt" -> "<"
                "gt" -> ">"
                "nbsp" -> " "
                else -> (if (name[1] == 'x') name.substring(2).toInt(16) else name.substring(1).toInt()).toChar().toString()
            }
        }.replace(space, " ").trim().replace(ending, "")

    private const val TITLE = "StreamTitle='"

    /** More letters are no title but a mistake, and the patterns here would take very long to read them. */
    private const val LONGEST = 500
}
