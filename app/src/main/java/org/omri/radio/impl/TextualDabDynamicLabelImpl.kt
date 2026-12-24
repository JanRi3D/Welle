package org.omri.radio.impl

import org.omri.radioservice.metadata.Textual
import org.omri.radioservice.metadata.TextualDabDynamicLabelPlusItem

/** The line of text of a station, as bytes in the alphabet [charset]. */
internal class TextualDabDynamicLabelImpl : Textual {
    var bytes = ByteArray(0)
        private set
    var charset = 0
        private set

    /** Whether the song that [items] name is on. */
    var isItemRunning = false
        private set
    val items = ArrayList<TextualDabDynamicLabelPlusItemImpl>()

    fun setTextBytes(bytes: ByteArray, charset: Int) {
        this.bytes = bytes
        this.charset = charset
    }

    fun setItemRunning(on: Boolean) {
        isItemRunning = on
    }

    fun setItemToggled(on: Boolean) = Unit

    fun addDlPlusItem(item: TextualDabDynamicLabelPlusItem) = guarded { items.add(item as TextualDabDynamicLabelPlusItemImpl) }
}
