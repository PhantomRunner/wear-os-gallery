package com.pixelwatchgallery.shared

import org.junit.Assert.*
import org.junit.Test

class PinchDensityTest {
    @Test fun onlyADeliberatePinchChangesDensity() {
        assertEquals(0, densityStep(1f))
        assertEquals(0, densityStep(1.2f))
        assertEquals(0, densityStep(0.85f))
        assertEquals(-1, densityStep(PINCH_STEP))
        assertEquals(1, densityStep(1f / PINCH_STEP))
        assertEquals(0, densityStep(Float.NaN))
        assertEquals(0, densityStep(0f))
    }

    @Test fun stepsStopAtBothEnds() {
        val columns = { level: Int -> level + 1 }
        assertEquals(1, nextDensity(0, 1, 3, columns))
        assertNull(nextDensity(2, 1, 3, columns))
        assertNull(nextDensity(0, -1, 3, columns))
        assertNull(nextDensity(1, 0, 3, columns))
    }

    @Test fun levelsThatLookTheSameAreSkipped() {
        val columns = { level: Int -> listOf(1, 1, 2)[level] }
        assertEquals(2, nextDensity(0, 1, 3, columns))
        assertNull(nextDensity(1, -1, 3, columns))
    }
}
