// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.demo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog

/**
 * Keeps this app from being frozen during a download. Android freezes an app soon after the user has left it, and then nobody reads
 * what the bridge sends. The foreground service of the bridge does not help, as it only protects the bridge.
 *
 * Apps that Android keeps running anyway, such as the current keyboard, do not need this.
 */
class KeepAliveService : Service()
{
    override fun onBind(intent: Intent?): IBinder? = null
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int
    {
        val name = getString(R.string.keep_alive)
        val channel = NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(name).build()
        try
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            {
                startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            }
            else
            {
                startForeground(1, notification)
            }
        }
        catch (e: IllegalStateException)
        {
            // The download goes on, but may be interrupted in the background.
            DiagnosticLog.record("keeping alive refused", e)
            stopSelf()
        }
        return START_NOT_STICKY
    }
    
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()
    
    companion object
    {
        private const val CHANNEL = "download"
        
        /** To be called while an activity is visible. */
        fun start(context: Context)
        {
            context.startService(Intent(context, KeepAliveService::class.java))
        }
        
        fun stop(context: Context)
        {
            context.stopService(Intent(context, KeepAliveService::class.java))
        }
    }
}
