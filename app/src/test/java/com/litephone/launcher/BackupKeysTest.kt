package com.litephone.launcher

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupKeysTest {
    @Test fun secretsAreNeverBackedUp() {
        for (k in listOf("pin_hash", "pin_salt", "github_token", "canvas_token", "armed", "wx_cache")) {
            assertFalse(k, BackupActivity.isSafe(k) || BackupActivity.isAdmin(k))
        }
    }

    @Test fun lookIsSafeAllowedListNeedsPasscode() {
        assertTrue(BackupActivity.isSafe("look_accent"))
        assertTrue(BackupActivity.isSafe("category:com.spotify.music"))
        assertFalse(BackupActivity.isSafe("allowed"))
        assertTrue(BackupActivity.isAdmin("allowed"))
    }
}
