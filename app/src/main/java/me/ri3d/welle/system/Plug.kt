package me.ri3d.welle.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import me.ri3d.welle.data.parcel

/** Tells when the adapter is [pulled] out or loses its power, also while the radio is closed and does not use it. */
internal class Plug(context: Context, private val pulled: () -> Unit) : BroadcastReceiver() {
    init {
        // From Android 14 on, an app that rests hears of it only when it is used again. That is too late to be of any use.
        if (Build.VERSION.SDK_INT < 34) context.registerReceiver(this, IntentFilter(UsbManager.ACTION_USB_DEVICE_DETACHED))
    }

    override fun onReceive(context: Context, intent: Intent) {
        val device = intent.parcel<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
        if (device.vendorId == VENDOR && device.productId == PRODUCT) pulled()
    }

    /** The same as in usb_adapter.xml. */
    private companion object {
        const val VENDOR = 5824
        const val PRODUCT = 1500
    }
}
