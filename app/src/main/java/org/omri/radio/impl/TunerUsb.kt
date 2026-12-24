package org.omri.radio.impl

import android.hardware.usb.UsbDevice
import android.util.Log
import org.omri.radioservice.RadioServiceDab

/** The adapter, as the native library tells about it. */
internal class TunerUsb(val usbDevice: UsbDevice, private val listener: Listener) {

    /** Called on the threads of the library. */
    interface Listener {
        /** The adapter is started, or a scan has ended. */
        fun ready()
        fun failed()

        /** An entry of the channel table; the number of entries when the scan is through. */
        fun scanning(index: Int)
        fun found(service: RadioServiceDabImpl)
        fun started(service: RadioServiceDabImpl)
        fun stopped(service: RadioServiceDabImpl)

        /** [level] is 0 to 6. */
        fun reception(locked: Boolean, level: Int)
        fun trafficNews(sid: Int, on: Boolean)
    }

    fun getRadioServices(): List<RadioServiceDab> = emptyList()

    fun callBack(type: Int) = guarded {
        when (type) {
            READY -> listener.ready()
            FAILED -> listener.failed()
        }
    }

    fun scanProgressCallback(index: Int) = guarded { listener.scanning(index) }

    fun serviceFound(service: RadioServiceDab) = guarded { listener.found(service as RadioServiceDabImpl) }

    fun serviceStarted(service: RadioServiceDab) = guarded { listener.started(service as RadioServiceDabImpl) }

    fun serviceStopped(service: RadioServiceDab) = guarded { listener.stopped(service as RadioServiceDabImpl) }

    fun receptionStatistics(locked: Boolean, level: Int) = guarded { listener.reception(locked, level) }

    fun trafficAnnouncement(sid: Int, on: Boolean) = guarded { listener.trafficNews(sid, on) }

    private companion object {
        const val READY = 0
        const val FAILED = 1
    }
}

/** For everything the library calls: an exception that got back to it would end the process. */
internal inline fun guarded(action: () -> Unit) {
    try {
        action()
    } catch (e: Throwable) {
        Log.w("Welle", "DAB: $e")
    }
}
