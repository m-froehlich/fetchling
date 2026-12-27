// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import de.froehlichmedia.downloadbridge.IDownloadBridge
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class DownloaderTest
{
    private class Recorder : Downloader.Target
    {
        var offset: Long? = null
        var totalSize: Long? = null
        val bytes = ByteArrayOutputStream()
        
        override fun open(offset: Long, totalSize: Long): OutputStream
        {
            this.offset = offset
            this.totalSize = totalSize
            return bytes
        }
    }
    
    @get:Rule
    val timeout: Timeout = Timeout.seconds(20)
    
    private val server = MockWebServer()
    private val contents = ByteArray(300_000) { (it * 31).toByte() }
    private lateinit var trust: HandshakeCertificates
    
    @Before
    fun start()
    {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start(InetAddress.getByName("localhost"), 0)
        trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
    }
    
    @After
    fun stop() = server.shutdown()
    
    private fun client(allowed: (InetAddress) -> Boolean = { true }): OkHttpClient =
        Downloader.createClient(allowed).newBuilder().sslSocketFactory(trust.sslSocketFactory(), trust.trustManager).build()
    
    private fun download(target: Downloader.Target, offset: Long = 0, strict: Boolean = false, path: String = "/file.zip") =
        Downloader(client(), strict).run(url(path), offset, target)
    
    /** The certificate is for this name, whatever the machine calls itself. */
    private fun url(path: String) = server.url(path).newBuilder().host("localhost").build()
    
    private fun body(from: Int = 0) = Buffer().write(contents, from, contents.size - from)
    
    private fun assertRefused(status: Int, offset: Long = 0, strict: Boolean = false)
    {
        val target = Recorder()
        assertEquals(Downloader.Outcome(status, 0), download(target, offset, strict))
        assertNull(target.offset)
    }
    
    @Test
    fun deliversTheWholeFile()
    {
        server.enqueue(MockResponse().setBody(body()))
        val target = Recorder()
        assertEquals(Downloader.Outcome(IDownloadBridge.STATUS_OK, contents.size.toLong()), download(target))
        assertArrayEquals(contents, target.bytes.toByteArray())
        assertEquals(0L, target.offset)
        assertEquals(contents.size.toLong(), target.totalSize)
    }
    
    /** A connection closed too early only shows now and then, and only with small files. */
    @Test
    fun deliversManySmallFiles()
    {
        repeat(200) {
            server.enqueue(MockResponse().setBody("a"))
            assertEquals("download $it", Downloader.Outcome(IDownloadBridge.STATUS_OK, 1), download(Recorder()))
        }
    }
    
    @Test
    fun sendsNothingThatIdentifiesAnyone()
    {
        server.enqueue(MockResponse().addHeader("Set-Cookie", "id=1").setBody("a"))
        server.enqueue(MockResponse().setBody("a"))
        repeat(2) { assertEquals(IDownloadBridge.STATUS_OK, download(Recorder()).status) }
        server.takeRequest()
        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("identity", request.getHeader("Accept-Encoding"))
        // The names with a colon are the request line of HTTP/2.
        val names = request.headers.names().map { it.lowercase() }.filterNot { it.startsWith(":") }
        assertEquals(setOf("user-agent", "accept-encoding"), names.toSet())
        assertEquals("Fetchling", request.getHeader("User-Agent"))
    }
    
    @Test
    fun passesCompressedContentsOnUnchanged()
    {
        server.enqueue(MockResponse().addHeader("Content-Encoding", "gzip").setBody("not really gzip"))
        val target = Recorder()
        assertEquals(IDownloadBridge.STATUS_OK, download(target).status)
        assertEquals("not really gzip", target.bytes.toString())
    }
    
    @Test
    fun resumesAtTheOffset()
    {
        val range = "bytes 1000-${contents.size - 1}/${contents.size}"
        server.enqueue(MockResponse().setResponseCode(206).addHeader("Content-Range", range).setBody(body(1000)))
        val target = Recorder()
        assertEquals(Downloader.Outcome(IDownloadBridge.STATUS_OK, contents.size - 1000L), download(target, 1000))
        assertEquals("bytes=1000-", server.takeRequest().getHeader("Range"))
        assertEquals(1000L, target.offset)
        assertEquals(contents.size.toLong(), target.totalSize)
        assertArrayEquals(contents.copyOfRange(1000, contents.size), target.bytes.toByteArray())
    }
    
    @Test
    fun startsAtZeroIfTheServerIgnoresTheRange()
    {
        server.enqueue(MockResponse().setBody(body()))
        val target = Recorder()
        assertEquals(IDownloadBridge.STATUS_OK, download(target, 1000).status)
        assertEquals(0L, target.offset)
        assertArrayEquals(contents, target.bytes.toByteArray())
    }
    
    @Test
    fun refusesAWrongRange()
    {
        server.enqueue(MockResponse().setResponseCode(206).addHeader("Content-Range", "bytes 5-9/10").setBody("abcde"))
        assertRefused(IDownloadBridge.STATUS_SERVER_ERROR, offset = 3)
        server.enqueue(MockResponse().setResponseCode(206).setBody("abcde"))
        assertRefused(IDownloadBridge.STATUS_SERVER_ERROR, offset = 3)
    }
    
    @Test
    fun reportsErrorsOfTheServer()
    {
        server.enqueue(MockResponse().setResponseCode(416))
        assertRefused(IDownloadBridge.STATUS_INVALID_OFFSET, offset = 3)
        listOf(204, 401, 404, 500).forEach {
            server.enqueue(MockResponse().setResponseCode(it))
            assertRefused(IDownloadBridge.STATUS_SERVER_ERROR)
        }
    }
    
    @Test
    fun followsFiveRedirectsButNotSix()
    {
        repeat(5) { server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/next$it")) }
        server.enqueue(MockResponse().setBody("done"))
        val target = Recorder()
        assertEquals(IDownloadBridge.STATUS_OK, download(target).status)
        assertEquals("done", target.bytes.toString())
        repeat(6) { server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "/next$it")) }
        assertRefused(IDownloadBridge.STATUS_SERVER_ERROR)
        assertEquals(12, server.requestCount)
    }
    
    @Test
    fun refusesRedirectsThatBreakTheRules()
    {
        server.enqueue(MockResponse().setResponseCode(301).addHeader("Location", "http://localhost:${server.port}/a"))
        assertRefused(IDownloadBridge.STATUS_BLOCKED)
        server.enqueue(MockResponse().setResponseCode(301).addHeader("Location", "/a?b"))
        assertRefused(IDownloadBridge.STATUS_BLOCKED, strict = true)
        assertEquals(2, server.requestCount)
    }
    
    @Test
    fun neverConnectsToBlockedAddresses()
    {
        val downloader = Downloader(client(AddressRules::isPublic), false)
        assertEquals(Downloader.Outcome(IDownloadBridge.STATUS_BLOCKED, 0), downloader.run(url("/a"), 0, Recorder()))
        assertEquals(0, server.requestCount)
    }
    
    @Test
    fun checksTheAddressAgainAfterARedirect()
    {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", "https://127.0.0.2:${server.port}/a"))
        val downloader = Downloader(client { it.hostAddress != "127.0.0.2" }, false)
        assertEquals(IDownloadBridge.STATUS_BLOCKED, downloader.run(url("/a"), 0, Recorder()).status)
        assertEquals(1, server.requestCount)
    }
    
    @Test
    fun refusesUntrustedCertificates()
    {
        server.enqueue(MockResponse().setBody("a"))
        val outcome = Downloader(Downloader.createClient { true }, false).run(url("/a"), 0, Recorder())
        assertEquals(IDownloadBridge.STATUS_NETWORK_ERROR, outcome.status)
    }
    
    @Test
    fun reportsALostConnection()
    {
        server.enqueue(MockResponse().setBody(body()).setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        val target = Recorder()
        val outcome = download(target)
        assertEquals(IDownloadBridge.STATUS_NETWORK_ERROR, outcome.status)
        assertEquals(outcome.bytesSent, target.bytes.size().toLong())
        assertTrue(outcome.bytesSent < contents.size)
    }
    
    @Test
    fun treatsAReceiverThatIsGoneAsCancelled()
    {
        server.enqueue(MockResponse().setBody(body()))
        val gone = object : OutputStream()
        {
            override fun write(b: Int) = throw IOException("EPIPE")
        }
        assertEquals(Downloader.Outcome(IDownloadBridge.STATUS_CANCELLED, 0), download({ _, _ -> gone }))
    }
    
    @Test
    fun canBeCancelledWhileRunning()
    {
        server.enqueue(MockResponse().setBody(body()).throttleBody(1000, 1, TimeUnit.SECONDS))
        val started = CountDownLatch(1)
        val downloader = Downloader(client(), false)
        var outcome: Downloader.Outcome? = null
        val worker = thread {
            outcome = downloader.run(url("/a"), 0) { _, _ ->
                started.countDown()
                ByteArrayOutputStream()
            }
        }
        assertTrue(started.await(10, TimeUnit.SECONDS))
        downloader.cancel()
        worker.join(10_000)
        assertFalse(worker.isAlive)
        assertEquals(IDownloadBridge.STATUS_CANCELLED, outcome?.status)
    }
    
    @Test
    fun canBeCancelledBeforeItRuns()
    {
        val downloader = Downloader(client(), false)
        downloader.cancel()
        assertEquals(IDownloadBridge.STATUS_CANCELLED, downloader.run(url("/a"), 0, Recorder()).status)
        assertEquals(0, server.requestCount)
    }
}
