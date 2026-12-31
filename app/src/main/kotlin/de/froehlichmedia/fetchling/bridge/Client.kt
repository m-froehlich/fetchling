// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.annotation.SuppressLint
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.os.Build
import java.security.MessageDigest

/**
 * One installed app.
 *
 * @property packageName its package name
 * @property label its name for the user
 * @property certificate the SHA-256 of its signing certificate
 */
data class ClientApp(val packageName: String, val label: String, val certificate: String)

/**
 * The caller of the bridge as Android reports it.
 *
 * @property uid the UID of the calling process
 * @property apps all packages that share this UID, usually one
 */
data class Client(val uid: Int, val apps: List<ClientApp>)
{
    /** The names of all packages for the user. */
    val label: String get() = apps.joinToString { it.label }
    
    /** All package names in one text, which identifies the client on this device. */
    val packages: String get() = apps.joinToString(",") { it.packageName }
    
    companion object
    {
        /**
         * Finds out who is calling.
         *
         * @param packages the package manager
         * @param uid the UID that Binder reported
         *
         * @return the client, or null if it cannot be identified
         */
        fun of(packages: PackageManager, uid: Int): Client?
        {
            val apps = packages.getPackagesForUid(uid).orEmpty().sorted().map { appOf(packages, it) ?: return null }
            return if (apps.isEmpty()) null else Client(uid, apps)
        }
        
        private fun appOf(packages: PackageManager, name: String): ClientApp?
        {
            val info = try
            {
                packageInfo(packages, name)
            }
            catch (_: PackageManager.NameNotFoundException)
            {
                return null
            }
            val signatures = signatures(info)
            if (signatures.isEmpty())
            {
                return null
            }
            val label = info.applicationInfo?.loadLabel(packages)?.toString().orEmpty()
            return ClientApp(name, DisplayText.clean(label).ifEmpty { name }, digest(signatures))
        }
        
        // GET_SIGNATURES is only used where nothing newer exists. The certificates are compared as a whole, so an app with
        // additional forged ones (CVE-2014-8609 and the like) does not match.
        @Suppress("DEPRECATION")
        @SuppressLint("PackageManagerGetSignatures")
        private fun packageInfo(packages: PackageManager, name: String): PackageInfo =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            {
                packages.getPackageInfo(name, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            else
            {
                packages.getPackageInfo(name, PackageManager.GET_SIGNATURES)
            }
        
        @Suppress("DEPRECATION")
        private fun signatures(info: PackageInfo): List<Signature> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
            {
                info.signingInfo?.apkContentsSigners.orEmpty().toList()
            }
            else
            {
                info.signatures.orEmpty().toList()
            }
        
        private fun digest(signatures: List<Signature>): String =
            signatures.map { hex(sha256(it.toByteArray())) }.sorted().joinToString(",")
        
        private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)
        
        private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}
