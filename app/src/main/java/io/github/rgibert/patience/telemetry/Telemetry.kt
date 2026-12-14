package io.github.rgibert.patience.telemetry

import android.app.Application
import io.github.rgibert.patience.BuildConfig
import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.SentryLevel
import io.sentry.SpanStatus
import io.sentry.android.core.SentryAndroid

/**
 * Sentry error + performance monitoring.
 *
 * It is active only when the build has a DSN (`-Psentry.dsn=...` or `SENTRY_DSN`) **and** the
 * player hasn't switched it off in Settings. When inactive every call here is a cheap no-op,
 * because the Sentry static API does nothing until initialised.
 */
object Telemetry {
    val available: Boolean get() = BuildConfig.SENTRY_DSN.isNotBlank()

    var active: Boolean = false
        private set

    fun init(app: Application, enabledByUser: Boolean) {
        if (!available || !enabledByUser) return
        SentryAndroid.init(app) { options ->
            options.dsn = BuildConfig.SENTRY_DSN
            options.release = "${BuildConfig.APPLICATION_ID}@${BuildConfig.VERSION_NAME}+${BuildConfig.VERSION_CODE}"
            options.environment = if (BuildConfig.DEBUG) "debug" else "production"
            options.isSendDefaultPii = false
            // Performance monitoring.
            options.tracesSampleRate = BuildConfig.SENTRY_TRACES_SAMPLE_RATE
            options.isEnableUserInteractionTracing = true
            options.isEnableUserInteractionBreadcrumbs = true
            options.isEnableActivityLifecycleTracingAutoFinish = true
        }
        active = true
    }

    /** Turns Sentry off for the rest of this process (the setting persists for next launch). */
    fun shutdown() {
        if (active) {
            Sentry.close()
            active = false
        }
    }

    fun breadcrumb(message: String, data: Map<String, Any> = emptyMap()) {
        if (!active) return
        val crumb = Breadcrumb().apply {
            category = "game"
            this.message = message
            level = SentryLevel.INFO
            data.forEach { (k, v) -> setData(k, v) }
        }
        Sentry.addBreadcrumb(crumb)
    }

    /** Runs [block] inside a Sentry performance transaction. */
    inline fun <T> trace(name: String, operation: String, block: () -> T): T {
        if (!active) return block()
        val tx = Sentry.startTransaction(name, operation)
        try {
            return block().also { tx.status = SpanStatus.OK }
        } catch (t: Throwable) {
            tx.throwable = t
            tx.status = SpanStatus.INTERNAL_ERROR
            throw t
        } finally {
            tx.finish()
        }
    }
}
