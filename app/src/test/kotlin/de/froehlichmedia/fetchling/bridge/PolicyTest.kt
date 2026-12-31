// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.content.Context
import de.froehlichmedia.fetchling.bridge.Policy.Reason
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class PolicyTest
{
    private val a = ClientApp("a.client", "A", "aa")
    private val b = ClientApp("b.client", "B", "bb")
    private val client = Client(10001, listOf(a))
    private val settings by lazy { Settings(RuntimeEnvironment.getApplication()) }
    private var day = 100L
    private val policy by lazy { Policy(settings) { day } }
    
    @After
    fun forget() = Policy.forgetLast()
    
    private fun url(name: String, host: String = "host.example"): HttpUrl = "https://$host/$name".toHttpUrl()
    
    private fun ask(name: String, offset: Long = 0, from: Client = client) = policy.question(from, url(name), offset)
    
    private val unusual = "a".repeat(101)
    
    @Test
    fun asksWithoutAPermission()
    {
        assertEquals(emptySet<Reason>(), ask("f"))
        assertEquals(setOf(Reason.UNUSUAL), ask(unusual))
        settings.askUnusual = false
        assertEquals("still pointed out", setOf(Reason.UNUSUAL), ask(unusual))
    }
    
    @Test
    fun asksForEveryNewHost()
    {
        policy.allow(client, url("f"))
        assertNull(ask("g"))
        listOf("data.host.example", "host.example:8443").forEach {
            assertEquals(setOf(Reason.NEW_HOST), policy.question(client, url("f", it), 0))
            policy.allow(client, url("f", it))
            assertNull(policy.question(client, url("g", it), 0))
        }
        assertNull(ask("h"))
    }
    
    @Test
    fun asksOnceForAPermissionOfAnOlderVersion()
    {
        val permissions = RuntimeEnvironment.getApplication().getSharedPreferences("permissions", Context.MODE_PRIVATE)
        permissions.edit().putString("a.client", "aa\nA").apply()
        assertEquals(setOf(Reason.NEW_HOST), ask("f"))
        policy.allow(client, url("f"))
        assertNull(ask("g"))
    }
    
    @Test
    fun limitsTheDownloadsOfADay()
    {
        policy.allow(client, url("first"))
        repeat(5) { assertNull(ask("f$it")) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("f5"))
        assertEquals("a question changes nothing", setOf(Reason.DAILY_LIMIT), ask("f5"))
        policy.allow(client, url("f5"))
        repeat(5) { assertNull(ask("g$it")) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("g5"))
        day++
        repeat(5) { assertNull(ask("h$it")) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("h5"))
        settings.dailyLimit = 10
        repeat(5) { assertNull(ask("i$it")) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("i5"))
        settings.dailyLimit = 0
        repeat(50) { assertNull(ask("j$it")) }
    }
    
    @Test
    fun resumingIsFreeForSomeTime()
    {
        policy.allow(client, url("first"))
        repeat(5) { assertNull(ask("f$it")) }
        repeat(10) { assertNull(ask("f4", it * 1000L)) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("f4", 10_000))
    }
    
    @Test
    fun usedUpRepetitionsCount()
    {
        policy.allow(client, url("f"))
        repeat(10 + 5) { assertNull(ask("f", it.toLong())) }
        assertEquals(setOf(Reason.DAILY_LIMIT), ask("f", 15))
    }
    
    @Test
    fun asksAboutUnusualRequests()
    {
        policy.allow(client, url("f"))
        assertEquals(setOf(Reason.UNUSUAL), ask(unusual))
        assertEquals(setOf(Reason.UNUSUAL), ask("f", Long.MAX_VALUE))
        policy.allow(client, url(unusual))
        assertEquals("also after it was allowed", setOf(Reason.UNUSUAL), ask(unusual))
        assertEquals(setOf(Reason.NEW_HOST, Reason.UNUSUAL), policy.question(client, url(unusual, "other.example"), 0))
        settings.askUnusual = false
        assertNull(ask(unusual))
    }
    
    @Test
    fun aSharedUidNeedsTheHostForAllItsApps()
    {
        policy.allow(client, url("f"))
        val both = Client(10001, listOf(a, b))
        assertEquals(emptySet<Reason>(), ask("f", from = both))
        policy.allow(Client(10002, listOf(b)), url("f", "other.example"))
        assertEquals(setOf(Reason.NEW_HOST), ask("f", from = both))
        policy.allow(both, url("f"))
        assertNull(ask("f", from = both))
    }
    
    @Test
    fun revokingForgetsHostsAndCounter()
    {
        policy.allow(client, url("f"))
        assertNull(ask("g"))
        settings.revoke("a.client")
        assertEquals(emptySet<String>(), settings.hosts("a.client"))
        assertEquals(0, settings.used(client, day))
        policy.allow(client, url("f", "other.example"))
        assertEquals(setOf(Reason.NEW_HOST), ask("f"))
    }
    
    @Test
    fun anotherCertificateDoesNotInheritHosts()
    {
        policy.allow(client, url("f"))
        val changed = Client(10001, listOf(a.copy(certificate = "cc")))
        policy.allow(changed, url("f", "other.example"))
        assertEquals(setOf("other.example"), settings.hosts("a.client"))
        assertFalse(settings.isAllowed(client))
    }
}
