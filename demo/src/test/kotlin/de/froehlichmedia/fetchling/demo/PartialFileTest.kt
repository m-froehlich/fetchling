// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.demo

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PartialFileTest
{
    @get:Rule
    val folder = TemporaryFolder()
    
    private lateinit var file: File
    
    @Before
    fun create()
    {
        file = File(folder.root, "partial")
        file.writeText("abc")
    }
    
    private fun append(text: String, offset: Long) = PartialFile(file).append(ByteArrayInputStream(text.toByteArray()), offset) {}
    
    @Test
    fun resumesAtTheEnd()
    {
        assertEquals(2L, append("de", 3))
        assertEquals("abcde", file.readText())
    }
    
    @Test
    fun startsAgainAtZero()
    {
        assertEquals(2L, append("xy", 0))
        assertEquals("xy", file.readText())
    }
    
    @Test
    fun refusesAnyOtherOffset()
    {
        assertThrows(IOException::class.java) { append("de", 2) }
        assertThrows(IOException::class.java) { append("de", 4) }
        assertEquals("abc", file.readText())
    }
    
    @Test
    fun writesNothingAfterStopping()
    {
        val partial = PartialFile(file)
        partial.stop()
        assertThrows(IOException::class.java) { partial.append(ByteArrayInputStream(byteArrayOf(1)), 3) {} }
        assertEquals("abc", file.readText())
    }
    
    @Test
    fun calculatesTheChecksum()
    {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", PartialFile(file).sha256())
    }
}
