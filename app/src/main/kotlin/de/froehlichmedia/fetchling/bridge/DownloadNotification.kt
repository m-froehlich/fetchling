// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.ui.MainActivity

/** The button of the notification: cancels all downloads. */
class CancelReceiver : BroadcastReceiver()
{
    override fun onReceive(context: Context?, intent: Intent?) = Requests.cancelAll()
}

/**
 * The one notification for all running downloads.
 */
class DownloadNotification(private val context: Context)
{
    private val manager = context.getSystemService(NotificationManager::class.java)
    
    init
    {
        val name = context.getString(R.string.notification_channel)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_LOW))
    }
    
    /**
     * @param running the running downloads, at least one
     */
    fun build(running: List<BridgeRequest>): Notification
    {
        val single = running.singleOrNull()
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getBroadcast(context, 0, Intent(context, CancelReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val icon = Icon.createWithResource(context, R.drawable.ic_notification)
        val builder = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(icon, context.getString(R.string.cancel), cancel).build())
        if (single == null)
        {
            return builder.setContentTitle(context.getString(R.string.notification_several, running.size)).build()
        }
        val percent = percent(single)
        return builder
            .setContentTitle(DisplayText.fileName(single.url).ifEmpty { DisplayText.host(single.url) })
            .setContentText(context.getString(R.string.download_for, single.client.label))
            .setProgress(100, percent ?: 0, percent == null)
            .build()
    }
    
    fun show(notification: Notification) = manager.notify(ID, notification)
    
    fun hide() = manager.cancel(ID)
    
    companion object
    {
        const val ID = 1
        private const val CHANNEL = "downloads"
        
        /** @return the progress of [request], or null if the size is unknown */
        fun percent(request: BridgeRequest): Int? =
            if (request.totalSize > 0) (request.received * 100 / request.totalSize).toInt().coerceIn(0, 100) else null
    }
}
