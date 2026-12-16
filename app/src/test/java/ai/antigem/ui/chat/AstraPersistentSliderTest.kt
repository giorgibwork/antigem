package ai.antigem.ui.chat

import ai.antigem.data.intake.OmegaPersistentContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AstraPersistentSliderTest {

    @Test
    fun starfieldIsDeterministicAndBounded() {
        val a = AstraStarfield.generate(count = 44)
        val b = AstraStarfield.generate(count = 44)
        assertEquals(44, a.size)
        assertEquals(a, b)
        for (t in listOf(0f, 1.5f, 12.34f, 999.9f)) {
            for (star in a) {
                val x = AstraStarfield.starX(star, t)
                val y = AstraStarfield.starY(star, t)
                val alpha = AstraStarfield.starAlpha(star, t)
                assertTrue("x out of [0,1): $x", x in 0f..1f)
                assertTrue("y out of [0.1,0.9]: $y", y in 0.10f..0.90f)
                assertTrue("alpha out of [0.2,1.0]: $alpha", alpha in 0.20f..1.0f)
            }
        }
    }

    @Test
    fun presetFractionRoundTripsCleanly() {
        val presets = OmegaPersistentContract.DURATION_PRESETS_MIN
        assertTrue(presets.size >= 2)
        assertEquals(0f, AstraStarfield.fractionForPreset(presets.first(), presets), 1e-4f)
        assertEquals(1f, AstraStarfield.fractionForPreset(presets.last(), presets), 1e-4f)
        for (minutes in presets) {
            val frac = AstraStarfield.fractionForPreset(minutes, presets)
            assertEquals(minutes, AstraStarfield.presetForFraction(frac, presets))
        }
        assertEquals(presets.first(), AstraStarfield.presetForFraction(-0.5f, presets))
        assertEquals(presets.last(), AstraStarfield.presetForFraction(1.5f, presets))
    }
}
