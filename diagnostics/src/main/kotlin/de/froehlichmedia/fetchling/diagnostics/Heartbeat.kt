// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.diagnostics

import android.os.SystemClock

/**
 * Notices when this process did not run for a while and tells why: Android froze it, or the whole device slept.
 */
object Heartbeat
{
    private const val INTERVAL_MILLIS = 2000L
    private const val TOLERANCE_MILLIS = 3000L
    private var thread: Thread? = null
    
    /** Begins to watch if the diagnostic log is on. Has no effect if it is watching already. */
    @Synchronized
    fun start()
    {
        if (thread != null || !DiagnosticLog.enabled)
        {
            return
        }
        thread = Thread { watch() }.apply {
            isDaemon = true
            start()
        }
    }
    
    @Synchronized
    fun stop()
    {
        thread?.interrupt()
        thread = null
    }
    
    private fun watch()
    {
        try
        {
            while (true)
            {
                val elapsed = SystemClock.elapsedRealtime()
                val awake = SystemClock.uptimeMillis()
                Thread.sleep(INTERVAL_MILLIS)
                describe(SystemClock.elapsedRealtime() - elapsed, SystemClock.uptimeMillis() - awake)?.let { DiagnosticLog.record(it) }
            }
        }
        catch (_: InterruptedException)
        {
            // stop() was called.
        }
    }
    
    /**
     * @param elapsed the time that really passed during one interval
     * @param awake the part of it in which the device did not sleep
     *
     * @return what happened, or null if nothing did
     */
    internal fun describe(elapsed: Long, awake: Long): String?
    {
        val slept = elapsed - awake
        val frozen = awake - INTERVAL_MILLIS
        val parts = listOfNotNull(
            if (slept > TOLERANCE_MILLIS) "device slept ${slept / 1000} s" else null,
            if (frozen > TOLERANCE_MILLIS) "process frozen for ${frozen / 1000} s" else null
        )
        return if (parts.isEmpty()) null else parts.joinToString(", ")
    }
}
