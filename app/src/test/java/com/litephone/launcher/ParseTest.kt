package com.litephone.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ParseTest {
    @Test fun timerMinutesByDefault() = assertEquals(600 to "10 min", Parse.timer("timer 10"))
    @Test fun timerSeconds() = assertEquals(90 to "90 sec", Parse.timer("timer 90s"))
    @Test fun timerHours() = assertEquals(3600 to "1 h", Parse.timer("timer 1 hr"))
    @Test fun timerRejectsZeroAndJunk() {
        assertNull(Parse.timer("timer 0"))
        assertNull(Parse.timer("timer ten"))
        assertNull(Parse.timer("timer 5 days"))
    }

    @Test fun alarm24h() = assertEquals(Triple(19, 45, "7:45 PM"), Parse.alarm("alarm 19:45"))
    @Test fun alarmAm() = assertEquals(Triple(7, 0, "7:00 AM"), Parse.alarm("alarm 7am"))
    @Test fun alarmNoonAndMidnight() {
        assertEquals(Triple(12, 30, "12:30 PM"), Parse.alarm("alarm 12:30pm"))
        assertEquals(Triple(0, 0, "12:00 AM"), Parse.alarm("alarm 12am"))
    }
    @Test fun alarmRejectsBadTimes() {
        assertNull(Parse.alarm("alarm 25:00"))
        assertNull(Parse.alarm("alarm 7:75"))
        assertNull(Parse.alarm("alarm 13pm"))
    }

    @Test fun assetExact() {
        assertTrue(Parse.assetMatches("LitePhone.apk", "LitePhone.apk"))
        assertFalse(Parse.assetMatches("LitePhone2.apk", "LitePhone.apk"))
    }
    @Test fun assetWildcard() {
        assertTrue(Parse.assetMatches("StatReview-v1.0.0.apk", "StatReview-*.apk"))
        assertFalse(Parse.assetMatches("StatReview-v1.0.0.apk.sha256", "StatReview-*.apk"))
        // Dots in the pattern are literal, not regex wildcards.
        assertFalse(Parse.assetMatches("StatReview-v1Xapk", "StatReview-*.apk"))
    }
}
