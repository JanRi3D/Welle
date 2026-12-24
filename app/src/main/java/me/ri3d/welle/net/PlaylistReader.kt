package me.ri3d.welle.net

/** Reads the small files that lead to a station: M3U and PLS. */
object PlaylistReader {
    /** [name] is empty if the playlist does not give one. */
    class Entry(val name: String, val url: String)

    private val file = Regex("^\\s*file(\\d*)\\s*=(.*)$", RegexOption.IGNORE_CASE)
    private val title = Regex("^\\s*title(\\d*)\\s*=(.*)$", RegexOption.IGNORE_CASE)

    /** Enough for more stations than there are. */
    private const val MOST_LINES = 50_000

    /**
     * The stations in a playlist that was loaded from [base], which may be empty if it was a file. Addresses
     * that do not lead to the web are left out. Null if this is no playlist or one of HTTP Live Streaming,
     * which is a station itself.
     */
    fun read(text: String, base: String): List<Entry>? {
        val lines = text.removePrefix("\uFEFF").lineSequence().take(MOST_LINES).toList()
        val first = lines.firstOrNull { it.isNotBlank() }?.trim() ?: return null
        val from = Address.of(base)
        val link = { to: String -> (if (from != null) from.resolve(to) else Address.of(to))?.toString() }
        return when {
            first.startsWith("[playlist]", ignoreCase = true) || lines.any(::isFile) -> pls(lines, link)
            isHls(text) -> null
            first.startsWith("#EXT", ignoreCase = true) -> m3u(lines, link)
            // Without a first line that says so, only a list of whole addresses counts as one.
            lines.any { !it.trim().startsWith("#") && Address.of(it) != null } && !first.startsWith("<") -> m3u(lines, link)
            else -> null
        }
    }

    /** Long lists have thousands of lines, so the pattern looks only at those that may fit. */
    private fun isFile(line: String) = line.trimStart().startsWith("file", ignoreCase = true) && file.matches(line)

    /** Whether this is a playlist of HTTP Live Streaming. */
    internal fun isHls(text: String) = text.contains("#EXT-X-")

    private fun m3u(lines: List<String>, link: (String) -> String?): List<Entry> {
        val entries = ArrayList<Entry>()
        var name = ""
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("#EXTINF", ignoreCase = true)) name = nameOf(trimmed)
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
            link(trimmed)?.let { entries += Entry(name, it) }
            name = ""
        }
        return entries
    }

    /** What follows the first comma that is not part of a quoted attribute. */
    private fun nameOf(line: String): String {
        var quoted = false
        for ((i, c) in line.withIndex()) {
            if (c == '"') quoted = !quoted
            if (c == ',' && !quoted) return line.substring(i + 1).trim()
        }
        return ""
    }

    private fun pls(lines: List<String>, link: (String) -> String?): List<Entry> {
        val names = HashMap<Int, String>()
        val files = ArrayList<Pair<Int, String>>()
        for (line in lines) {
            title.find(line)?.let { names[it.number] = it.groupValues[2].trim() }
            file.find(line)?.let { files += it.number to it.groupValues[2].trim() }
        }
        return files.sortedBy { it.first }.mapNotNull { (number, to) ->
            if (to.isEmpty()) null else link(to)?.let { Entry(names[number].orEmpty(), it) }
        }
    }

    private val MatchResult.number get() = groupValues[1].toIntOrNull() ?: 0
}
