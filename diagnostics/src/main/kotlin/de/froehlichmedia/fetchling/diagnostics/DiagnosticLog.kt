// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.diagnostics

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A log for finding faults on devices without a cable. It never leaves the device by itself; the user shares or copies it.
 *
 * It is a file and not kept in memory, because the most interesting case is Android ending the process during a download.
 */
object DiagnosticLog
{
    /** Small enough for sharing the text, which has to pass through Binder. */
    internal const val MAX_BYTES = 128 * 1024L
    
    private const val KEY_ENABLED = "enabled"
    private const val MAX_EXITS = 5
    
    private lateinit var context: Context
    private var enabledByDefault = false
    private val file get() = File(context.filesDir, "diagnostics.log")
    private val preferences get() = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    
    /** Whether anything is recorded. Switching it off deletes the log. */
    var enabled: Boolean
        get() = this::context.isInitialized && preferences.getBoolean(KEY_ENABLED, enabledByDefault)
        set(value)
        {
            preferences.edit().putBoolean(KEY_ENABLED, value).apply()
            if (value) record("recording switched on") else clear()
        }
    
    /**
     * To be called when the process starts.
     *
     * @param context any context
     * @param enabledByDefault whether to record until the user decides otherwise
     */
    fun start(context: Context, enabledByDefault: Boolean)
    {
        this.context = context.applicationContext
        this.enabledByDefault = enabledByDefault
        record("--- process started")
    }
    
    /** Records one line if the log is on. May be called from any thread. */
    @Synchronized
    fun record(message: String)
    {
        if (!enabled)
        {
            return
        }
        try
        {
            if (file.length() > MAX_BYTES)
            {
                val text = file.readText()
                file.writeText(text.substring(text.indexOf('\n', text.length / 2) + 1))
            }
            file.appendText("${time("HH:mm:ss.SSS", System.currentTimeMillis())} $message\n")
        }
        catch (_: IOException)
        {
            // A full disk must not make a download fail.
        }
    }
    
    /** Records an exception with its causes, without the stack trace. */
    fun record(message: String, e: Throwable)
    {
        record(message + generateSequence(e) { it.cause }.take(4).joinToString("") { " <- $it" })
    }
    
    @Synchronized
    fun clear()
    {
        file.delete()
    }
    
    /** @return the facts about app and device, the last ends of the process and the recorded lines */
    @Synchronized
    fun text(): String
    {
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val device = "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        val lines = if (file.exists()) file.readText() else ""
        return "${context.packageName} $version\n$device\n${exits()}\n$lines"
    }
    
    /** Why Android ended the process the last times; known from Android 11 on. */
    private fun exits(): String
    {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
        {
            return ""
        }
        val manager = context.getSystemService(ActivityManager::class.java)
        return manager.getHistoricalProcessExitReasons(null, 0, MAX_EXITS).joinToString("") {
            "ended ${time("dd.MM. HH:mm:ss", it.timestamp)}: ${reason(it.reason)}, importance ${it.importance}, ${it.description}\n"
        }
    }
    
    private fun reason(reason: Int): String = when (reason)
    {
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource usage"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
        ApplicationExitInfo.REASON_SIGNALED -> "signal"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user request"
        ApplicationExitInfo.REASON_USER_STOPPED -> "user stopped"
        else -> "reason $reason"
    }
    
    private fun time(pattern: String, millis: Long): String = SimpleDateFormat(pattern, Locale.ROOT).format(Date(millis))
}
