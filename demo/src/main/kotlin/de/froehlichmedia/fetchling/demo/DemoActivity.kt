// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.demo

import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.fetchling.diagnostics.DiagnosticActivity
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog
import de.froehlichmedia.fetchling.diagnostics.Heartbeat
import java.io.File

/**
 * Downloads a file through a bridge, resumes it after an interruption and checks the result.
 */
class DemoActivity : Activity(), BridgeClient.Listener
{
    private val file by lazy { File(filesDir, "partial") }
    private val preferences by lazy { getSharedPreferences("demo", MODE_PRIVATE) }
    private var client: BridgeClient? = null
    private var url = ""
    
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_demo)
        findViewById<EditText>(R.id.demo_url).setText(preferences.getString(KEY_URL, SAMPLE_URL))
        findViewById<Button>(R.id.demo_start).setOnClickListener { chooseBridge() }
        findViewById<Button>(R.id.demo_cancel).setOnClickListener { client?.cancel() }
        findViewById<Button>(R.id.demo_discard).setOnClickListener {
            PartialFile(file).delete()
            showIdle(getString(R.string.discarded))
        }
        findViewById<Button>(R.id.demo_log).setOnClickListener { startActivity(Intent(this, DiagnosticActivity::class.java)) }
        showIdle(getString(R.string.ready))
    }
    
    override fun onStart()
    {
        super.onStart()
        DiagnosticLog.record("window visible")
    }
    
    override fun onStop()
    {
        DiagnosticLog.record("window hidden")
        super.onStop()
    }
    
    override fun onDestroy()
    {
        client?.cancel()
        super.onDestroy()
    }
    
    private fun chooseBridge()
    {
        val bridges = BridgeClient.findBridges(this)
        DiagnosticLog.record("bridges: ${bridges.map { it.packageName }}")
        when (bridges.size)
        {
            0 -> showIdle(getString(R.string.no_bridge))
            1 -> start(bridges.single())
            else ->
            {
                val names = bridges.map { packageManager.getApplicationLabel(packageManager.getApplicationInfo(it.packageName, 0)) }
                AlertDialog.Builder(this)
                    .setTitle(R.string.choose_bridge)
                    .setItems(names.toTypedArray()) { _, index -> start(bridges[index]) }
                    .show()
            }
        }
    }
    
    private fun start(bridge: ComponentName)
    {
        url = findViewById<EditText>(R.id.demo_url).text.toString().trim()
        val target = PartialFile(file)
        if (url != preferences.getString(KEY_URL, null))
        {
            // The part belongs to another file.
            target.delete()
            preferences.edit().putString(KEY_URL, url).apply()
        }
        DiagnosticLog.record("request at ${target.size}: $url")
        showRunning(getString(R.string.waiting))
        KeepAliveService.start(this)
        Heartbeat.start()
        client = BridgeClient(this, target, this).also { it.start(bridge, url) }
    }
    
    override fun onConfirmation(confirmation: PendingIntent)
    {
        DiagnosticLog.record("the bridge wants to ask")
        if (!BridgeClient.open(this, confirmation))
        {
            DiagnosticLog.record("the question is outdated")
            client?.cancel()
        }
    }
    
    override fun onProgress(size: Long, totalSize: Long)
    {
        val known = totalSize > 0
        findViewById<ProgressBar>(R.id.demo_progress).apply {
            isIndeterminate = !known
            progress = if (known) (size * 100 / totalSize).toInt() else 0
        }
        val total = if (known) Formatter.formatFileSize(this, totalSize) else "?"
        findViewById<TextView>(R.id.demo_status).text = getString(R.string.progress, Formatter.formatFileSize(this, size), total)
    }
    
    override fun onFinished(status: Int)
    {
        client = null
        if (status != IDownloadBridge.STATUS_OK)
        {
            endWork()
        }
        DiagnosticLog.record("finished with status $status, ${PartialFile(file).size} bytes there")
        if (isDestroyed)
        {
            endWork()
            return
        }
        val partial = PartialFile(file)
        when (status)
        {
            IDownloadBridge.STATUS_OK -> check(partial)
            IDownloadBridge.STATUS_INVALID_OFFSET ->
            {
                partial.delete()
                showIdle(getString(R.string.invalid_offset))
            }
            else -> showIdle(getString(message(status)))
        }
    }
    
    /** Not before the checksum is known: otherwise Android freezes the app in the middle of checking. */
    private fun endWork()
    {
        KeepAliveService.stop(this)
        Heartbeat.stop()
    }
    
    /** The step no client may leave out: the bridge is not trusted, only the checksum built into the app is. */
    private fun check(partial: PartialFile)
    {
        showRunning(getString(R.string.checking))
        val wanted = url
        Thread {
            val size = Formatter.formatFileSize(this, partial.size)
            val checksum = partial.sha256()
            partial.delete()
            val verdict = when
            {
                wanted != SAMPLE_URL -> R.string.checksum_unknown
                checksum == SAMPLE_SHA256 -> R.string.checksum_right
                else -> R.string.checksum_wrong
            }
            DiagnosticLog.record("checksum $checksum: ${getString(verdict)}")
            endWork()
            runOnUiThread { showIdle(getString(R.string.complete, size, checksum, getString(verdict))) }
        }.start()
    }
    
    private fun message(status: Int): Int = when (status)
    {
        IDownloadBridge.STATUS_DECLINED -> R.string.declined
        IDownloadBridge.STATUS_CANCELLED -> R.string.cancelled
        IDownloadBridge.STATUS_INVALID_REQUEST -> R.string.invalid_request
        IDownloadBridge.STATUS_BLOCKED -> R.string.blocked
        IDownloadBridge.STATUS_NETWORK_ERROR -> R.string.network_error
        IDownloadBridge.STATUS_SERVER_ERROR -> R.string.server_error
        IDownloadBridge.STATUS_BUSY -> R.string.busy
        else -> R.string.failed
    }
    
    private fun showRunning(text: String)
    {
        show(text, true)
        findViewById<ProgressBar>(R.id.demo_progress).isIndeterminate = true
    }
    
    private fun showIdle(text: String)
    {
        val size = PartialFile(file).size
        val part = if (size > 0) "\n" + getString(R.string.partial, Formatter.formatFileSize(this, size)) else ""
        show(text + part, false)
        findViewById<Button>(R.id.demo_start).setText(if (size > 0) R.string.resume else R.string.start)
        findViewById<View>(R.id.demo_discard).isEnabled = size > 0
    }
    
    private fun show(text: String, running: Boolean)
    {
        findViewById<TextView>(R.id.demo_status).text = text
        findViewById<View>(R.id.demo_progress).visibility = if (running) View.VISIBLE else View.INVISIBLE
        findViewById<View>(R.id.demo_url).isEnabled = !running
        findViewById<View>(R.id.demo_start).isEnabled = !running
        findViewById<View>(R.id.demo_cancel).isEnabled = running
        findViewById<View>(R.id.demo_discard).isEnabled = !running
    }
    
    private companion object
    {
        const val KEY_URL = "url"
        
        /** A file that never changes, because the address names a commit. Hence the checksum can be built in. */
        const val SAMPLE_URL =
            "https://raw.githubusercontent.com/m-froehlich/fetchling/a3e7b92164f1d6889c277320e690987b2c441f76/LICENSE"
        const val SAMPLE_SHA256 = "fb981668c18a279e285fc4d83fba1e836cc84dd4daa73c9697d3cfd2d8aca6e0"
    }
}
