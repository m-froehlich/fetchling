// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import de.froehlichmedia.downloadbridge.IDownloadBridge
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The rules for addresses (SPEC.md, section 3).
 */
object RequestRules
{
    const val MAX_LENGTH = 2048
    
    /**
     * Result of a check: either the address to use or the status with which the request ends.
     *
     * @property url the parsed address, or null if it was refused
     * @property status the status for a refused address, otherwise STATUS_OK
     */
    class Check private constructor(val url: HttpUrl?, val status: Int)
    {
        companion object
        {
            fun accepted(url: HttpUrl) = Check(url, IDownloadBridge.STATUS_OK)
            
            fun refused(status: Int) = Check(null, status)
        }
    }
    
    /**
     * Checks the request of a client.
     *
     * @param url the address as the client sent it
     * @param offset the requested start offset
     * @param strict whether addresses with a query string are refused
     *
     * @return the parsed address or the reason for refusing it
     */
    fun check(url: String?, offset: Long, strict: Boolean): Check
    {
        val invalid = Check.refused(IDownloadBridge.STATUS_INVALID_REQUEST)
        if (url == null || offset < 0 || url.length > MAX_LENGTH || !url.startsWith("https://", ignoreCase = true))
        {
            return invalid
        }
        // The parser would silently repair spaces, backslashes and a missing host, so that the address shown might differ from the
        // one the client sent.
        val authority = url.substring("https://".length).takeWhile { it != '/' && it != '?' && it != '#' }
        if (url.any { it <= ' ' || it == '\\' || it == '\u007f' } || authority.isEmpty() || '@' in authority)
        {
            return invalid
        }
        val parsed = url.toHttpUrlOrNull() ?: return invalid
        if (parsed.fragment != null)
        {
            return invalid
        }
        return if (strict && parsed.query != null) Check.refused(IDownloadBridge.STATUS_BLOCKED) else Check.accepted(parsed)
    }
    
    /**
     * Checks the target of a redirect. A fragment is dropped, as HTTP allows it there and it is never sent.
     *
     * @param from the address that redirects
     * @param location the value of the Location header
     * @param strict whether addresses with a query string are refused
     *
     * @return the address to go on with, or null if it breaks the rules
     */
    fun redirect(from: HttpUrl, location: String, strict: Boolean): HttpUrl?
    {
        val target = from.resolve(location)?.newBuilder()?.fragment(null)?.build() ?: return null
        val credentials = target.username.isNotEmpty() || target.password.isNotEmpty()
        return target.takeIf { it.isHttps && !credentials && !(strict && it.query != null) }
    }
}
