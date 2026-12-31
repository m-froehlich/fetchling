// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.app.ActivityManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.RemoteException
import de.froehlichmedia.downloadbridge.IDownload
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.downloadbridge.IDownloadCallback
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog
import de.froehlichmedia.fetchling.diagnostics.Heartbeat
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
    private val policy by lazy { Policy(settings) }
    private val history by lazy { History(this) }
    private val notifications by lazy { DownloadNotification(this) }
    private val onChange = Runnable { showProgress() }
    private var inForeground = false
    private var ticks = 0
    private var lastReceived = -1L
    
    /** Keeps the device from sleeping while data flows; a foreground service alone does not. */
    private val wakeLock by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fetchling:download").apply {
            setReferenceCounted(false)
        }
    }
    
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
            DiagnosticLog.record("refused a request of uid $uid: address status ${check.status}, client $client")
            callback.onFinished(if (address == null) check.status else IDownloadBridge.STATUS_INTERNAL_ERROR, 0)
            return NO_DOWNLOAD
        }
        settings.forgetOutdated(client)
        lateinit var request: BridgeRequest
        val downloader = Downloader(httpClient, strict) { request.log(it) }
        request = BridgeRequest(client, address, offset, callback, downloader, ::remember)
        request.log("${client.label} wants ${DisplayText.fileName(address)} from ${address.host} at $offset")
        if (!Requests.add(request))
        {
            request.refuse(IDownloadBridge.STATUS_BUSY)
            return request.handle
        }
        request.watch()
        val reasons = policy.question(client, address, offset)
        if (reasons == null)
        {
            request.log("allowed without a question")
            request.allow()
        }
        else
        {
            request.log("question, always allowed: ${settings.isAllowed(client)}, reasons: $reasons")
            request.reasons = reasons
            ask(request, callback)
        }
        return request.handle
    }
    
    private fun remember(request: BridgeRequest, status: Int)
    {
        // The client only came too often; the user has seen nothing of it.
        if (status != IDownloadBridge.STATUS_BUSY)
        {
            val file = DisplayText.fileName(request.url)
            val host = DisplayText.host(request.url)
            // Not every server names the size, but a complete file has the size that was received.
            val size = if (status == IDownloadBridge.STATUS_OK) request.received else request.totalSize
            history.add(History.Entry(System.currentTimeMillis(), request.client.label, file, host, status, size, request.client.packages))
        }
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
        DiagnosticLog.record("service created")
        Requests.addListener(onChange)
    }
    
    override fun onBind(intent: Intent?): IBinder = bridge
    
    override fun onUnbind(intent: Intent?): Boolean
    {
        DiagnosticLog.record("last client unbound")
        Requests.cancelAll()
        return false
    }
    
    override fun onDestroy()
    {
        DiagnosticLog.record("service destroyed")
        Requests.removeListener(onChange)
        main.removeCallbacks(onChange)
        Requests.cancelAll()
        hideProgress()
        super.onDestroy()
    }
    
    /** Android ends the foreground time after some hours. The download goes on without it as long as the client is bound. */
    override fun onTimeout(startId: Int, fgsType: Int)
    {
        DiagnosticLog.record("foreground timeout")
        hideProgress()
    }
    
    private fun showProgress()
    {
        main.removeCallbacks(onChange)
        val running = Requests.running()
        if (running.isEmpty())
        {
            hideProgress()
            return
        }
        Heartbeat.start()
        stayAwake(running)
        val notification = notifications.build(running)
        if (!inForeground)
        {
            inForeground = enterForeground(notification)
        }
        // Without the foreground, the notification still shows the progress and offers cancelling.
        notifications.show(notification)
        main.postDelayed(onChange, PROGRESS_MILLIS)
        if (ticks++ % LOG_TICKS == 0)
        {
            val process = ActivityManager.RunningAppProcessInfo().also { ActivityManager.getMyMemoryState(it) }
            running.forEach { it.log("${it.received} of ${it.totalSize}, foreground: $inForeground, importance: ${process.importance}") }
        }
    }
    
    /** Holds the lock only as long as there is progress, so that a client that does not read cannot drain the battery. */
    private fun stayAwake(running: List<BridgeRequest>)
    {
        val received = running.sumOf { it.received }
        if (received != lastReceived)
        {
            lastReceived = received
            wakeLock.acquire(WAKE_MILLIS)
        }
    }
    
    /** @return false if Android refuses it, which is possible while no window of this app is visible */
    private fun enterForeground(notification: Notification): Boolean = try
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
    catch (e: IllegalStateException)
    {
        logRefusal(e)
    }
    catch (e: SecurityException)
    {
        logRefusal(e)
    }
    
    /** Tried again every second, but logged only with the other regular lines. */
    private fun logRefusal(e: RuntimeException): Boolean
    {
        if (ticks % LOG_TICKS == 0)
        {
            DiagnosticLog.record("foreground refused", e)
        }
        return false
    }
    
    private fun hideProgress()
    {
        Heartbeat.stop()
        lastReceived = -1
        if (wakeLock.isHeld)
        {
            wakeLock.release()
        }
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
        
        /** Longer than the network may be silent before a download fails. */
        private const val WAKE_MILLIS = 90_000L
        
        /** Every how many updates of the progress a line goes to the diagnostic log. */
        private const val LOG_TICKS = 10
        
        private val NO_DOWNLOAD = object : IDownload.Stub()
        {
            override fun cancel() = Unit
        }
        
        /** Replaced in tests. */
        internal var httpClient: OkHttpClient = Downloader.createClient()
    }
}
