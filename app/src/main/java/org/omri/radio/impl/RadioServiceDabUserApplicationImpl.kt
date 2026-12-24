package org.omri.radio.impl

import org.omri.radioservice.RadioServiceDabUserApplication

/** What a station sends besides the sound. The library decodes text and slides without asking about them. */
internal class RadioServiceDabUserApplicationImpl : RadioServiceDabUserApplication {
    fun setUserApplicationType(type: Int) = Unit
    fun setIsCaProtected(on: Boolean) = Unit
    fun setCaOrganization(id: Int) = Unit
    fun setIsXpadApptype(on: Boolean) = Unit
    fun setXpadApptype(type: Int) = Unit
    fun setIsDatagroupsUsed(on: Boolean) = Unit
    fun setDSCTy(type: Int) = Unit
    fun setUappdata(data: ByteArray?) = Unit
}
