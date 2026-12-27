// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * All requests that have not ended yet, shared by the service and the windows.
 */
object Requests
{
    /** More than one download at a time is fine, but one client must not flood the user with questions. */
    const val MAX_PER_CLIENT = 3
    
    private val active = LinkedHashMap<Int, BridgeRequest>()
    private val listeners = CopyOnWriteArraySet<Runnable>()
    private val main = Handler(Looper.getMainLooper())
    
    /**
     * Takes a request in unless its client has too many already.
     *
     * @param request the new request
     *
     * @return whether it was accepted
     */
    fun add(request: BridgeRequest): Boolean
    {
        synchronized(active) {
            val others = active.values.filter { it.client.uid == request.client.uid }
            if (others.size >= MAX_PER_CLIENT || others.any { it.state == BridgeRequest.State.WAITING })
            {
                return false
            }
            active[request.id] = request
        }
        changed()
        return true
    }
    
    fun remove(request: BridgeRequest)
    {
        synchronized(active) { active.remove(request.id) }
        changed()
    }
    
    fun find(id: Int): BridgeRequest? = synchronized(active) { active[id] }
    
    /** @return the downloads that are running, oldest first */
    fun running(): List<BridgeRequest> = all().filter { it.state == BridgeRequest.State.RUNNING }
    
    fun cancelAll() = all().forEach { it.cancel() }
    
    private fun all(): List<BridgeRequest> = synchronized(active) { active.values.toList() }
    
    /** Tells the listeners on the main thread that a request came, went or changed its state. */
    fun changed()
    {
        main.post { listeners.forEach { it.run() } }
    }
    
    fun addListener(listener: Runnable)
    {
        listeners.add(listener)
    }
    
    fun removeListener(listener: Runnable)
    {
        listeners.remove(listener)
    }
}
