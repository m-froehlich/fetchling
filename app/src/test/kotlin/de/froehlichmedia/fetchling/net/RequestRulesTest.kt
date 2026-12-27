// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import de.froehlichmedia.downloadbridge.IDownloadBridge
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RequestRulesTest
{
    private fun status(url: String?, offset: Long = 0, strict: Boolean = false) = RequestRules.check(url, offset, strict).status
    
    @Test
    fun acceptsHttpsAddresses()
    {
        listOf("https://host.example/a.zip", "HTTPS://host.example/a.zip", "https://host.example:8443/a?b=c", "https://host.example/@a")
            .forEach { assertEquals(it, IDownloadBridge.STATUS_OK, status(it)) }
    }
    
    @Test
    fun refusesInvalidRequests()
    {
        listOf(
            null, "", "host.example/a", "http://host.example/a", "ftp://host.example/a", "https://", "https:///a", "https://user@host.example/a",
            "https://user:pw@host.example/a", "https://@host.example/a", "https://host.example/a#b", "https://host.example/a#", " https://host.example/a",
            "https://host.example/a b", "https://host.example/a\n", "https:\\\\host.example\\a", "https://host.example/" + "a".repeat(2048)
        ).forEach { assertEquals(it, IDownloadBridge.STATUS_INVALID_REQUEST, status(it)) }
        assertEquals(IDownloadBridge.STATUS_INVALID_REQUEST, status("https://host.example/a", offset = -1))
    }
    
    @Test
    fun strictModeRefusesQueryStrings()
    {
        assertEquals(IDownloadBridge.STATUS_BLOCKED, status("https://host.example/a?b=c", strict = true))
        assertEquals(IDownloadBridge.STATUS_BLOCKED, status("https://host.example/a?", strict = true))
        assertEquals(IDownloadBridge.STATUS_OK, status("https://host.example/a", strict = true))
    }
    
    @Test
    fun showsInternationalHostsInAsciiForm()
    {
        assertEquals("xn--bcher-kva.example", RequestRules.check("https://bücher.example/a", 0, false).url?.host)
    }
    
    @Test
    fun checksRedirects()
    {
        val from = "https://host.example/dir/a".toHttpUrl()
        assertEquals("https://host.example/dir/b", RequestRules.redirect(from, "b", false).toString())
        assertEquals("https://other.example/b", RequestRules.redirect(from, "https://other.example/b#part", false).toString())
        assertEquals("https://other.example/b?c", RequestRules.redirect(from, "//other.example/b?c", false).toString())
        assertNull(RequestRules.redirect(from, "http://other.example/b", false))
        assertNull(RequestRules.redirect(from, "https://user@other.example/b", false))
        assertNull(RequestRules.redirect(from, "file:///etc/hosts", false))
        assertNull(RequestRules.redirect(from, "https://other.example/b?c", true))
    }
}
