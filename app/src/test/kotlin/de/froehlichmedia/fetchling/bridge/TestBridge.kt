// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.app.PendingIntent
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.os.Looper
import android.os.ParcelFileDescriptor
import de.froehlichmedia.downloadbridge.IDownload
import de.froehlichmedia.downloadbridge.IDownloadBridge
import de.froehlichmedia.downloadbridge.IDownloadCallback
import de.froehlichmedia.fetchling.net.Downloader
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.rules.ExternalResource
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.shadows.ShadowBinder

/** Records what the bridge tells a client. */
class TestCallback : IDownloadCallback.Stub()
{
    val statuses = mutableListOf<Int>()
    var confirmation: PendingIntent? = null
    var offset = -1L
    var totalSize = -2L
    var bytesSent = -1L
    private val finished = CountDownLatch(1)
    
    override fun onConfirmationRequired(confirmation: PendingIntent)
    {
        this.confirmation = confirmation
    }
    
    override fun onStarted(stream: ParcelFileDescriptor, offset: Long, totalSize: Long)
    {
        this.offset = offset
        this.totalSize = totalSize
    }
    
    override fun onFinished(status: Int, bytesSent: Long)
    {
        statuses += status
        this.bytesSent = bytesSent
        finished.countDown()
    }
    
    fun await(): Int
    {
        check(finished.await(10, TimeUnit.SECONDS)) { "not finished" }
        return statuses.single()
    }
}

/** Runs the service with an https server on this machine and with installed clients. */
class TestBridge : ExternalResource()
{
    val context: Context get() = RuntimeEnvironment.getApplication()
    val server = MockWebServer()
    
    /** What went into the pipe. The JVM has no pipe that behaves like Android's. */
    val sent = ByteArrayOutputStream()
    lateinit var service: ServiceController<BridgeService>
    lateinit var bridge: IDownloadBridge
    
    override fun before()
    {
        val certificate = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory(), false)
        server.start(InetAddress.getByName("localhost"), 0)
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        BridgeService.httpClient = Downloader.createClient { true }.newBuilder()
            .sslSocketFactory(trust.sslSocketFactory(), trust.trustManager)
            .build()
        BridgeRequest.pipeOutput = { pipe, _ -> sent.also { pipe.close() } }
        service = Robolectric.buildService(BridgeService::class.java).create()
        bridge = service.get().onBind(null) as IDownloadBridge
    }
    
    override fun after()
    {
        Requests.cancelAll()
        Policy.forgetLast()
        ShadowBinder.reset()
        server.shutdown()
    }
    
    fun install(uid: Int, packageName: String, label: String, certificate: String = "aa")
    {
        val signing = SigningInfo()
        shadowOf(signing).setSignatures(arrayOf(Signature(certificate)))
        val info = PackageInfo().apply {
            this.packageName = packageName
            signingInfo = signing
            applicationInfo = ApplicationInfo().apply {
                this.packageName = packageName
                this.uid = uid
                nonLocalizedLabel = label
            }
        }
        val packages = shadowOf(context.packageManager)
        packages.installPackage(info)
        packages.setPackagesForUid(uid, packageName)
    }
    
    fun fetch(uid: Int, callback: TestCallback, path: String = "/file.zip", offset: Long = 0): IDownload =
        fetchUrl(uid, callback, server.url(path).newBuilder().host("localhost").build().toString(), offset)
    
    fun fetchUrl(uid: Int, callback: TestCallback, url: String?, offset: Long = 0): IDownload
    {
        ShadowBinder.setCallingUid(uid)
        return bridge.fetch(url, offset, callback)
    }
    
    fun waiting(): BridgeRequest = Requests.find(shadowIdOfLast())!!
    
    private fun shadowIdOfLast(): Int = generateSequence(1) { it + 1 }.take(1000).last { Requests.find(it) != null }
    
    fun idle() = shadowOf(Looper.getMainLooper()).idle()
}
