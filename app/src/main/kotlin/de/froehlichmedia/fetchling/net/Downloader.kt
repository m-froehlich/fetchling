// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import de.froehlichmedia.downloadbridge.IDownloadBridge
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import okhttp3.Authenticator
import okhttp3.Call
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/**
 * Downloads one file by the rules of SPEC.md, sections 5 and 6. Free of Android classes, so that it can be tested on the JVM.
 *
 * @param client the client from [createClient]
 * @param strict whether redirects to addresses with a query string are refused
 * @param log receives what happens on the network, for diagnostics
 */
class Downloader(client: OkHttpClient, private val strict: Boolean, private val log: (String) -> Unit = {})
{
    /** Every download has connections of its own, so that a server cannot link two clients through a shared one. */
    private val connections = ConnectionPool()
    private val client = client.newBuilder().connectionPool(connections).build()
    
    /** Receives the file. */
    fun interface Target
    {
        /**
         * The server delivers the file.
         *
         * @param offset the position in the file at which the contents begin
         * @param totalSize the size of the whole file, or -1 if unknown
         *
         * @return where the contents are written to; the caller closes it
         *
         * @throws IOException if the receiver is gone
         */
        fun open(offset: Long, totalSize: Long): OutputStream
    }
    
    /**
     * How a download ended.
     *
     * @property status one of the STATUS constants of the contract
     * @property bytesSent the number of bytes written to the target
     */
    data class Outcome(val status: Int, val bytesSent: Long)
    
    /** The answer does not deliver the file. */
    private class RefusedException(val status: Int) : IOException()
    
    /** The receiver does not take the contents any more. */
    private class TargetException(cause: IOException) : IOException(cause)
    
    private var bytesSent = 0L
    
    @Volatile
    private var cancelled = false
    
    @Volatile
    private var call: Call? = null
    
    /** Ends the download from any thread. */
    fun cancel()
    {
        cancelled = true
        call?.cancel()
    }
    
    /**
     * Downloads the file. Blocks until it is finished; to be used once.
     *
     * @param url the checked address
     * @param offset the number of bytes the client already has
     * @param target receives the contents
     *
     * @return how it ended
     */
    fun run(url: HttpUrl, offset: Long, target: Target): Outcome
    {
        val status = try
        {
            request(url, offset).use { deliver(it, offset, target) }
            IDownloadBridge.STATUS_OK
        }
        catch (e: IOException)
        {
            log("failed: " + generateSequence<Throwable>(e) { it.cause }.take(4).joinToString(" <- "))
            statusOf(e)
        }
        connections.evictAll()
        return Outcome(status, bytesSent)
    }
    
    private fun statusOf(e: IOException): Int = when
    {
        cancelled || e is TargetException -> IDownloadBridge.STATUS_CANCELLED
        e is RefusedException -> e.status
        isBlocked(e) -> IDownloadBridge.STATUS_BLOCKED
        else -> IDownloadBridge.STATUS_NETWORK_ERROR
    }
    
    /** With several addresses for one host, the failure of another address may come first. */
    private fun isBlocked(e: Throwable): Boolean =
        e is BlockedAddressException || e.suppressed.any { isBlocked(it) } || e.cause?.let { isBlocked(it) } == true
    
    private fun request(start: HttpUrl, offset: Long): Response
    {
        var url = start
        repeat(MAX_REDIRECTS + 1) {
            val response = execute(url, offset)
            log("${url.host}: ${response.code} ${response.protocol}, range ${response.header("Content-Range")}")
            if (response.code !in REDIRECTS)
            {
                return response
            }
            val location = response.use { it.header("Location") } ?: throw RefusedException(IDownloadBridge.STATUS_SERVER_ERROR)
            url = RequestRules.redirect(url, location, strict) ?: throw RefusedException(IDownloadBridge.STATUS_BLOCKED)
        }
        throw RefusedException(IDownloadBridge.STATUS_SERVER_ERROR)
    }
    
    private fun execute(url: HttpUrl, offset: Long): Response
    {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept-Encoding", "identity")
        if (offset > 0)
        {
            request.header("Range", "bytes=$offset-")
        }
        val next = client.newCall(request.build())
        call = next
        // cancel() may have come before the call was there.
        if (cancelled)
        {
            next.cancel()
        }
        return next.execute()
    }
    
    private fun deliver(response: Response, offset: Long, target: Target)
    {
        val body = response.body ?: throw RefusedException(IDownloadBridge.STATUS_SERVER_ERROR)
        val output = when
        {
            response.code == 200 -> open(target, 0, body.contentLength())
            response.code == 206 && offset > 0 -> open(target, offset, totalSize(response, offset))
            response.code == 416 && offset > 0 -> throw RefusedException(IDownloadBridge.STATUS_INVALID_OFFSET)
            else -> throw RefusedException(IDownloadBridge.STATUS_SERVER_ERROR)
        }
        output.use {
            val input = body.byteStream()
            val buffer = ByteArray(BUFFER_SIZE)
            while (true)
            {
                val count = input.read(buffer)
                if (count < 0)
                {
                    break
                }
                toTarget { it.write(buffer, 0, count) }
                bytesSent += count
            }
        }
    }
    
    private fun open(target: Target, offset: Long, totalSize: Long): OutputStream = toTarget { target.open(offset, totalSize) }
    
    private inline fun <T> toTarget(action: () -> T): T = try
    {
        action()
    }
    catch (e: IOException)
    {
        throw TargetException(e)
    }
    
    /** Checks that the partial answer begins where it was asked to, and reads the size of the whole file from it. */
    private fun totalSize(response: Response, offset: Long): Long
    {
        val match = CONTENT_RANGE.matchEntire(response.header("Content-Range").orEmpty().trim())
        if (match == null || match.groupValues[1].toLongOrNull() != offset)
        {
            throw RefusedException(IDownloadBridge.STATUS_SERVER_ERROR)
        }
        return match.groupValues[2].toLongOrNull() ?: -1
    }
    
    companion object
    {
        const val MAX_REDIRECTS = 5
        
        /** The same for every client and every version, so that it tells nothing about either. */
        const val USER_AGENT = "Fetchling"
        
        private const val BUFFER_SIZE = 64 * 1024
        private const val CONNECT_TIMEOUT_SECONDS = 20L
        private const val READ_TIMEOUT_SECONDS = 60L
        private val REDIRECTS = setOf(301, 302, 303, 307, 308)
        private val CONTENT_RANGE = Regex("bytes (\\d+)-\\d+/(\\d+|\\*)", RegexOption.IGNORE_CASE)
        
        /**
         * Creates the HTTP client: https only, without cookies, credentials, cache, proxy and automatic redirects.
         *
         * @param allowed decides which addresses may be connected to
         */
        fun createClient(allowed: (InetAddress) -> Boolean = AddressRules::isPublic): OkHttpClient = OkHttpClient.Builder()
            .socketFactory(GuardedSocketFactory(allowed))
            // A proxy would do the name lookup itself, and the address could no longer be checked.
            .proxy(Proxy.NO_PROXY)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .cache(null)
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .build()
    }
}
