// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import de.froehlichmedia.downloadbridge.IDownloadBridge
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.MockResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPowerManager

@RunWith(RobolectricTestRunner::class)
class BridgeServiceTest
{
    @get:Rule
    val test = TestBridge()
    
    private val settings by lazy { Settings(test.context) }
    
    private fun client(uid: Int) = Client.of(test.context.packageManager, uid)!!
    
    @Test
    fun asksBeforeAnythingGoesToTheNetwork()
    {
        test.install(10001, "a.client", "Client")
        val callback = TestCallback()
        test.fetch(10001, callback)
        assertNotNull(callback.confirmation)
        assertTrue(callback.confirmation!!.isImmutable)
        assertEquals(emptyList<Int>(), callback.statuses)
        assertEquals("Client", test.waiting().client.label)
        assertEquals(0, test.server.requestCount)
    }
    
    @Test
    fun deliversTheFileAfterTheUserAgreed()
    {
        test.install(10001, "a.client", "Client")
        test.server.enqueue(MockResponse().setBody("contents"))
        val callback = TestCallback()
        test.fetch(10001, callback)
        test.waiting().allow()
        assertEquals(IDownloadBridge.STATUS_OK, callback.await())
        assertEquals("contents", test.sent.toString())
        assertEquals(8L, callback.bytesSent)
        assertEquals(8L, callback.totalSize)
        assertEquals(0L, callback.offset)
        assertFalse(settings.isAllowed(client(10001)))
    }
    
    @Test
    fun doesNotAskAnAllowedClientAgain()
    {
        test.install(10001, "a.client", "Client")
        settings.allow(client(10001))
        test.server.enqueue(MockResponse().setResponseCode(206).addHeader("Content-Range", "bytes 3-7/8").setBody("tents"))
        val callback = TestCallback()
        test.fetch(10001, callback, offset = 3)
        assertEquals(IDownloadBridge.STATUS_OK, callback.await())
        assertNull(callback.confirmation)
        assertEquals(3L, callback.offset)
        assertEquals("tents", test.sent.toString())
    }
    
    @Test
    fun asksAgainIfTheCertificateChangedOrThePermissionWasRevoked()
    {
        test.install(10001, "a.client", "Client", "aa")
        settings.allow(client(10001))
        test.install(10001, "a.client", "Client", "bb")
        assertFalse(settings.isAllowed(client(10001)))
        test.install(10001, "a.client", "Client", "aa")
        assertTrue(settings.isAllowed(client(10001)))
        settings.revoke("a.client")
        assertFalse(settings.isAllowed(client(10001)))
    }
    
    @Test
    fun aSharedUidIsOnlyAllowedAsAWhole()
    {
        test.install(10001, "a.client", "A")
        test.install(10001, "b.client", "B")
        shadowOf(test.context.packageManager).setPackagesForUid(10001, "a.client")
        settings.allow(client(10001))
        shadowOf(test.context.packageManager).setPackagesForUid(10001, "a.client", "b.client")
        assertEquals("A, B", client(10001).label)
        assertFalse(settings.isAllowed(client(10001)))
        settings.allow(client(10001))
        assertTrue(settings.isAllowed(client(10001)))
    }
    
    @Test
    fun reportsDecliningAndCancellingOnce()
    {
        test.install(10001, "a.client", "Client")
        val declined = TestCallback()
        test.fetch(10001, declined)
        test.waiting().run {
            decline()
            decline()
            allow()
            cancel()
        }
        assertEquals(IDownloadBridge.STATUS_DECLINED, declined.await())
        val cancelled = TestCallback()
        test.fetch(10001, cancelled).cancel()
        assertEquals(IDownloadBridge.STATUS_CANCELLED, cancelled.await())
        assertEquals(0, test.server.requestCount)
    }
    
    @Test
    fun cancelsARunningDownload()
    {
        test.install(10001, "a.client", "Client")
        settings.allow(client(10001))
        test.server.enqueue(MockResponse().setBody("a".repeat(100_000)).throttleBody(100, 1, TimeUnit.SECONDS))
        val callback = TestCallback()
        val handle = test.fetch(10001, callback)
        assertNotNull(test.server.takeRequest(10, TimeUnit.SECONDS))
        handle.cancel()
        assertEquals(IDownloadBridge.STATUS_CANCELLED, callback.await())
    }
    
    @Test
    fun endsEverythingWhenTheLastClientUnbinds()
    {
        test.install(10001, "a.client", "Client")
        val callback = TestCallback()
        test.fetch(10001, callback)
        test.service.get().onUnbind(null)
        assertEquals(IDownloadBridge.STATUS_CANCELLED, callback.await())
    }
    
