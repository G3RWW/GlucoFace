package com.g3rww.glucoface

import android.app.Application
import androidx.work.Configuration

/**
 * WorkManager is only needed for the optional Nightscout fallback, so it is initialised
 * on demand (see AndroidManifest) instead of on every process start. The process is woken
 * by every reading (~every 5 min), so skipping that init saves work each time.
 */
class GlucoFaceApp : Application(), Configuration.Provider {
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()
}
