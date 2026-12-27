// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.RemoteException
import de.froehlichmedia.downloadbridge.IDownload
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.downloadbridge.IDownloadCallback
import de.froehlichmedia.fetchling.net.Downloader
import de.froehlichmedia.fetchling.net.RequestRules
import de.froehlichmedia.fetchling.ui.ConfirmActivity
import okhttp3.OkHttpClient

/**
 * The bridge as clients see it, see contract/SPEC.md. The service only lives while a client is bound; nothing starts it otherwise.
 */
class BridgeService : Service()
{
    private val main = Handler(Looper.getMainLooper())
    private val settings by lazy { Settings(this) }
    private val notifications by lazy { DownloadNotification(this) }
    private val onChange = Runnable { showProgress() }
    private var inForeground = false
    
    private val bridge = object : IDownloadBridge.Stub()
    {
        override fun getVersion(): Int = IDownloadBridge.VERSION
        
        override fun fetch(url: String?, offset: Long, callback: IDownloadCallback?): IDownload?
        {
            requireNotNull(callback) { "callback is missing" }
            val uid = Binder.getCallingUid()
            // From here on this app acts for itself, not in the name of the client.
            val identity = Binder.clearCallingIdentity()
            try
            {
                return accept(uid, url, offset, callback)
            }
            finally
            {
                Binder.restoreCallingIdentity(identity)
            }
        }
    }
    
    private fun accept(uid: Int, url: String?, offset: Long, callback: IDownloadCallback): IDownload
    {
        val strict = settings.strict
        val check = RequestRules.check(url, offset, strict)
        val client = Client.of(packageManager, uid)
        val address = check.url
        if (address == null || client == null)
        {
            callback.onFinished(if (address == null) check.status else IDownloadBridge.STATUS_INTERNAL_ERROR, 0)
            return NO_DOWNLOAD
        }
        val request = BridgeRequest(client, address, offset, callback, Downloader(httpClient, strict))
        if (!Requests.add(request))
        {
            request.refuse(IDownloadBridge.STATUS_BUSY)
            return request.handle
        }
        request.watch()
        if (settings.isAllowed(client))
        {
            request.allow()
        }
        else
        {
            ask(request, callback)
        }
        return request.handle
    }
    
    /** Android does not let this app open a window from here, so the client does it with this PendingIntent. */
    private fun ask(request: BridgeRequest, callback: IDownloadCallback)
    {
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT
        val confirmation = PendingIntent.getActivity(this, request.id, ConfirmActivity.intent(this, request.id), flags)
        try
        {
            callback.onConfirmationRequired(confirmation)
        }
        catch (_: RemoteException)
        {
            request.cancel()
        }
    }
    
    override fun onCreate()
    {
        super.onCreate()
        Requests.addListener(onChange)
    }
    
    override fun onBind(intent: Intent?): IBinder = bridge
    
    override fun onUnbind(intent: Intent?): Boolean
    {
        // The last client is gone.
        Requests.cancelAll()
        return false
    }
    
    override fun onDestroy()
    {
        Requests.removeListener(onChange)
        main.removeCallbacks(onChange)
        Requests.cancelAll()
        hideProgress()
        super.onDestroy()
    }
    
    /** Android ends the foreground time after some hours. The download goes on without it as long as the client is bound. */
    override fun onTimeout(startId: Int, fgsType: Int) = hideProgress()
    
    private fun showProgress()
    {
        main.removeCallbacks(onChange)
        val running = Requests.running()
        if (running.isEmpty())
        {
            hideProgress()
            return
        }
        val notification = notifications.build(running)
        if (!inForeground)
        {
            inForeground = enterForeground(notification)
        }
        // Without the foreground, the notification still shows the progress and offers cancelling.
        notifications.show(notification)
        main.postDelayed(onChange, PROGRESS_MILLIS)
    }
    
    /** @return false if Android refuses it, which is possible while no window of this app is visible */
    private fun enterForeground(notification: android.app.Notification): Boolean = try
    {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        {
            startForeground(DownloadNotification.ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        }
        else
        {
            startForeground(DownloadNotification.ID, notification)
        }
        true
    }
    catch (_: IllegalStateException)
    {
        false
    }
    catch (_: SecurityException)
    {
        false
    }
    
    private fun hideProgress()
    {
        if (inForeground)
        {
            stopForeground(STOP_FOREGROUND_REMOVE)
            inForeground = false
        }
        notifications.hide()
    }
    
    companion object
    {
        private const val PROGRESS_MILLIS = 1000L
        
        private val NO_DOWNLOAD = object : IDownload.Stub()
        {
            override fun cancel() = Unit
        }
        
        /** Replaced in tests. */
        internal var httpClient: OkHttpClient = Downloader.createClient()
    }
}
