package io.github.seijikohara.femto.data.location

import android.location.Location
import android.location.LocationManager
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class CaptureFixTest {
    @Test
    fun `recent accurate GPS fix can be captured`() {
        assertTrue(isFreshCaptureFix(fix(), NOW_NANOS))
    }

    @Test
    fun `stale future missing accuracy network and imprecise fixes cannot be captured`() {
        listOf(
            fix().apply { elapsedRealtimeNanos = NOW_NANOS - 11_000_000_000 },
            fix().apply { elapsedRealtimeNanos = NOW_NANOS + 1 },
            fix().apply { elapsedRealtimeNanos = 0 },
            fix().apply { removeAccuracy() },
            fix().apply { accuracy = 0f },
            fix().apply {
                latitude = 0.0
                longitude = 0.0
            },
            fix().apply { accuracy = 101f },
            fix().apply { accuracy = Float.NaN },
            fix().apply { provider = LocationManager.NETWORK_PROVIDER },
        ).forEach { assertFalse(isFreshCaptureFix(it, NOW_NANOS)) }
    }

    private fun fix() =
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = 18.8
            longitude = 99.0
            elapsedRealtimeNanos = NOW_NANOS - 1_000_000_000
            accuracy = 12f
        }

    companion object {
        private const val NOW_NANOS = 60_000_000_000L
    }
}
