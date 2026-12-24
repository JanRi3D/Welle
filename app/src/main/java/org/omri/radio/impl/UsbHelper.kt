package org.omri.radio.impl

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import org.omri.radioservice.RadioServiceDab

/**
 * The way into the native library.
 *
 * All calls have to come from one thread. The library finds this class and the others of this package by their
 * names, and each of their methods by name and signature. One that it does not find ends the process, so they are
 * all here, also those whose values Welle does not need.
 */
internal object UsbHelper {
    /** The library asks for it in the middle of [devicePermission]. */
    var connection: UsbDeviceConnection? = null

    @JvmStatic
    fun getInstance() = this

    /** Called from inside of [deviceAttached]; Welle has the permission by then. */
    fun requestPermission(device: UsbDevice) = Unit

    fun openDevice(device: UsbDevice): UsbDeviceConnection? = connection

    external fun deviceAttached(tuner: TunerUsb)
    external fun devicePermission(name: String, granted: Boolean)

    /** Returns when all threads of the library that use the device have ended. */
    external fun deviceDetached(name: String)
    external fun startSrv(name: String, service: RadioServiceDab)
    external fun stopSrv(name: String)
    external fun tuneFreq(name: String, hertz: Long)
    external fun startServiceScan(name: String, from: Int)
    external fun stopServiceScan(name: String)
}
