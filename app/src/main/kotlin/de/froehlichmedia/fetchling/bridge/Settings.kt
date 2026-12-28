// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.content.Context

/**
 * What the user has decided for good: the permanently allowed apps and the strict mode.
 */
class Settings(context: Context)
{
    private val permissions = context.getSharedPreferences("permissions", Context.MODE_PRIVATE)
    private val options = context.getSharedPreferences("options", Context.MODE_PRIVATE)
    
    /** Whether addresses with a query string are refused. */
    var strict: Boolean
        get() = options.getBoolean(KEY_STRICT, false)
        set(value) = options.edit().putBoolean(KEY_STRICT, value).apply()
    
    /**
     * @param client the calling client
     *
     * @return whether every package of the client has a permanent permission with its present certificate
     */
    fun isAllowed(client: Client): Boolean =
        client.apps.isNotEmpty() && client.apps.all { app -> read(app.packageName)?.certificate == app.certificate }
    
    /** Allows all future downloads of [client]. */
    fun allow(client: Client)
    {
        val editor = permissions.edit()
        client.apps.forEach { editor.putString(it.packageName, "${it.certificate}\n${it.label}") }
        editor.apply()
    }
    
    /**
     * Deletes permissions of apps that have been installed again with another certificate. They do not apply any more, but would still
     * be listed.
     *
     * @param client the calling client with its present certificates
     */
    fun forgetOutdated(client: Client)
    {
        client.apps.filter { app -> read(app.packageName)?.let { it.certificate != app.certificate } == true }
            .forEach { revoke(it.packageName) }
    }
    
    fun revoke(packageName: String) = permissions.edit().remove(packageName).apply()
    
    /** @return the permanently allowed apps by name, also those that are no longer installed */
    fun allowed(): List<ClientApp> = permissions.all.keys.mapNotNull { read(it) }.sortedBy { it.label.lowercase() }
    
    private fun read(packageName: String): ClientApp?
    {
        val value = permissions.getString(packageName, null) ?: return null
        return ClientApp(packageName, value.substringAfter('\n'), value.substringBefore('\n'))
    }
    
    private companion object
    {
        const val KEY_STRICT = "strict"
    }
}
