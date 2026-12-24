package org.omri.radio.impl

import org.omri.radioservice.RadioServiceDabComponent
import org.omri.radioservice.RadioServiceDabUserApplication

/** One part of a station. The primary one is the programme itself. */
internal class RadioServiceDabComponentImpl : RadioServiceDabComponent {
    /** In kbit/s. */
    var scBitrate = 0

    /** How it is sent: 0 is a stream of sound. */
    var tmId = 0

    /** Of a stream of sound: 63 for DAB+, 0 for DAB. */
    var serviceComponentType = 0
    var isScPrimary = false
        private set
    var isScCaFlagSet = false
        private set

    fun setIsScPrimary(on: Boolean) {
        isScPrimary = on
    }

    fun setIsScCaFlagSet(on: Boolean) {
        isScCaFlagSet = on
    }

    fun setServiceId(id: Int) = Unit
    fun setSubchannelId(id: Int) = Unit
    fun setScLabel(label: String?) = Unit
    fun setPacketAddress(address: Int) = Unit
    fun setServiceComponentIdWithinService(id: Int) = Unit
    fun setDatagroupTransportUsed(on: Boolean) = Unit
    fun setMscStartAddress(address: Int) = Unit
    fun setSubchannelSize(size: Int) = Unit
    fun setProtectionLevel(level: Int) = Unit
    fun setProtectionType(type: Int) = Unit
    fun setUepTableIndex(index: Int) = Unit
    fun setIsFecSchemeApplied(on: Boolean) = Unit
    fun addScUserApplication(application: RadioServiceDabUserApplication) = Unit
}
