package me.ri3d.welle.dab

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.util.Log
import me.ri3d.welle.data.Loop
import me.ri3d.welle.data.Spot
import me.ri3d.welle.data.Station
import org.omri.radio.impl.RadioServiceDabImpl
import org.omri.radio.impl.TunerUsb
import org.omri.radio.impl.UsbHelper

/** The adapter as the native library works it. */
internal class NativeAdapter(
    private val usb: UsbManager?,
    private val device: UsbDevice?,
    private val loop: Loop,
    private val events: Adapter.Events,
) : Adapter, TunerUsb.Listener {

    private val name = device?.deviceName.orEmpty()
    private var isClosed = false

    // Only touched on the thread of the library.
    private var connection: UsbDeviceConnection? = null
    private var isAttached = false

    private var signalAt = 0L

    init {
        library.post {
            try {
                if (!open()) failed()
            } catch (e: RuntimeException) {
                failed("$e")
            } catch (e: LinkageError) {
                failed("$e")
            }
        }
    }

    override fun play(station: Station, spot: Spot, programme: Programme) = command {
        val service = RadioServiceDabImpl(programme)
        service.ensembleFrequency = spot.khz * 1000
        service.ensembleId = spot.ensembleId
        service.ensembleEcc = station.ecc
        service.serviceId = station.sid
        UsbHelper.startSrv(name, service)
    }

    override fun stop() = command { UsbHelper.stopSrv(name) }
    override fun scan(from: Int) = command { UsbHelper.startServiceScan(name, from) }
    override fun stopScan() = command { UsbHelper.stopServiceScan(name) }
    override fun retune(khz: Int) = command { UsbHelper.tuneFreq(name, khz * 1000L) }

    override fun close() {
        isClosed = true
        library.post { shut() }
    }

    override fun ready() = tell { ready() }
    override fun failed() = failed("no answer")
    override fun scanning(index: Int) = tell { scanning(index) }

    override fun found(service: RadioServiceDabImpl) {
        val station = service.toStation() ?: return
        tell { found(station) }
    }

    override fun started(service: RadioServiceDabImpl) {
        val programme = service.programme ?: return
        tell { started(programme) }
    }

    override fun stopped(service: RadioServiceDabImpl) {
        val programme = service.programme ?: return
        tell { stopped(programme) }
    }

    override fun reception(locked: Boolean, level: Int) {
        val now = loop.now
        if (now - signalAt < 1000) return
        signalAt = now
        val signal = if (locked) 1 + level.coerceIn(0, 6) / 2 else 0
        tell { signal(signal) }
    }

    override fun trafficNews(sid: Int, on: Boolean) = tell { trafficNews(sid, on) }

    private fun failed(why: String) {
        Log.w("Welle", "DAB adapter: $why")
        tell { failed() }
    }

    private fun tell(event: Adapter.Events.() -> Unit) = loop.post { if (!isClosed) events.event() }

    private fun command(action: () -> Unit) {
        library.post { if (isAttached) action() }
    }

    private fun open(): Boolean {
        val device = device ?: return false
        val connection = usb?.openDevice(device) ?: return false
        this.connection = connection
        if (!connection.claimInterface(device.getInterface(0), true)) return false
        empty(connection, device)

        System.loadLibrary("irtdab")
        val tuner = TunerUsb(device, this)
        UsbHelper.connection = connection
        UsbHelper.deviceAttached(tuner)
        isAttached = true
        UsbHelper.devicePermission(name, true)
        UsbHelper.connection = null
        return true
    }

    /** An answer that nobody has fetched, because Android killed the app, would shift all the later ones. */
    private fun empty(connection: UsbDeviceConnection, device: UsbDevice) {
        val face = device.getInterface(0)
        val from = (0 until face.endpointCount).map(face::getEndpoint).first { it.address == 0x82 }
        val waste = ByteArray(4096)
        repeat(20) { if (connection.bulkTransfer(from, waste, waste.size, 100) <= 0) return }
    }

    private fun shut() {
        if (isAttached) UsbHelper.deviceDetached(name)
        isAttached = false
        try {
            connection?.releaseInterface(device?.getInterface(0))
            connection?.close()
        } catch (e: RuntimeException) {
            Log.w("Welle", "DAB adapter: $e")
        }
        connection = null
    }

    private companion object {
        /**
         * The library keeps the JNI environment of the thread that attached a device, so all calls come from this one.
         * Its own threads, which fetch the sound, inherit the priority.
         */
        val library = Handler(HandlerThread("DAB", Process.THREAD_PRIORITY_AUDIO).apply { start() }.looper)
    }
}
