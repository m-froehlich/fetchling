// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeartbeatTest
{
    @Test
    fun tellsFreezingFromSleeping()
    {
        assertNull(Heartbeat.describe(2000, 2000))
        assertNull(Heartbeat.describe(4500, 4500))
        assertEquals("process frozen for 60 s", Heartbeat.describe(62_000, 62_000))
        assertEquals("device slept 60 s", Heartbeat.describe(62_000, 2000))
        assertEquals("device slept 100 s, process frozen for 20 s", Heartbeat.describe(122_000, 22_000))
    }
}
