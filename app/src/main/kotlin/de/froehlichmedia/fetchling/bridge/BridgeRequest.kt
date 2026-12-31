// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import de.froehlichmedia.downloadbridge.IDownload
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.downloadbridge.IDownloadCallback
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog
import de.froehlichmedia.fetchling.net.Downloader
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import okhttp3.HttpUrl

/**
 * One request of a client, from the call to the final status.
 *
 * @property client who asks
 * @property url the checked address
 * @param offset the number of bytes the client already has
 * @param callback receives the result
 * @param downloader does the work once the user has agreed
 * @param onEnd is told the final status
 */
class BridgeRequest(
    val client: Client,
    val url: HttpUrl,
    private val offset: Long,
    private val callback: IDownloadCallback,
    private val downloader: Downloader,
    private val onEnd: (BridgeRequest, Int) -> Unit
) : IBinder.DeathRecipient
{
    enum class State
    {
        /** The user has not answered yet. */
        WAITING,
        RUNNING,
        ENDED
    }
    
    /** Identifies the request inside this process. */
    val id: Int = NEXT_ID.incrementAndGet()
    
    /** What the client gets for cancelling. */
    val handle: IDownload = object : IDownload.Stub()
    {
        override fun cancel() = this@BridgeRequest.cancel()
    }
    
    /** What the question points out. Set before the user is asked. */
    @Volatile
    var reasons: Set<Policy.Reason> = emptySet()
    
    @Volatile
    var state = State.WAITING
        private set
    
    /** The bytes of the file the client has by now, including those from an earlier attempt. */
    @Volatile
    var received = 0L
        private set
    
    /** The size of the whole file, or -1 if unknown. */
    @Volatile
    var totalSize = -1L
        private set
    
    @Volatile
    private var cancelled = false
    
    /** Begins to watch the client. If it is gone already, the request ends at once. */
    fun watch()
    {
        try
        {
            callback.asBinder().linkToDeath(this, 0)
        }
        catch (_: RemoteException)
        {
            cancel()
        }
    }
    
    override fun binderDied()
    {
        log("client died")
        cancel()
    }
    
    fun log(message: String) = DiagnosticLog.record("#$id $message")
    
    /** The user agreed: starts the download. Has no effect unless the request is waiting. */
    fun allow()
    {
        if (!enter(State.RUNNING))
        {
            return
        }
        Requests.changed()
        thread(name = "download-$id") {
            val outcome = try
            {
                downloader.run(url, offset) { start, size -> openPipe(start, size) }
            }
            catch (e: RuntimeException)
            {
                DiagnosticLog.record("#$id crashed", e)
                Downloader.Outcome(IDownloadBridge.STATUS_INTERNAL_ERROR, received)
            }
            finish(outcome.status, outcome.bytesSent)
        }
    }
    
    /** The user declined or left without an answer. Has no effect unless the request is waiting. */
    fun decline()
    {
        if (state == State.WAITING)
        {
            finish(IDownloadBridge.STATUS_DECLINED, 0)
        }
    }
    
    /** The client or the user cancels, or the client is gone. */
    fun cancel()
    {
        log("cancel in state $state")
        cancelled = true
        // A running download reports its own end, with the number of bytes sent.
        if (state == State.WAITING)
        {
            finish(IDownloadBridge.STATUS_CANCELLED, 0)
        }
        downloader.cancel()
    }
    
    /** Ends the request before it was shown to the user. */
    fun refuse(status: Int) = finish(status, 0)
    
    private fun openPipe(start: Long, size: Long): OutputStream
    {
        log("started at $start of $size")
        received = start
        totalSize = size
        val (read, write) = ParcelFileDescriptor.createPipe()
        try
        {
            read.use { callback.onStarted(it, start, size) }
        }
        catch (e: RemoteException)
        {
            write.close()
            throw IOException(e)
        }
        return object : OutputStream()
        {
            private val pipe = pipeOutput(write) { cancelled }
            
            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
            
            override fun write(b: ByteArray, off: Int, len: Int)
            {
                pipe.write(b, off, len)
                received += len
            }
            
            override fun close() = pipe.close()
        }
    }
    
    @Synchronized
    private fun enter(next: State): Boolean
    {
        if (state >= next)
        {
            return false
        }
        state = next
        return true
    }
    
    private fun finish(status: Int, bytesSent: Long)
    {
        if (!enter(State.ENDED))
        {
            return
        }
        log("finished with status $status after $bytesSent bytes")
        onEnd(this, status)
        Requests.remove(this)
        try
        {
            callback.asBinder().unlinkToDeath(this, 0)
        }
        catch (_: NoSuchElementException)
        {
            // The client was gone before watch() could register.
        }
        try
        {
            callback.onFinished(status, bytesSent)
        }
        catch (_: RemoteException)
        {
            // Nobody is left to tell.
        }
    }
    
    companion object
    {
        private val NEXT_ID = AtomicInteger()
        
        /** Replaced in tests, as the JVM has no pipe that can be polled. */
        internal var pipeOutput: (ParcelFileDescriptor, () -> Boolean) -> OutputStream = ::PipeOutput
    }
}
