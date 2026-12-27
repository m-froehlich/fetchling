// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (C) 2026 Froehlich Media

package de.froehlichmedia.fetchling

import android.app.Application
import de.froehlichmedia.fetchling.diagnostics.DiagnosticLog

/** Starts the diagnostic log, which is off until the user switches it on. */
class FetchlingApplication : Application()
{
    override fun onCreate()
    {
        super.onCreate()
        DiagnosticLog.start(this, false)
    }
}
