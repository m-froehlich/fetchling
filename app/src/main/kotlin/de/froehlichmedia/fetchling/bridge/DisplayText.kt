// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import okhttp3.HttpUrl

/**
 * Prepares texts for the confirmation. Names come from the client and may try to mislead the user.
 */
object DisplayText
{
    private const val MAX_LENGTH = 80
    
    /**
     * Removes everything invisible, such as line breaks and characters that change the writing direction, and limits the length.
     *
     * @param text any text from outside
     *
     * @return the text for one line
     */
    fun clean(text: String): String
    {
        val visible = text.map { if (it.isWhitespace()) ' ' else it }
            .filter { it.category !in INVISIBLE }
            .joinToString("")
            .replace(Regex(" +"), " ")
            .trim()
        return if (visible.length <= MAX_LENGTH) visible else visible.take(MAX_LENGTH - 1) + "…"
    }
    
    /**
     * @param url the requested address
     *
     * @return the last part of its path, or an empty text if the path has none
     */
    fun fileName(url: HttpUrl): String = clean(url.pathSegments.lastOrNull { it.isNotEmpty() }.orEmpty())
    
    /**
     * @param url the requested address
     *
     * @return the host in ASCII form, with the port unless it is the usual one
     */
    fun host(url: HttpUrl): String
    {
        val host = if (':' in url.host) "[${url.host}]" else url.host
        return if (url.port == 443) host else "$host:${url.port}"
    }
    
    private val INVISIBLE = setOf(
        CharCategory.CONTROL, CharCategory.FORMAT, CharCategory.PRIVATE_USE, CharCategory.UNASSIGNED,
        CharCategory.LINE_SEPARATOR, CharCategory.PARAGRAPH_SEPARATOR
    )
}
