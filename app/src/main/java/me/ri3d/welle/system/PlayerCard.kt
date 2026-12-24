package me.ri3d.welle.system

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Bitmap
import android.os.Build
import me.ri3d.welle.MainActivity
import me.ri3d.welle.R

/** The radio in the notification bar: the station, what it says, its picture, and the buttons. */
internal class PlayerCard(private val context: Context, private val controls: MediaControls) {
    private val bar = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun draw(onAir: OnAir, picture: Bitmap?, texts: Resources): Notification {
        val card = if (Build.VERSION.SDK_INT >= 26) onChannel(texts) else old()
        card.setSmallIcon(R.drawable.ic_radio)
            .setContentTitle(onAir.name)
            .setContentText(onAir.text)
            .setLargeIcon(picture?.let { Cover.square(it, context.resources.getDimensionPixelSize(android.R.dimen.notification_large_icon_width)) })
            .setContentIntent(PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), Order.TICKET))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (Build.VERSION.SDK_INT >= 17) card.setShowWhen(false) else card.setWhen(0)
        if (onAir.hasButtons) {
            card.button(R.drawable.ic_previous, texts.getString(R.string.system_previous), Order.PREV)
            if (onAir.isOn) card.button(R.drawable.ic_pause, texts.getString(R.string.system_pause), Order.PAUSE)
            else card.button(R.drawable.ic_play, texts.getString(R.string.system_play), Order.PLAY)
            card.button(R.drawable.ic_next, texts.getString(R.string.system_next), Order.NEXT)
        }
        if (Build.VERSION.SDK_INT >= 21) dress(card)
        controls.dress(card, onAir)
        return card.build()
    }

    /** The controls of a player need no permission, unlike all other notifications from Android 13 on. */
    @SuppressLint("NotificationPermission")
    fun show(card: Notification) = bar.notify(ID, card)

    @Suppress("DEPRECATION")
    private fun old() = Notification.Builder(context)

    @Suppress("DEPRECATION")
    private fun Notification.Builder.button(icon: Int, name: String, order: Order) = addAction(icon, name, order.ticket(context))

    @TargetApi(21)
    private fun dress(card: Notification.Builder) {
        card.setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
        // Otherwise Android keeps it back for ten seconds.
        if (Build.VERSION.SDK_INT >= 31) card.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
    }

    @TargetApi(26)
    private fun onChannel(texts: Resources): Notification.Builder {
        // Known already as a rule; then only the name is taken over, which may be in another language.
        val channel = NotificationChannel(CHANNEL, texts.getString(R.string.system_channel), NotificationManager.IMPORTANCE_LOW)
        channel.setShowBadge(false)
        bar.createNotificationChannel(channel)
        return Notification.Builder(context, CHANNEL)
    }

    companion object {
        const val ID = 1
        private const val CHANNEL = "radio"
    }
}
