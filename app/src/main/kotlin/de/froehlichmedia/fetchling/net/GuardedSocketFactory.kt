// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.net

import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory

/** The connection would have gone to an address that is not allowed. */
class BlockedAddressException(address: SocketAddress?) : IOException("blocked address: $address")

/**
 * Creates sockets that check the address at the moment of connecting. No name lookup lies between the check and the connection,
 * so a changing DNS answer cannot get around it.
 *
 * @param allowed decides about an address
 */
class GuardedSocketFactory(private val allowed: (InetAddress) -> Boolean) : SocketFactory()
{
    private inner class GuardedSocket : Socket()
    {
        override fun connect(endpoint: SocketAddress?) = connect(endpoint, 0)
        
        override fun connect(endpoint: SocketAddress?, timeout: Int)
        {
            val address = (endpoint as? InetSocketAddress)?.address
            if (address == null || !allowed(address))
            {
                throw BlockedAddressException(endpoint)
            }
            super.connect(endpoint, timeout)
        }
    }
    
    override fun createSocket(): Socket = GuardedSocket()
    
    override fun createSocket(host: String?, port: Int): Socket =
        createSocket().apply { connect(InetSocketAddress(host, port)) }
    
    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        createSocket().apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port))
        }
    
    override fun createSocket(host: InetAddress?, port: Int): Socket =
        createSocket().apply { connect(InetSocketAddress(host, port)) }
    
    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        createSocket().apply {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port))
        }
}