    @Test
    fun refusesInvalidAndStrictlyForbiddenAddresses()
    {
        test.install(10001, "a.client", "Client")
        listOf(null, "http://host.example/a", "https://host.example/a#b").forEach {
            val callback = TestCallback()
            test.fetchUrl(10001, callback, it)
            assertEquals(IDownloadBridge.STATUS_INVALID_REQUEST, callback.await())
            assertNull(callback.confirmation)
        }
        settings.strict = true
        val callback = TestCallback()
        test.fetchUrl(10001, callback, "https://host.example/a?b=c")
        assertEquals(IDownloadBridge.STATUS_BLOCKED, callback.await())
    }
    
    @Test
    fun aClientCannotStackQuestionsButDoesNotBlockOthers()
    {
        test.install(10001, "a.client", "A")
        test.install(10002, "b.client", "B")
        test.fetch(10001, TestCallback())
        val second = TestCallback()
        test.fetch(10001, second)
        assertEquals(IDownloadBridge.STATUS_BUSY, second.await())
        val other = TestCallback()
        test.fetch(10002, other)
        assertNotNull(other.confirmation)
    }
    
    @Test
    fun remembersWhatHappenedWithoutTheWholeAddress()
    {
        test.install(10001, "a.client", "Client")
        test.server.enqueue(MockResponse().setBody("contents"))
        val callback = TestCallback()
        test.fetch(10001, callback, "/secret/file.zip?data=words")
        test.waiting().allow()
        callback.await()
        test.fetch(10001, TestCallback())
        test.waiting().decline()
        val entries = History(test.context).entries()
        assertEquals(listOf(IDownloadBridge.STATUS_DECLINED, IDownloadBridge.STATUS_OK), entries.map { it.status })
        assertEquals(History.Entry(entries[1].time, "Client", "file.zip", "localhost:${test.server.port}", 0, 8), entries[1])
    }
    
    @Test
    fun remembersTheReceivedSizeIfTheServerNamesNone()
    {
        test.install(10001, "a.client", "Client")
        settings.allow(client(10001))
        test.server.enqueue(MockResponse().setBody("contents").removeHeader("Content-Length"))
        val whole = TestCallback()
        test.fetch(10001, whole)
        assertEquals(IDownloadBridge.STATUS_OK, whole.await())
        assertEquals(-1L, whole.totalSize)
        test.server.enqueue(MockResponse().setResponseCode(206).addHeader("Content-Range", "bytes 3-7/*").setBody("tents").removeHeader("Content-Length"))
        val resumed = TestCallback()
        test.fetch(10001, resumed, offset = 3)
        assertEquals(IDownloadBridge.STATUS_OK, resumed.await())
        assertEquals(listOf(8L, 8L), History(test.context).entries().map { it.size })
    }
    
    @Test
    fun forgetsAPermissionOnceTheAppComesWithAnotherCertificate()
    {
        test.install(10001, "a.client", "A", "aa")
        test.install(10002, "b.client", "B", "aa")
        settings.allow(client(10001))
        settings.allow(client(10002))
        test.server.enqueue(MockResponse().setBody("a"))
        val same = TestCallback()
        test.fetch(10002, same)
        same.await()
        test.install(10001, "a.client", "A", "bb")
        val changed = TestCallback()
        test.fetch(10001, changed)
        assertNotNull(changed.confirmation)
        assertEquals(listOf("b.client"), settings.allowed().map { it.packageName })
    }
    
    @Test
    fun keepsOnlyTheNewestEntries()
    {
        val history = History(test.context)
        repeat(60) { history.add(History.Entry(it.toLong(), "Client", "file", "host.example", 0, 1)) }
        assertEquals((59L downTo 10L).toList(), history.entries().map { it.time })
    }
    
    @Test
    fun refusesUnknownCallers()
    {
        val callback = TestCallback()
        test.fetch(10099, callback)
        assertEquals(IDownloadBridge.STATUS_INTERNAL_ERROR, callback.await())
    }
    
    @Test
    fun showsANotificationWhileDownloading()
    {
        test.install(10001, "a.client", "Client")
        settings.allow(client(10001))
        test.server.enqueue(MockResponse().setBody("a".repeat(100_000)).throttleBody(100, 1, TimeUnit.SECONDS))
        val callback = TestCallback()
        test.fetch(10001, callback)
        test.idle()
        val service = shadowOf(test.service.get())
        assertTrue(ShadowPowerManager.getLatestWakeLock().isHeld)
        assertEquals("file.zip", service.lastForegroundNotification.extras.getString("android.title"))
        CancelReceiver().onReceive(null, null)
        assertEquals(IDownloadBridge.STATUS_CANCELLED, callback.await())
        test.idle()
        assertTrue(service.isForegroundStopped)
        assertFalse(ShadowPowerManager.getLatestWakeLock().isHeld)
    }
}
