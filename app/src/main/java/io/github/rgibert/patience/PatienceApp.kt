package io.github.rgibert.patience

import android.app.Application
import io.github.rgibert.patience.telemetry.Telemetry
import io.github.rgibert.patience.ui.Settings

class PatienceApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Telemetry.init(this, enabledByUser = Settings(this).telemetryEnabled)
    }
}
