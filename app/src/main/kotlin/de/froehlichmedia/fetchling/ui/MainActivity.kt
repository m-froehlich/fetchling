// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import de.froehlichmedia.fetchling.BuildConfig
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.bridge.DisplayText
import de.froehlichmedia.fetchling.bridge.DownloadNotification
import de.froehlichmedia.fetchling.bridge.Requests
import de.froehlichmedia.fetchling.bridge.Settings
import de.froehlichmedia.fetchling.diagnostics.DiagnosticActivity
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog

/**
 * Explains the app, shows the running downloads and lets the user take back permissions.
 */
class MainActivity : Activity()
{
    private val main = Handler(Looper.getMainLooper())
    private val settings by lazy { Settings(this) }
    private val refresh = Runnable { showDownloads() }
    private val onChange = Runnable {
        showDownloads()
        showPermissions()
    }
    
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<TextView>(R.id.main_version).text = getString(R.string.main_version, BuildConfig.VERSION_NAME)
        findViewById<Switch>(R.id.main_strict).apply {
            isChecked = settings.strict
            setOnCheckedChangeListener { _, checked -> settings.strict = checked }
        }
        val log = findViewById<Button>(R.id.main_log)
        log.isEnabled = DiagnosticLog.enabled
        log.setOnClickListener { startActivity(Intent(this, DiagnosticActivity::class.java)) }
        findViewById<Switch>(R.id.main_diagnostics).apply {
            isChecked = DiagnosticLog.enabled
            setOnCheckedChangeListener { _, checked ->
                DiagnosticLog.enabled = checked
                log.isEnabled = checked
            }
        }
        findViewById<Button>(R.id.main_notifications).setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            }
        }
    }
    
    override fun onStart()
    {
        super.onStart()
        Requests.addListener(onChange)
        onChange.run()
    }
    
    override fun onResume()
    {
        super.onResume()
        val missing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        findViewById<View>(R.id.main_notifications).visibility = if (missing) View.VISIBLE else View.GONE
    }
    
    override fun onStop()
    {
        Requests.removeListener(onChange)
        main.removeCallbacks(refresh)
        super.onStop()
    }
    
    private fun showDownloads()
    {
        main.removeCallbacks(refresh)
        val running = Requests.running()
        val list = findViewById<LinearLayout>(R.id.main_downloads)
        list.removeAllViews()
        running.forEach { request ->
            val name = DisplayText.fileName(request.url).ifEmpty { DisplayText.host(request.url) }
            val percent = DownloadNotification.percent(request)
            val title = if (percent == null) name else getString(R.string.download_percent, name, percent)
            addRow(list, title, getString(R.string.download_for, request.client.label), R.string.cancel) { request.cancel() }
        }
        findViewById<View>(R.id.main_downloads_empty).visibility = if (running.isEmpty()) View.VISIBLE else View.GONE
        if (running.isNotEmpty())
        {
            main.postDelayed(refresh, REFRESH_MILLIS)
        }
    }
    
    private fun showPermissions()
    {
        val allowed = settings.allowed()
        val list = findViewById<LinearLayout>(R.id.main_permissions)
        list.removeAllViews()
        allowed.forEach { app ->
            addRow(list, app.label, app.packageName, R.string.revoke) {
                settings.revoke(app.packageName)
                showPermissions()
            }
        }
        findViewById<View>(R.id.main_permissions_empty).visibility = if (allowed.isEmpty()) View.VISIBLE else View.GONE
    }
    
    private fun addRow(list: ViewGroup, title: String, subtitle: String, action: Int, onAction: () -> Unit)
    {
        val row = layoutInflater.inflate(R.layout.row, list, false)
        row.findViewById<TextView>(R.id.row_title).text = title
        row.findViewById<TextView>(R.id.row_subtitle).text = subtitle
        row.findViewById<Button>(R.id.row_action).apply {
            setText(action)
            contentDescription = "${getString(action)}: $title"
            setOnClickListener { onAction() }
        }
        list.addView(row)
    }
    
    private companion object
    {
        const val REFRESH_MILLIS = 1000L
    }
}
