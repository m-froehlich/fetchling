// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.diagnostics

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.TextView

/**
 * Shows the diagnostic log and lets the user share, copy or clear it.
 */
class DiagnosticActivity : Activity()
{
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.diagnostics_activity)
        findViewById<Button>(R.id.diagnostics_share).setOnClickListener {
            val intent = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, DiagnosticLog.text())
            startActivity(Intent.createChooser(intent, getString(R.string.diagnostics_share)))
        }
        findViewById<Button>(R.id.diagnostics_copy).setOnClickListener {
            val clip = ClipData.newPlainText(getString(R.string.diagnostics_title), DiagnosticLog.text())
            getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        }
        findViewById<Button>(R.id.diagnostics_clear).setOnClickListener {
            DiagnosticLog.clear()
            show()
        }
    }
    
    override fun onResume()
    {
        super.onResume()
        show()
    }
    
    private fun show()
    {
        findViewById<TextView>(R.id.diagnostics_text).text = DiagnosticLog.text()
    }
}
