// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.bridge

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructPollfd
import java.io.IOException
import java.io.OutputStream

/**
 * Writes to a pipe without getting stuck when the client does not read: an ordinary write would block until it does, and even
 * cancelling would not end it.
 *
 * @param pipe the write end
 * @param cancelled whether to give up
 */
class PipeOutput(private val pipe: ParcelFileDescriptor, private val cancelled: () -> Boolean) : OutputStream()
{
    override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
    
    override fun write(b: ByteArray, off: Int, len: Int)
    {
        var position = off
        while (position < off + len)
        {
            try
            {
                awaitSpace()
                position += Os.write(pipe.fileDescriptor, b, position, minOf(off + len - position, SAFE_SIZE))
            }
            catch (e: ErrnoException)
            {
                if (e.errno != OsConstants.EINTR)
                {
                    throw IOException(e)
                }
            }
        }
    }
    
    private fun awaitSpace()
    {
        val poll = StructPollfd().apply {
            fd = pipe.fileDescriptor
            events = OsConstants.POLLOUT.toShort()
        }
        do
        {
            if (cancelled())
            {
                throw IOException("cancelled")
            }
        }
        while (Os.poll(arrayOf(poll), POLL_MILLIS) == 0)
    }
    
    override fun close() = pipe.close()
    
    private companion object
    {
        /** PIPE_BUF: a pipe that is ready takes at least this much without blocking. */
        const val SAFE_SIZE = 4096
        const val POLL_MILLIS = 250
    }
}
