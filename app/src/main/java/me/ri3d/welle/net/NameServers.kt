package me.ri3d.welle.net

import android.annotation.TargetApi
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import java.net.InetAddress

/** The name servers of the network the device is in. */
internal object NameServers {
    private val ADDRESS = Regex("[0-9a-fA-F.:]+(%\\w+)?")

    fun of(context: Context): List<InetAddress> = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) FromNetwork.of(context) else fromProperties()
    } catch (e: Exception) {
        Log.w("Welle", "Cannot tell the name servers: $e")
        emptyList()
    }

    /** Older systems write them into their properties, for which there is no public class. */
    private fun fromProperties(): List<InetAddress> {
        val get = Class.forName("android.os.SystemProperties").getMethod("get", String::class.java)
        return listOf("net.dns1", "net.dns2").map { get.invoke(null, it) as String }
            // Anything but a number would be looked up as a name.
            .filter(ADDRESS::matches).map(InetAddress::getByName)
    }

    @TargetApi(Build.VERSION_CODES.M)
    private object FromNetwork {
        fun of(context: Context): List<InetAddress> {
            val networks = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            return networks.activeNetwork?.let(networks::getLinkProperties)?.dnsServers.orEmpty()
        }
    }
}
