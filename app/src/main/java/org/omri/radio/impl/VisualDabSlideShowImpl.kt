package org.omri.radio.impl

import org.omri.radioservice.metadata.VisualDabSlideShow

/** A picture of a station. */
internal class VisualDabSlideShowImpl : VisualDabSlideShow {
    var visualData = ByteArray(0)

    fun setContentName(name: String?) = Unit
    fun setVisualMimeType(type: Int) = Unit
    fun setContentType(type: Int) = Unit
    fun setContentSubType(type: Int) = Unit
    fun setAlternativeLocationURL(url: String?) = Unit
    fun setSlideId(id: Int) = Unit
    fun setCategoryText(text: String?) = Unit
    fun setCategoryId(id: Int) = Unit
    fun setCategoryClickThroughLink(url: String?) = Unit
}
