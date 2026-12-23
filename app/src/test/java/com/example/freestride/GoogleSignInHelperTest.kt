package com.example.freestride

import com.example.freestride.auth.GoogleSignInHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleSignInHelperTest {

    @Test
    fun isConfiguredClientIdValidatesWebClientIdFormat() {
        assertFalse(GoogleSignInHelper.isConfiguredClientId(""))
        assertFalse(GoogleSignInHelper.isConfiguredClientId("   "))
        assertFalse(GoogleSignInHelper.isConfiguredClientId(GoogleSignInHelper.DEFAULT_GOOGLE_WEB_CLIENT_ID))
        assertFalse(GoogleSignInHelper.isConfiguredClientId("my-placeholder-id.apps.googleusercontent.com"))
        assertFalse(GoogleSignInHelper.isConfiguredClientId("1234567890-abcdef.example.com"))
        assertTrue(GoogleSignInHelper.isConfiguredClientId("123456789012-abc123def456.apps.googleusercontent.com"))
    }

    @Test
    fun isDeveloperConsoleErrorDetectsMisconfigurationMessages() {
        assertTrue(GoogleSignInHelper.isDeveloperConsoleError("[16] Developer console is not set up correctly."))
        assertTrue(GoogleSignInHelper.isDeveloperConsoleError("16: Account reauth failed / misconfigured"))
        assertFalse(GoogleSignInHelper.isDeveloperConsoleError("Network error while contacting server"))
        assertFalse(GoogleSignInHelper.isDeveloperConsoleError(null))
    }
}
