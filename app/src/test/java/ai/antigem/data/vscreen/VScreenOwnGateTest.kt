package ai.antigem.data.vscreen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dev-only self-view gate: ai.antidev may go on the virtual screen only when the user switch is ON.
 *  The release package (ai.antigem) and everything else stay blocked in all cases. */
class VScreenOwnGateTest {

    @Test
    fun devPackageAllowedWhenSwitchOn() {
        assertTrue(VScreen.ownAllowedOnVirtual("ai.antidev", prefOn = true))
    }

    @Test
    fun devPackageBlockedWhenSwitchOff() {
        assertFalse(VScreen.ownAllowedOnVirtual("ai.antidev", prefOn = false))
    }

    @Test
    fun releasePackageNeverAllowed() {
        assertFalse(VScreen.ownAllowedOnVirtual("ai.antigem", prefOn = true))
        assertFalse(VScreen.ownAllowedOnVirtual("ai.antigem", prefOn = false))
    }

    @Test
    fun otherAndNullPackagesNeverAllowed() {
        assertFalse(VScreen.ownAllowedOnVirtual("com.google.android.gm", prefOn = true))
        assertFalse(VScreen.ownAllowedOnVirtual(null, prefOn = true))
        assertFalse(VScreen.ownAllowedOnVirtual("", prefOn = true))
    }

    @Test
    fun ownPackageDetectionCoversBothFlavors() {
        assertTrue(VScreen.isOwnPackage("ai.antidev"))
        assertTrue(VScreen.isOwnPackage("ai.antigem"))
        assertFalse(VScreen.isOwnPackage("com.google.android.gm"))
        assertFalse(VScreen.isOwnPackage(null))
    }
}
