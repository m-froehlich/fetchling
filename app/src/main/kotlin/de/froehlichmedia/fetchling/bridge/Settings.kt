// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.content.Context

/**
 * What the user has decided for good: the permanently allowed apps with their hosts, the limits and the strict mode.
 */
class Settings(context: Context)
{
    private val permissions = context.getSharedPreferences("permissions", Context.MODE_PRIVATE)
    
    /** For each allowed app its hosts and the downloads of one day. Never contains addresses. */
    private val usage = context.getSharedPreferences("usage", Context.MODE_PRIVATE)
    private val options = context.getSharedPreferences("options", Context.MODE_PRIVATE)
    
    /** Whether addresses with a query string are refused. */
    var strict: Boolean
        get() = options.getBoolean(KEY_STRICT, false)
        set(value) = options.edit().putBoolean(KEY_STRICT, value).apply()
    
    /** After how many downloads a day an always allowed app is asked about again, or 0 for never. */
    var dailyLimit: Int
        get() = options.getInt(KEY_LIMIT, DEFAULT_LIMIT)
        set(value) = options.edit().putInt(KEY_LIMIT, value).apply()
    
    /** Whether an always allowed app is asked about again if its request is unusual. */
    var askUnusual: Boolean
        get() = options.getBoolean(KEY_UNUSUAL, true)
        set(value) = options.edit().putBoolean(KEY_UNUSUAL, value).apply()
    
    /**
     * @param client the calling client
     *
     * @return whether every package of the client has a permanent permission with its present certificate
     */
    fun isAllowed(client: Client): Boolean =
        client.apps.isNotEmpty() && client.apps.all { app -> read(app.packageName)?.certificate == app.certificate }
    
    /** Allows future downloads of [client] from [host], in addition to the hosts it already has. */
    fun allow(client: Client, host: String)
    {
        // Hosts left from a permission for another certificate must not come back to life.
        forgetOutdated(client)
        val editor = permissions.edit()
        val hosts = usage.edit()
        client.apps.forEach {
            editor.putString(it.packageName, "${it.certificate}\n${it.label}")
            hosts.putStringSet(it.packageName + HOSTS, hosts(it.packageName) + host)
        }
        editor.apply()
        hosts.apply()
    }
    
    /** @return the hosts from which the app may download without a question */
    fun hosts(packageName: String): Set<String> = usage.getStringSet(packageName + HOSTS, null).orEmpty().toSortedSet()
    
    /** @return whether every package of the client may download from [host] */
    fun isKnownHost(client: Client, host: String): Boolean = client.apps.all { host in hosts(it.packageName) }
    
    /** @return how many downloads the client has had on [day] without a question */
    fun used(client: Client, day: Long): Int = client.apps.maxOf {
        if (usage.getLong(it.packageName + DAY, -1) == day) usage.getInt(it.packageName + COUNT, 0) else 0
    }
    
    /** Stores that the client has had [count] downloads on [day]. */
    fun use(client: Client, day: Long, count: Int)
    {
        val editor = usage.edit()
        client.apps.forEach { editor.putLong(it.packageName + DAY, day).putInt(it.packageName + COUNT, count) }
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
    
    /** Deletes the permission with everything stored about it. */
    fun revoke(packageName: String)
    {
        permissions.edit().remove(packageName).apply()
        usage.edit().remove(packageName + HOSTS).remove(packageName + DAY).remove(packageName + COUNT).apply()
    }
    
    /** @return the permanently allowed apps by name, also those that are no longer installed */
    fun allowed(): List<ClientApp> = permissions.all.keys.mapNotNull { read(it) }.sortedBy { it.label.lowercase() }
    
    private fun read(packageName: String): ClientApp?
    {
        val value = permissions.getString(packageName, null) ?: return null
        return ClientApp(packageName, value.substringAfter('\n'), value.substringBefore('\n'))
    }
    
    companion object
    {
        /** The choices for [dailyLimit]. */
        val LIMITS = listOf(0, 5, 10, 20, 50)
        
        private const val DEFAULT_LIMIT = 5
        private const val KEY_STRICT = "strict"
        private const val KEY_LIMIT = "daily_limit"
        private const val KEY_UNUSUAL = "ask_unusual"
        
        // A package name contains no slash.
        private const val HOSTS = "/hosts"
        private const val DAY = "/day"
        private const val COUNT = "/count"
    }
}
