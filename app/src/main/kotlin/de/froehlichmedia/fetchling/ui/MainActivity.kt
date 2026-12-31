// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.bridge.BridgeRequest
import de.froehlichmedia.fetchling.bridge.DisplayText
import de.froehlichmedia.fetchling.bridge.DownloadNotification
import de.froehlichmedia.fetchling.bridge.History
import de.froehlichmedia.fetchling.bridge.Requests
import de.froehlichmedia.fetchling.bridge.Settings
import de.froehlichmedia.fetchling.design.R as Design

/**
 * Shows what goes through the bridge: running downloads, permanent permissions and the history.
 */
class MainActivity : Activity()
{
    private val main = Handler(Looper.getMainLooper())
    private val settings by lazy { Settings(this) }
    private val history by lazy { History(this) }
    private val refresh = Runnable { showDownloads() }
    private val onChange = Runnable { showAll() }
    
    /** The rows of the running downloads. They stay while the progress changes, so that a tap on a button is never lost. */
    private var downloads = emptyMap<Int, View>()
    private var wholeHistory = false
    
    /** An entry of the only app whose history is shown, or null for all apps. */
    private var filter: History.Entry? = null
    
    /** One entry of each app in the history, in the order of the choice above it. */
    private var historyApps = emptyList<History.Entry>()
    private var historyNames = emptyList<String>()
    
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<View>(R.id.main_options).setOnClickListener { startActivity(Intent(this, OptionsActivity::class.java)) }
        findViewById<View>(R.id.main_source).setOnClickListener { openSource() }
        findViewById<View>(R.id.main_history_all).setOnClickListener {
            wholeHistory = !wholeHistory
            showHistory()
        }
        findViewById<Spinner>(R.id.main_history_apps).onItemSelectedListener = object : AdapterView.OnItemSelectedListener
        {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) =
                filterHistory(historyApps.getOrNull(position - 1))
            
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }
    
    override fun onStart()
    {
        super.onStart()
        Requests.addListener(onChange)
        showAll()
    }
    
    override fun onStop()
    {
        Requests.removeListener(onChange)
        main.removeCallbacks(refresh)
        super.onStop()
    }
    
    private fun openSource()
    {
        try
        {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE)))
        }
        catch (_: ActivityNotFoundException)
        {
            // Without a browser there is nothing to open; the address is in the store entry as well.
        }
    }
    
    private fun showAll()
    {
        showDownloads()
        showPermissions()
        showHistory()
        val used = settings.allowed().isNotEmpty() || history.entries().isNotEmpty() || downloads.isNotEmpty()
        show(R.id.main_intro, !used)
    }
    
    private fun show(id: Int, visible: Boolean)
    {
        findViewById<View>(id).visibility = if (visible) View.VISIBLE else View.GONE
    }
    
    private fun showDownloads()
    {
        main.removeCallbacks(refresh)
        val running = Requests.running()
        if (running.map { it.id } != downloads.keys.toList())
        {
            val list = findViewById<LinearLayout>(R.id.main_downloads)
            list.removeAllViews()
            downloads = running.associate { it.id to addDownload(list, it) }
        }
        running.forEach { showProgress(downloads.getValue(it.id), it) }
        show(R.id.main_downloads_card, running.isNotEmpty())
        if (running.isNotEmpty())
        {
            main.postDelayed(refresh, REFRESH_MILLIS)
        }
    }
    
    private fun addDownload(list: LinearLayout, request: BridgeRequest): View
    {
        val row = Rows.add(list, Rows.icon(this, request.client.apps.first().packageName), name(request), "")
        Rows.action(row, R.string.cancel) { request.cancel() }
        return row
    }
    
    private fun name(request: BridgeRequest) = DisplayText.fileName(request.url).ifEmpty { DisplayText.host(request.url) }
    
    private fun showProgress(row: View, request: BridgeRequest)
    {
        val app = getString(R.string.download_for, request.client.label)
        val received = Formatter.formatShortFileSize(this, request.received)
        row.findViewById<TextView>(R.id.row_subtitle).text =
            if (request.totalSize > 0) getString(R.string.download_progress, app, received, Formatter.formatShortFileSize(this, request.totalSize)) else app
        row.findViewById<ProgressBar>(R.id.row_progress).apply {
            val percent = DownloadNotification.percent(request)
            visibility = View.VISIBLE
            isIndeterminate = percent == null
            progress = percent ?: 0
        }
    }
    
    private fun showPermissions()
    {
        val allowed = settings.allowed()
        val list = findViewById<LinearLayout>(R.id.main_permissions)
        list.removeAllViews()
        allowed.forEach { app ->
            val row = Rows.add(list, Rows.icon(this, app.packageName), app.label, (listOf(app.packageName) + settings.hosts(app.packageName)).joinToString("\n"))
            Rows.action(row, R.string.revoke) {
                settings.revoke(app.packageName)
                showPermissions()
            }
        }
        show(R.id.main_permissions_empty, allowed.isEmpty())
    }
    
    private fun filterHistory(entry: History.Entry?)
    {
        // Android also reports a selection that this window has made itself.
        if (entry === filter || (entry != null && filter?.isSameApp(entry) == true))
        {
            return
        }
        filter = entry
        wholeHistory = false
        showHistory()
    }
    
    /** Offers the apps in the history for choosing one. Also shown for a single app, so that the choice is known before it is needed. */
    private fun showHistoryApps(all: List<History.Entry>)
    {
        val apps = mutableListOf<History.Entry>()
        all.forEach { entry ->
            if (apps.none { it.isSameApp(entry) })
            {
                apps += entry
            }
        }
        apps.sortBy { it.app.lowercase() }
        // The history may have been cleared in the meantime.
        filter = filter?.takeIf { shown -> apps.any { it.isSameApp(shown) } }
        historyApps = apps
        val names = listOf(getString(R.string.main_history_apps)) +
            apps.map { entry -> if (apps.count { it.app == entry.app } > 1) "${entry.app} (${entry.packages})" else entry.app }
        val choice = findViewById<Spinner>(R.id.main_history_apps)
        if (names != historyNames)
        {
            historyNames = names
            choice.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, names).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            choice.setSelection(filter?.let { shown -> apps.indexOfFirst { it.isSameApp(shown) } + 1 } ?: 0)
        }
        show(R.id.main_history_apps, apps.isNotEmpty())
    }
    
    private fun showHistory()
    {
        val all = history.entries()
        showHistoryApps(all)
        val shown = filter
        val entries = if (shown == null) all else all.filter { it.isSameApp(shown) }
        val list = findViewById<LinearLayout>(R.id.main_history)
        list.removeAllViews()
        entries.take(if (wholeHistory) entries.size else SHORT_HISTORY).forEach { entry ->
            val done = entry.status == IDownloadBridge.STATUS_OK
            val icon = getDrawable(if (done) Design.drawable.ic_check else Design.drawable.ic_cross)
            Rows.add(list, icon, entry.file.ifEmpty { entry.host }, describe(entry))
        }
        show(R.id.main_history_card, history.enabled)
        show(R.id.main_history_empty, entries.isEmpty())
        show(R.id.main_history_all, entries.size > SHORT_HISTORY)
        findViewById<Button>(R.id.main_history_all).text =
            if (wholeHistory) getString(R.string.main_history_less) else getString(R.string.main_history_all, entries.size)
    }
    
    private fun describe(entry: History.Entry): String
    {
        val time = DateUtils.getRelativeDateTimeString(this, entry.time, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0)
        val result = when (entry.status)
        {
            // Version 1.0.0 stored -1 if the server had not named the size.
            IDownloadBridge.STATUS_OK -> if (entry.size < 0) "" else Formatter.formatShortFileSize(this, entry.size)
            IDownloadBridge.STATUS_DECLINED -> getString(R.string.result_declined)
            IDownloadBridge.STATUS_CANCELLED -> getString(R.string.result_cancelled)
            IDownloadBridge.STATUS_BLOCKED -> getString(R.string.result_blocked)
            IDownloadBridge.STATUS_NETWORK_ERROR -> getString(R.string.result_network)
            else -> getString(R.string.result_failed)
        }
        return getString(R.string.main_history_entry, entry.app, entry.host, time, result).removeSuffix(", ")
    }
    
    private companion object
    {
        const val REFRESH_MILLIS = 1000L
        const val SHORT_HISTORY = 5
        const val SOURCE = "https://github.com/m-froehlich/fetchling"
    }
}
