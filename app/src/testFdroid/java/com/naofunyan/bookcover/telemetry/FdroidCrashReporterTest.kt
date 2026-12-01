package com.naofunyan.bookcover.telemetry

import com.naofunyan.bookcover.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FdroidCrashReporterTest {

    @Test
    fun `fdroid flavor disables crash reporting and strips sentry dsn`() {
        assertEquals("fdroid", BuildConfig.FLAVOR_DISTRIBUTION)
        assertFalse("F-Droid flavor must not support Sentry crash reporting", CrashReporter.isSupported)
        assertEquals("F-Droid flavor must always have an empty SENTRY_DSN", "", BuildConfig.SENTRY_DSN)
    }
}
