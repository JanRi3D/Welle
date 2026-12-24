package org.omri.radio.impl

import org.omri.radioservice.metadata.TextualDabDynamicLabelPlusItem

/** A piece of the text whose meaning the station tells: a title, an artist. */
internal class TextualDabDynamicLabelPlusItemImpl : TextualDabDynamicLabelPlusItem {
    /** After ETSI TS 102 980, annex A. */
    var dlPlusContentType = 0
    var bytes = ByteArray(0)
        private set
    var charset = 0
        private set

    fun setDlPlusContentText(bytes: ByteArray, charset: Int) {
        this.bytes = bytes
        this.charset = charset
    }
}
