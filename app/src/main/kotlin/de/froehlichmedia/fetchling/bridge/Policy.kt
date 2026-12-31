// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import de.froehlichmedia.fetchling.net.AddressShape
import java.time.LocalDate
import okhttp3.HttpUrl

/**
 * Decides whether the user is asked. A client can send data with every request, so a permanent permission has limits that hold even if
 * the client knows them.
 *
 * @param settings the permissions and limits
 * @param today the number of the present day
 */
class Policy(private val settings: Settings, private val today: () -> Long = { LocalDate.now().toEpochDay() })
{
    /** Why the user is asked although the client is always allowed, or what is remarkable about its first request. */
    enum class Reason
    {
        NEW_HOST,
        DAILY_LIMIT,
        UNUSUAL
    }
    
    /** The last address of a client that went through without counting anew, and how often it has been repeated since. */
    private class Last(val url: HttpUrl, var repetitions: Int)
    
    /**
     * Decides on a request. If it goes through without a question, it is counted.
     *
     * @param client who asks
     * @param url the checked address
     * @param offset the requested start offset
     *
     * @return null if the request goes through, otherwise the reasons to show with the question, which may be none
     */
    fun question(client: Client, url: HttpUrl, offset: Long): Set<Reason>? = synchronized(LOCK) {
        val unusual = AddressShape.isUnusual(url, offset)
        val shown = if (unusual) setOf(Reason.UNUSUAL) else emptySet()
        if (!settings.isAllowed(client))
        {
            return shown
        }
        val last = LAST[client.uid]?.takeIf { it.url == url && it.repetitions < MAX_REPETITIONS }
        val used = settings.used(client, today())
        val limit = settings.dailyLimit
        val newHost = !settings.isKnownHost(client, DisplayText.host(url))
        val tooMany = last == null && limit > 0 && used >= limit
        if (newHost || tooMany || (unusual && settings.askUnusual))
        {
            return shown + setOfNotNull(Reason.NEW_HOST.takeIf { newHost }, Reason.DAILY_LIMIT.takeIf { tooMany })
        }
        if (last != null)
        {
            last.repetitions++
        }
        else
        {
            settings.use(client, today(), used + 1)
            // An address whose free repetitions are used up does not get new ones.
            if (LAST[client.uid]?.url != url)
            {
                LAST[client.uid] = Last(url, 0)
            }
        }
        return null
    }
    
    /** The user always allows [client]: from now on also from the host of [url], and with a new quota for today. */
    fun allow(client: Client, url: HttpUrl) = synchronized(LOCK) {
        settings.allow(client, DisplayText.host(url))
        settings.use(client, today(), 0)
        LAST[client.uid] = Last(url, 0)
    }
    
    companion object
    {
        /** A large download may take several attempts. Without an end, the offset would carry data without limit. */
        const val MAX_REPETITIONS = 10
        
        /** Requests come on several threads; two must not share the last free place. */
        private val LOCK = Any()
        
        /** By UID and only in memory, as addresses are not stored. */
        private val LAST = HashMap<Int, Last>()
        
        /** For tests, which share the process. */
        internal fun forgetLast() = synchronized(LOCK) { LAST.clear() }
    }
}
