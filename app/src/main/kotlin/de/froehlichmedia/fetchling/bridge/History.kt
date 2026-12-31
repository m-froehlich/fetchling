// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.content.Context
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * What went through the bridge, so that the user can check it. Stays on this device and never contains the contents of files or
 * whole addresses, which may hold more than the name of a file.
 */
class History(context: Context)
{
    /**
     * One finished request.
     *
     * @property time when it ended, in milliseconds since 1970
     * @property app the name of the client
     * @property file the name of the file, may be empty
     * @property host where it came from
     * @property status one of the STATUS constants of the contract
     * @property size the size of the whole file, or -1 if it never became known
     * @property packages the package names of the client, empty in entries from before version 1.0.3
     */
    data class Entry(
        val time: Long, val app: String, val file: String, val host: String, val status: Int, val size: Long, val packages: String = ""
    )
    {
        /** @return whether [other] is from the same client; without package names, only its name can tell */
        fun isSameApp(other: Entry): Boolean =
            if (packages.isEmpty() || other.packages.isEmpty()) app == other.app else packages == other.packages
    }
    
    private val preferences = context.getSharedPreferences("history", Context.MODE_PRIVATE)
    
    /** Whether new entries are added. Switching it off deletes the old ones. */
    var enabled: Boolean
        get() = preferences.getBoolean(KEY_ENABLED, true)
        set(value)
        {
            preferences.edit().putBoolean(KEY_ENABLED, value).apply()
            if (!value)
            {
                clear()
            }
        }
    
    /** Adds [entry] and drops the oldest one of the same app if it has too many. No app can push out the entries of another one. */
    fun add(entry: Entry) = synchronized(LOCK) {
        if (enabled)
        {
            var same = 0
            save((listOf(entry) + entries()).filter { !it.isSameApp(entry) || ++same <= MAX_ENTRIES })
        }
    }
    
    /** @return the entries, newest first */
    fun entries(): List<Entry> = try
    {
        val all = JSONArray(preferences.getString(KEY_ENTRIES, "[]"))
        List(all.length()) { read(all.getJSONObject(it)) }
    }
    catch (_: JSONException)
    {
        emptyList()
    }
    
    fun clear() = synchronized(LOCK) { preferences.edit().remove(KEY_ENTRIES).apply() }
    
    private fun save(entries: List<Entry>)
    {
        val all = JSONArray()
        entries.forEach {
            all.put(
                JSONObject().put("time", it.time).put("app", it.app).put("file", it.file).put("host", it.host)
                    .put("status", it.status).put("size", it.size).put("packages", it.packages)
            )
        }
        preferences.edit().putString(KEY_ENTRIES, all.toString()).apply()
    }
    
    private fun read(entry: JSONObject) = Entry(
        entry.getLong("time"), entry.getString("app"), entry.getString("file"), entry.getString("host"), entry.getInt("status"),
        entry.getLong("size"), entry.optString("packages")
    )
    
    companion object
    {
        /** For each app. */
        const val MAX_ENTRIES = 50
        
        private const val KEY_ENABLED = "enabled"
        private const val KEY_ENTRIES = "entries"
        
        /** Downloads may end at the same time on different threads. */
        private val LOCK = Any()
    }
}
