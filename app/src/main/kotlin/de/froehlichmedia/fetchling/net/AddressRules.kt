// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import java.net.Inet4Address
import java.net.InetAddress

/**
 * Tells public addresses from those in the user's own network or device (SPEC.md, section 5).
 */
object AddressRules
{
    /**
     * @param address the address a connection would go to
     *
     * @return whether the bridge may connect to it
     */
    fun isPublic(address: InetAddress): Boolean
    {
        val bytes = address.address
        return if (address is Inet4Address) isPublicV4(bytes, 0) else isPublicV6(bytes)
    }
    
    private fun isPublicV4(bytes: ByteArray, start: Int): Boolean
    {
        val first = bytes[start].toInt() and 0xff
        val second = bytes[start + 1].toInt() and 0xff
        return when (first)
        {
            0, 10, 127 -> false
            100 -> second !in 64..127
            169 -> second != 254
            172 -> second !in 16..31
            192 -> second != 168
            // Multicast from 224 on, reserved and broadcast from 240 on.
            else -> first < 224
        }
    }
    
    private fun isPublicV6(bytes: ByteArray): Boolean
    {
        val groups = IntArray(8) { ((bytes[2 * it].toInt() and 0xff) shl 8) or (bytes[2 * it + 1].toInt() and 0xff) }
        val leadingZeros = groups.takeWhile { it == 0 }.size
        return when
        {
            // Unspecified, loopback, IPv4-compatible and IPv4-mapped.
            leadingZeros >= 6 || leadingZeros == 5 && groups[5] == 0xffff -> isPublicV4(bytes, 12)
            // NAT64: the IPv4 address is at the end.
            groups[0] == 0x64 && groups[1] == 0xff9b -> isPublicV4(bytes, 12)
            // 6to4: the IPv4 address follows the prefix.
            groups[0] == 0x2002 -> isPublicV4(bytes, 2)
            // Teredo hides an IPv4 address and is no longer in use.
            groups[0] == 0x2001 && groups[1] == 0 -> false
            // Only 2000::/3 is assigned for public use; this leaves out unique local, link-local and multicast.
            else -> groups[0] and 0xe000 == 0x2000
        }
    }
}
