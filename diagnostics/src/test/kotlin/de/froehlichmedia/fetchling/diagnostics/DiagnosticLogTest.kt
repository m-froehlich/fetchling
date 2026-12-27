// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DiagnosticLogTest
{
    private fun start(enabled: Boolean) = DiagnosticLog.start(RuntimeEnvironment.getApplication(), enabled)
    
    @Test
    fun recordsNothingUntilSwitchedOnAndForgetsWhenSwitchedOff()
    {
        start(false)
        DiagnosticLog.record("before")
        DiagnosticLog.enabled = true
        DiagnosticLog.record("failed", IllegalStateException("outer", RuntimeException("inner")))
        assertFalse("before" in DiagnosticLog.text())
        assertTrue("failed <- java.lang.IllegalStateException: outer <- java.lang.RuntimeException: inner\n" in DiagnosticLog.text())
        DiagnosticLog.enabled = false
        assertFalse("failed" in DiagnosticLog.text())
    }
    
    @Test
    fun keepsTheNewestLinesWithinTheLimit()
    {
        start(true)
        repeat(5000) { DiagnosticLog.record("line $it " + "x".repeat(50)) }
        val lines = DiagnosticLog.text().lines().filter { "line " in it }
        assertTrue(DiagnosticLog.text().length < DiagnosticLog.MAX_BYTES + 1000)
        assertTrue(lines.last().contains("line 4999 "))
        assertEquals(lines.size, lines.count { it.endsWith("xxx") && it[2] == ':' })
    }
}
