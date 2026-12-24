package me.ri3d.welle.dab

/** Reads the texts of DAB: bytes in one of several alphabets, with signs for breaks in between (ETSI TS 101 756). */
internal object DabText {
    private const val EBU_LATIN = 0
    private const val UCS_2 = 6
    private const val UTF_8 = 15

    /** The complete EBU Latin alphabet, 16 letters to a line. Two line breaks and a soft hyphen have taken unused places. */
    private const val EBU_LETTERS =
        "\u0000ĘĮŲĂĖĎȘȚĊ\n\nĠĹŻŃ" +
            "ąęįųăėďșțċŇĚġĺż\u00AD" +
            " !\"#ł%&'()*+,-./" +
            "0123456789:;<=>?" +
            "@ABCDEFGHIJKLMNO" +
            "PQRSTUVWXYZ[Ů]Ł_" +
            "Ąabcdefghijklmno" +
            "pqrstuvwxyz«ů»ĽĦ" +
            "áàéèíìóòúùÑÇŞß¡Ÿ" +
            "âäêëîïôöûüñçşğıÿ" +
            "ĶŅ©ĢĞěňőŐ€£\$ĀĒĪŪ" +
            "ķņĻģļİńűŰ¿ľ°āēīū" +
            "ÁÀÉÈÍÌÓÒÚÙŘČŠŽÐĿ" +
            "ÂÄÊËÎÏÔÖÛÜřčšžđŀ" +
            "ÃÅÆŒŷÝÕØÞŊŔĆŚŹŤð" +
            "ãåæœŵýõøþŋŕćśźťħ"

    fun read(bytes: ByteArray, charset: Int): String = clean(
        when (charset) {
            EBU_LATIN -> String(CharArray(bytes.size) { EBU_LETTERS[bytes[it].toInt() and 0xFF] })
            UCS_2 -> String(bytes, 0, bytes.size and 1.inv(), Charsets.UTF_16BE)
            UTF_8 -> String(bytes, Charsets.UTF_8)
            else -> String(bytes, Charsets.ISO_8859_1)
        },
    )

    /** Makes one line of it: breaks become blanks. Soft hyphens go, and halves of letters where a text was cut. */
    fun clean(text: String): String {
        val line = StringBuilder(text.length)
        for (char in text) {
            when {
                char == '\u001F' || char == '\u00AD' || char == '\uFEFF' || char == '\uFFFD' -> Unit
                char.isWhitespace() -> if (line.isNotEmpty() && line.last() != ' ') line.append(' ')
                char.isISOControl() -> Unit
                else -> line.append(char)
            }
        }
        return line.trim().toString()
    }
}
