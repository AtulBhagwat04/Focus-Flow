package com.focusflow.core.domain.safelist

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeListPolicyTest {

    @Test
    fun exactOwnPackages_areSafeListed_butPrefixLookalikesAreBlockedEligible() {
        assertTrue(SafeListPolicy.isSafeListed("com.focusflow.app"))
        assertTrue(SafeListPolicy.isSafeListed("com.focusflow.app.debug"))

        assertFalse(SafeListPolicy.isSafeListed("com.focusflow.evil"))
        assertFalse(SafeListPolicy.isSafeListed("com.focusflow.app.clone"))
        assertFalse(SafeListPolicy.isSafeListed("com.focusflow.tracker"))
        assertTrue(SafeListPolicy.canBeBlocked("com.focusflow.evil"))
    }

    @Test
    fun blankDialerLauncherSettingsAndUserEssentials_areAlwaysSafeListed() {
        assertTrue(SafeListPolicy.isSafeListed(""))
        assertTrue(SafeListPolicy.isSafeListed("   "))
        assertTrue(SafeListPolicy.isSafeListed("com.android.settings"))
        assertTrue(SafeListPolicy.isSafeListed("com.android.emergency"))
        assertTrue(SafeListPolicy.isSafeListed("com.custom.launcher", isDefaultLauncher = true))
        assertTrue(SafeListPolicy.isSafeListed("com.custom.dialer", isDefaultDialer = true))
        assertTrue(
            SafeListPolicy.isSafeListed(
                packageName = "com.work.authenticator",
                userEssentials = setOf("com.work.authenticator"),
            ),
        )
    }
}
