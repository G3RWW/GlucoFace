package com.g3rww.glucoface.shared

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {
    @Test fun newerMinor() = assertTrue(AppVersion.isNewer("v2.5", "2.4"))
    @Test fun numericNotAlphabetic() = assertTrue(AppVersion.isNewer("2.10", "2.9"))
    @Test fun sameIsNotNewer() = assertFalse(AppVersion.isNewer("v2.4", "2.4"))
    @Test fun olderIsNotNewer() = assertFalse(AppVersion.isNewer("2.3", "2.4"))
    @Test fun extraPart() = assertTrue(AppVersion.isNewer("2.4.1", "2.4"))
    @Test fun trailingZeroEqual() = assertFalse(AppVersion.isNewer("2.4.0", "2.4"))
    @Test fun suffixIgnored() = assertFalse(AppVersion.isNewer("2.4-debug", "2.4"))
}
