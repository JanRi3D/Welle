package me.ri3d.welle.dab

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.parcel

/** Android's USB. */
internal class UsbPort(private val context: Context, private val loop: Loop) : Port {
    override var listener: Port.Listener? = null

    /** Null on devices without USB. */
    private val usb = context.getSystemService(Context.USB_SERVICE) as UsbManager?
    private var devices = emptyMap<String, UsbDevice>()

    private val answer = context.packageName + ".USB_ANSWER"

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == UsbManager.ACTION_USB_DEVICE_ATTACHED) {
                listener?.plugged()
                return
            }
            val name = intent.parcel<UsbDevice>(UsbManager.EXTRA_DEVICE)?.deviceName ?: return
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_DETACHED -> listener?.unplugged(name)
                answer -> listener?.answered(name, intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
            }
        }
    }

    init {
        val filter = IntentFilter(answer)
        filter.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        filter.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
    }

    override fun devices(): Map<String, Boolean> {
        devices = try {
            usb?.deviceList.orEmpty().filterValues { it.vendorId == 0x16C0 && it.productId == 0x05DC }
        } catch (e: RuntimeException) {
            // Without a USB service behind it, the UsbManager throws.
            emptyMap()
        }
        return devices.mapValues { (_, device) -> device.isAdapter() }
    }

    override fun isAllowed(name: String): Boolean {
        val device = devices[name] ?: return false
        return usb?.hasPermission(device) == true
    }

    override fun ask(name: String) {
        val device = devices[name] ?: return
        // Android writes the answer into the intent, so it has to be mutable and must not be open to other apps.
        val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(context, 0, Intent(answer).setPackage(context.packageName), flags)
        try {
            usb?.requestPermission(device, intent)
        } catch (e: RuntimeException) {
            Log.w("Welle", "USB: cannot ask for the adapter: $e")
        }
    }

    override fun connect(name: String, events: Adapter.Events): Adapter = NativeAdapter(usb, devices[name], loop, events)
}

/** The USB number alone says little: hobbyists share it. */
private fun UsbDevice.isAdapter(): Boolean {
    if (interfaceCount == 0) return false
    val face = getInterface(0)
    val bulk = (0 until face.endpointCount).map(face::getEndpoint).filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }.map { it.address }
    return 0x02 in bulk && 0x82 in bulk
}
