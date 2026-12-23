package io.github.cuongnq93.vyu.android

import io.github.cuongnq93.vyu.android.session.AddMacUi
import io.github.cuongnq93.vyu.android.ui.addMacActionEnabled
import io.github.cuongnq93.vyu.android.ui.addMacActionLabel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AddMacActionTest {
    @Test fun connectWithNothingToPairWith() = assertEquals(R.string.connect, addMacActionLabel(link = false, secretTyped = false))
    @Test fun pairAndConnectWithAPasswordOrACode() = assertEquals(R.string.pair_and_connect, addMacActionLabel(link = false, secretTyped = true))
    @Test fun pairAndConnectWithALink() = assertEquals(R.string.pair_and_connect, addMacActionLabel(link = true, secretTyped = false))

    @Test fun onWithAnAddressWhileEditing() = assertTrue(addMacActionEnabled(true, AddMacUi.Step.EDITING, waiting = false))
    @Test fun offWithNoAddress() = assertFalse(addMacActionEnabled(false, AddMacUi.Step.EDITING, waiting = false))
    @Test fun offWhileChecking() = assertFalse(addMacActionEnabled(true, AddMacUi.Step.CHECKING, waiting = false))
    @Test fun offUntilAPausesWaitEnds() = assertFalse(addMacActionEnabled(true, AddMacUi.Step.EDITING, waiting = true))
}
