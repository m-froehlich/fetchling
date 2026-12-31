// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import de.froehlichmedia.fetchling.BuildConfig
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.bridge.History
import de.froehlichmedia.fetchling.bridge.Settings
import de.froehlichmedia.fetchling.diagnostics.DiagnosticActivity
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog
import java.text.NumberFormat

/**
 * What the user can set, and which version this is.
 */
class OptionsActivity : Activity()
{
    private val settings by lazy { Settings(this) }
    private val history by lazy { History(this) }
    
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_options)
        findViewById<TextView>(R.id.options_version).text = getString(R.string.options_version, BuildConfig.VERSION_NAME)
        option(R.id.options_strict, settings.strict) { settings.strict = it }
        prepareLimit()
        option(R.id.options_unusual, settings.askUnusual) { settings.askUnusual = it }
        val clear = findViewById<Button>(R.id.options_clear)
        clear.isEnabled = history.entries().isNotEmpty()
        clear.setOnClickListener {
            history.clear()
            clear.isEnabled = false
        }
        option(R.id.options_history, history.enabled) {
            history.enabled = it
            clear.isEnabled = false
        }
        val log = findViewById<Button>(R.id.options_log)
        log.isEnabled = DiagnosticLog.enabled
        log.setOnClickListener { startActivity(Intent(this, DiagnosticActivity::class.java)) }
        option(R.id.options_diagnostics, DiagnosticLog.enabled) {
            DiagnosticLog.enabled = it
            log.isEnabled = it
        }
        findViewById<Button>(R.id.options_notifications).setOnClickListener { askForNotifications() }
    }
    
    private fun prepareLimit()
    {
        val names = Settings.LIMITS.map { if (it == 0) getString(R.string.options_limit_never) else NumberFormat.getInstance().format(it) }
        findViewById<Spinner>(R.id.options_limit).apply {
            adapter = ArrayAdapter(context, android.R.layout.simple_spinner_item, names).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(Settings.LIMITS.indexOf(settings.dailyLimit))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener
            {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long)
                {
                    settings.dailyLimit = Settings.LIMITS[position]
                }
                
                override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            }
        }
    }
    
    private fun option(id: Int, value: Boolean, onChange: (Boolean) -> Unit)
    {
        findViewById<Switch>(id).apply {
            isChecked = value
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
    }
    
    override fun onResume()
    {
        super.onResume()
        val allowed = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        findViewById<View>(R.id.options_notifications_card).visibility = if (allowed) View.GONE else View.VISIBLE
    }
    
    /** Android shows its question only until it has been declined twice; after that, only its settings help. */
    private fun askForNotifications()
    {
        val preferences = getSharedPreferences("options", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !preferences.getBoolean(KEY_ASKED, false))
        {
            preferences.edit().putBoolean(KEY_ASKED, true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        else
        {
            val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            startActivity(intent.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }
    
    private companion object
    {
        const val KEY_ASKED = "notifications_asked"
    }
}
