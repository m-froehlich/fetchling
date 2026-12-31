// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import de.froehlichmedia.fetchling.R
import de.froehlichmedia.fetchling.bridge.BridgeRequest
import de.froehlichmedia.fetchling.bridge.DisplayText
import de.froehlichmedia.fetchling.bridge.Policy
import de.froehlichmedia.fetchling.bridge.Requests
import de.froehlichmedia.fetchling.bridge.Settings
import okhttp3.HttpUrl

/**
 * Asks the user whether a client may download a file. Leaving the window without an answer means no.
 */
class ConfirmActivity : Activity()
{
    private var request: BridgeRequest? = null
    private val onChange = Runnable { closeIfAnswered() }
    
    override fun onCreate(savedInstanceState: Bundle?)
    {
        super.onCreate(savedInstanceState)
        val request = Requests.find(intent.getIntExtra(EXTRA_ID, 0))
        if (request == null || request.state != BridgeRequest.State.WAITING)
        {
            finish()
            return
        }
        this.request = request
        request.log("question shown")
        setContentView(R.layout.activity_confirm)
        window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT)
        setFinishOnTouchOutside(false)
        
        val client = request.client
        findViewById<ImageView>(R.id.confirm_icon).setImageDrawable(Rows.icon(this, client.apps.first().packageName))
        text(R.id.confirm_app, client.label)
        text(R.id.confirm_package, client.apps.joinToString("\n") { it.packageName })
        text(R.id.confirm_file, DisplayText.fileName(request.url).ifEmpty { getString(R.string.confirm_no_name) })
        text(R.id.confirm_host, DisplayText.host(request.url))
        showReasons(request.reasons)
        prepareAddress(request.url, Policy.Reason.UNUSUAL in request.reasons)
        
        findViewById<Button>(R.id.confirm_once).setOnClickListener { answer { request.allow() } }
        findViewById<Button>(R.id.confirm_always).setOnClickListener {
            answer {
                Policy(Settings(this)).allow(client, request.url)
                request.allow()
            }
        }
        findViewById<Button>(R.id.confirm_decline).setOnClickListener { answer { request.decline() } }
        Requests.addListener(onChange)
    }
    
    /** Without a reason to point out, nothing is shown. */
    private fun showReasons(reasons: Set<Policy.Reason>)
    {
        findViewById<View>(R.id.confirm_reasons).visibility = if (reasons.isEmpty()) View.GONE else View.VISIBLE
        text(R.id.confirm_reasons, reasons.sorted().joinToString("\n") {
            getString(
                when (it)
                {
                    Policy.Reason.NEW_HOST -> R.string.confirm_reason_host
                    Policy.Reason.DAILY_LIMIT -> R.string.confirm_reason_limit
                    Policy.Reason.UNUSUAL -> R.string.confirm_reason_unusual
                }
            )
        })
    }
    
    /**
     * An app can hide data in an address, not only behind a "?" but in any part of it. So the parameters are shown, and the whole address
     * can be unfolded, exactly as it will be sent. If the request is unusual, it is [unfolded] from the start.
     */
    private fun prepareAddress(url: HttpUrl, unfolded: Boolean)
    {
        findViewById<View>(R.id.confirm_extra).visibility = if (url.query == null) View.GONE else View.VISIBLE
        val parameters = DisplayText.parameters(url)
        findViewById<View>(R.id.confirm_parameters).visibility = if (parameters.isEmpty()) View.GONE else View.VISIBLE
        text(R.id.confirm_parameters, parameters)
        text(R.id.confirm_address, url.toString())
        val address = findViewById<View>(R.id.confirm_address)
        val toggle = findViewById<Button>(R.id.confirm_address_toggle)
        fun unfold(show: Boolean)
        {
            address.visibility = if (show) View.VISIBLE else View.GONE
            toggle.setText(if (show) R.string.confirm_address_hide else R.string.confirm_address_show)
        }
        unfold(unfolded)
        toggle.setOnClickListener { unfold(address.visibility != View.VISIBLE) }
    }
    
    private fun text(id: Int, value: String)
    {
        findViewById<TextView>(id).text = value
    }
    
    private fun answer(action: () -> Unit)
    {
        action()
        finish()
    }
    
    /** The client may cancel while the window is open. */
    private fun closeIfAnswered()
    {
        if (request?.state != BridgeRequest.State.WAITING)
        {
            finish()
        }
    }
    
    override fun onStop()
    {
        super.onStop()
        if (!isChangingConfigurations)
        {
            request?.takeIf { it.state == BridgeRequest.State.WAITING }?.log("question left without an answer")
            request?.decline()
            finish()
        }
    }
    
    override fun onDestroy()
    {
        Requests.removeListener(onChange)
        super.onDestroy()
    }
    
    companion object
    {
        private const val EXTRA_ID = "id"
        
        /** @return the intent that opens the question for the request with [id] */
        fun intent(context: Context, id: Int): Intent = Intent(context, ConfirmActivity::class.java)
            // Makes the PendingIntents of different requests different.
            .setData(Uri.fromParts("request", id.toString(), null))
            .putExtra(EXTRA_ID, id)
    }
}
