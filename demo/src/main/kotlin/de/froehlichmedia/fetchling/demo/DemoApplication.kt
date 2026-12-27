// SPDX-License-Identifier: Apache-2.0
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling.demo

import android.app.Application
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog

/** Starts the diagnostic log. It is always on here, as the demo is made for trying things out. */
class DemoApplication : Application()
{
    override fun onCreate()
    {
        super.onCreate()
        DiagnosticLog.start(this, true)
    }
}
