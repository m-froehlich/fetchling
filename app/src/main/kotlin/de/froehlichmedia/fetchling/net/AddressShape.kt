// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import okhttp3.HttpUrl

/**
 * Tells usual download addresses from those with room for hidden data. It does not look for the data itself, which no app would leave
 * recognisable, but limits how much fits in. The limits come from real addresses, see the plan limits-for-smuggling.md.
 *
 * Everything is measured as it is sent, that is percent-encoded.
 */
object AddressShape
{
    const val MAX_PATH = 160
    const val MAX_FILE_NAME = 100
    const val MAX_DIRECTORY = 32
    
    /** For a single directory, as many addresses contain a hash. */
    const val MAX_LONG_DIRECTORY = 64
    
    /** With the separators, as their number and order can carry data too. */
    const val MAX_QUERY = 32
    
    /** No usual file is larger than 100 GB; a larger offset is just a number that is sent. */
    const val MAX_OFFSET = 100_000_000_000L
    
    /**
     * @param url the address of the client, not the target of a redirect: those are often long, but come from the server
     * @param offset the requested start offset
     *
     * @return whether the request exceeds one of the limits
     */
    fun isUnusual(url: HttpUrl, offset: Long): Boolean
    {
        val directories = url.encodedPathSegments.dropLast(1).map { it.length }
        return offset > MAX_OFFSET ||
            url.encodedPath.length > MAX_PATH ||
            url.encodedPathSegments.last().length > MAX_FILE_NAME ||
            directories.any { it > MAX_LONG_DIRECTORY } ||
            directories.count { it > MAX_DIRECTORY } > 1 ||
            (url.encodedQuery?.length ?: 0) > MAX_QUERY
    }
}
