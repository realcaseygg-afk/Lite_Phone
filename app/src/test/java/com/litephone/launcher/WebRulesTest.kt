package com.litephone.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebRulesTest {
    @Test fun hostFromAddressBar() {
        assertEquals("instagram.com", WebRules.hostOf("https://www.instagram.com/reels/abc"))
        assertEquals("m.facebook.com", WebRules.hostOf("m.facebook.com/home.php"))
        assertEquals("youtube.com", WebRules.hostOf("youtube.com"))
        assertEquals("print02.its.uidaho.edu", WebRules.hostOf("print02.its.uidaho.edu:9192/mr/691"))
    }

    @Test fun searchesAreNotSites() {
        assertNull(WebRules.hostOf("cute cat videos"))
        assertNull(WebRules.hostOf("Search or type URL"))
        assertNull(WebRules.hostOf(""))
    }

    @Test fun youtubeHosts() {
        assertTrue(WebRules.isYoutubeHost("m.youtube.com"))
        assertTrue(WebRules.isYoutubeHost("youtu.be"))
        assertFalse(WebRules.isYoutubeHost("notyoutube.com"))
    }
}
