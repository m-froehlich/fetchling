// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import java.net.InetAddress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressRulesTest
{
    @Test
    fun allowsPublicAddresses()
    {
        listOf(
            "1.1.1.1", "9.255.255.255", "11.0.0.0", "100.63.255.255", "100.128.0.0", "172.15.255.255", "172.32.0.0", "192.167.1.1", "223.255.255.255",
            "2606:4700:4700::1111", "2a00:1450:4001::1", "64:ff9b::101:101", "2002:101:101::1"
        ).forEach { assertTrue(it, AddressRules.isPublic(InetAddress.getByName(it))) }
    }
    
    @Test
    fun blocksEverythingElse()
    {
        listOf(
            "0.0.0.0", "10.0.0.1", "100.64.0.1", "100.127.255.255", "127.0.0.1", "127.9.9.9", "169.254.169.254", "172.16.0.1", "172.31.255.255",
            "192.168.178.1", "224.0.0.1", "239.255.255.250", "240.0.0.1", "255.255.255.255",
            "::", "::1", "::10.0.0.1", "::ffff:192.168.1.1", "fe80::1", "fec0::1", "fc00::1", "fd12:3456::1", "ff02::1",
            "64:ff9b::c0a8:101", "64:ff9b:1::a00:1", "2002:c0a8:101::1", "2001:0:1::1"
        ).forEach { assertFalse(it, AddressRules.isPublic(InetAddress.getByName(it))) }
    }
}
