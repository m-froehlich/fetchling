// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTextTest
{
    @Test
    fun removesWhatCouldMislead()
    {
        assertEquals("Bank allow", DisplayText.clean(" Bank\n\n\tallow\u202e\u200b\u0000 "))
        assertEquals("تطبيق", DisplayText.clean("تطبيق"))
        assertEquals(80, DisplayText.clean("a".repeat(500)).length)
    }
    
    @Test
    fun namesFileAndHost()
    {
        assertEquals("foo bar.zip", DisplayText.fileName("https://host.example/a/foo%20bar.zip?x=y".toHttpUrl()))
        assertEquals("a", DisplayText.fileName("https://host.example/a/".toHttpUrl()))
        assertEquals("", DisplayText.fileName("https://host.example".toHttpUrl()))
        assertEquals("host.example", DisplayText.host("https://host.example/a".toHttpUrl()))
        assertEquals("host.example:8443", DisplayText.host("https://host.example:8443/a".toHttpUrl()))
        assertEquals("[2606:4700::1]:444", DisplayText.host("https://[2606:4700::1]:444/a".toHttpUrl()))
    }
}
