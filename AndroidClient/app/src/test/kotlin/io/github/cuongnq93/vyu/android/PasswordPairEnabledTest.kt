package io.github.cuongnq93.vyu.android

import io.github.cuongnq93.vyu.android.session.PairingUi
import io.github.cuongnq93.vyu.android.ui.passwordPairEnabled
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordPairEnabledTest {
    private val pw = PairingUi.Step.PASSWORD

    @Test fun onWithTextOnThePasswordStep() { assertTrue(passwordPairEnabled(true, pw, null, 0)) }
    @Test fun offWithNothingTyped() { assertFalse(passwordPairEnabled(false, pw, null, 0)) }
    @Test fun offWhileChecking() { assertFalse(passwordPairEnabled(true, PairingUi.Step.CHECKING_PASSWORD, null, 0)) }
    @Test fun offOnTheCodeSteps() { assertFalse(passwordPairEnabled(true, PairingUi.Step.CODE, null, 0)) }
    @Test fun offUntilTheWaitEnds() {
        assertFalse(passwordPairEnabled(true, pw, 5_000, 4_999))
        assertTrue(passwordPairEnabled(true, pw, 5_000, 5_000))
    }
}
