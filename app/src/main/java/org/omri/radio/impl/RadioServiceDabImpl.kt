package org.omri.radio.impl

import me.ri3d.welle.dab.Programme
import me.ri3d.welle.dab.toRadioText
import me.ri3d.welle.dab.toSlide
import org.omri.radioservice.RadioServiceDab
import org.omri.radioservice.RadioServiceDabComponent
import org.omri.radioservice.metadata.TermId
import org.omri.radioservice.metadata.Textual
import org.omri.radioservice.metadata.VisualDabSlideShow

/** A station: the library fills in what it finds while scanning; to play one, it is told the four numbers and sends to [programme]. */
internal class RadioServiceDabImpl(val programme: Programme? = null) : RadioServiceDab {
    /** In hertz. */
    var ensembleFrequency = 0
    var ensembleId = 0
    var ensembleEcc = 0
    var serviceId = 0

    var ensembleLabel: String? = null
    var ensembleShortLabel: String? = null
    var serviceLabel: String? = null
    var shortLabel: String? = null
    var isCaProtected = false
        private set
    var isProgrammeService = false
        private set
    val components = ArrayList<RadioServiceDabComponentImpl>()

    fun setIsCaProtected(on: Boolean) {
        isCaProtected = on
    }

    fun setIsProgrammeService(on: Boolean) {
        isProgrammeService = on
    }

    fun addServiceComponent(component: RadioServiceDabComponent) = guarded { components.add(component as RadioServiceDabComponentImpl) }

    fun setCaId(id: Int) = Unit
    fun addGenre(genre: TermId) = Unit

    fun audioFormatChanged(type: Int, channels: Int, rate: Int, sbr: Boolean, ps: Boolean) = guarded { programme?.format(type, channels, rate, sbr, ps) }

    fun audioData(data: ByteArray, channels: Int, rate: Int) = guarded { programme?.frame(data) }

    /** The library spells it like this. */
    fun labeReceived(label: Textual) = guarded { programme?.text((label as TextualDabDynamicLabelImpl).toRadioText()) }

    fun slideshowReceived(slide: VisualDabSlideShow) = guarded { (slide as VisualDabSlideShowImpl).toSlide()?.let { programme?.slide(it) } }
}
