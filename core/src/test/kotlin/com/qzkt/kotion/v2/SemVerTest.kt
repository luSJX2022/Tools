package com.qzkt.kotion.v2

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {

    @Test
    fun parsesFullVersion() {
        val v = KVersion.parse("1.2.3")
        assertEquals(1, v.major)
        assertEquals(2, v.minor)
        assertEquals(3, v.patch)
        assertEquals("1.2.3", v.toString())
    }

    @Test
    fun padsPartialVersion() {
        assertEquals("1.2.0", KVersion.parse("1.2").toString())
        assertEquals("3.0.0", KVersion.parse("v3").toString())
    }

    @Test
    fun rejectsInvalidVersion() {
        var failed = false
        try {
            KVersion.parse("not-a-version")
        } catch (e: IllegalArgumentException) {
            failed = true
        }
        assertTrue(failed)
    }

    @Test
    fun ordersBySemverPrecedence() {
        val ordered = listOf(
            "1.0.0-alpha", "1.0.0-alpha.1", "1.0.0-alpha.beta", "1.0.0-beta",
            "1.0.0-beta.2", "1.0.0-beta.11", "1.0.0-rc.1", "1.0.0", "1.0.1", "1.1.0", "2.0.0"
        )
        for (i in 0 until ordered.size - 1) {
            assertTrue(KVersion.parse(ordered[i]) < KVersion.parse(ordered[i + 1]))
        }
    }

    @Test
    fun matchesComparators() {
        assertTrue(KVersionRange.parse(">=1.0.0").matches(KVersion.parse("1.0.1")))
        assertFalse(KVersionRange.parse(">=1.0.0").matches(KVersion.parse("0.9.9")))
        assertTrue(KVersionRange.parse(">=1.0.0 <2.0.0").matches(KVersion.parse("1.5.0")))
        assertFalse(KVersionRange.parse(">=1.0.0 <2.0.0").matches(KVersion.parse("2.0.0")))
    }

    @Test
    fun matchesCaretAndTilde() {
        assertTrue(KVersionRange.parse("^1.2.3").matches(KVersion.parse("1.9.9")))
        assertFalse(KVersionRange.parse("^1.2.3").matches(KVersion.parse("2.0.0")))
        assertFalse(KVersionRange.parse("^0.2.3").matches(KVersion.parse("0.3.0")))
        assertTrue(KVersionRange.parse("~1.2.3").matches(KVersion.parse("1.2.9")))
        assertFalse(KVersionRange.parse("~1.2.3").matches(KVersion.parse("1.3.0")))
    }

    @Test
    fun matchesWildcardAndHyphen() {
        assertTrue(KVersionRange.parse("1.2.x").matches(KVersion.parse("1.2.7")))
        assertFalse(KVersionRange.parse("1.2.x").matches(KVersion.parse("1.3.0")))
        assertTrue(KVersionRange.parse("1.0.0 - 2.0.0").matches(KVersion.parse("1.5.0")))
        assertTrue(KVersionRange.parse("^1.0.0 || ^3.0.0").matches(KVersion.parse("3.2.0")))
    }

    @Test
    fun prereleaseNeedsExplicitMention() {
        assertFalse(KVersionRange.parse(">=1.0.0 <3.0.0").matches(KVersion.parse("2.0.0-alpha.1")))
        assertTrue(KVersionRange.parse(">=2.0.0-alpha.1 <3.0.0").matches(KVersion.parse("2.0.0-beta.1")))
    }
}
