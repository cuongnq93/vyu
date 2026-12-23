package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.policy.OpenDoorKeys
import io.github.cuongnq93.vyu.protocol.policy.OpenDoorKeys.Door
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class OpenDoorKeysTest {
    private val a = ByteArray(32) { 1 }
    private val b = ByteArray(32) { 2 }
    private val saved = ByteArray(32) { 3 }

    @Test fun theDoorFollowsWhatTheDialIs() {
        assertEquals(Door.SAVED, OpenDoorKeys.door(saved = true, byKey = false))
        // A key-set dial before its key named a Mac, whatever else it carries: it asks when the pin refuses.
        assertEquals(Door.BY_KEY, OpenDoorKeys.door(saved = true, byKey = true))
        assertEquals(Door.BY_KEY, OpenDoorKeys.door(saved = false, byKey = true))
        assertEquals(Door.OPEN, OpenDoorKeys.door(saved = false, byKey = false))
    }

    @Test fun anOpenSessionKeepsTheKeyItSaw() {
        val keys = OpenDoorKeys()
        val kept = keys.sessionUp(Door.OPEN, null, "Studio", a)
        assertArrayEquals(a, kept)
        assertArrayEquals(a, keys.last("Studio"))
        // The reconnect dials pinned to it.
        assertArrayEquals(a, keys.redial(Door.OPEN, kept, "Studio"))
    }

    @Test fun anOpenSessionAlreadyPinnedKeepsItsPin() {
        val keys = OpenDoorKeys()
        // Null: the target keeps the pin it has, judged by content, not by which array it is.
        assertNull(keys.sessionUp(Door.OPEN, a, "Studio", a))
        assertNull(keys.sessionUp(Door.OPEN, a.copyOf(), "Studio", a.copyOf()))
        assertArrayEquals(a, keys.last("Studio"))
    }

    @Test fun aSavedMacsPinIsUnchanged() {
        val keys = OpenDoorKeys()
        assertNull(keys.sessionUp(Door.SAVED, saved, "Studio", saved))
        assertNull(keys.sessionUp(Door.SAVED, saved, "Studio", saved.copyOf()))
        assertSame(saved, keys.redial(Door.SAVED, saved, "Studio"))
        // Nothing is remembered for a saved Mac: an open door under its name later still takes any key on a tap.
        assertNull(keys.last("Studio"))
    }

    @Test fun aKeySetDialIsUnchanged() {
        val keys = OpenDoorKeys()
        // A typed address's dial has no pin of its own (PinSet gives the keys); a key that answers names a saved Mac.
        assertNull(keys.sessionUp(Door.BY_KEY, null, null, a))
        assertNull(keys.redial(Door.BY_KEY, null, null))
        keys.sessionUp(Door.OPEN, null, "Studio", b)
        assertNull(keys.redial(Door.BY_KEY, null, "Studio"))
    }

    @Test fun aRedialWhoseSessionSawNoKeyTakesTheLastKeySeenUnderItsName() {
        val keys = OpenDoorKeys()
        keys.sessionUp(Door.OPEN, null, "Studio", a)
        assertArrayEquals(a, keys.redial(Door.OPEN, null, "Studio"))
        // Another name has seen no key: no pin to give (a tap's dial takes any key, as before).
        assertNull(keys.redial(Door.OPEN, null, "Office"))
        assertNull(keys.redial(Door.OPEN, null, null))
    }

    @Test fun theLatestSessionUnderANameIsTheKeyKept() {
        val keys = OpenDoorKeys()
        keys.sessionUp(Door.OPEN, null, "Studio", a)
        // A tap took any key, and another key answered: that session's key is the one its reconnect pins.
        assertArrayEquals(b, keys.sessionUp(Door.OPEN, null, "Studio", b))
        assertArrayEquals(b, keys.last("Studio"))
        // Its reconnect, pinned to b, comes up with b: nothing to change, b still the name's.
        assertNull(keys.sessionUp(Door.OPEN, b.copyOf(), "Studio", b.copyOf()))
        assertArrayEquals(b, keys.last("Studio"))
        assertArrayEquals(b, keys.redial(Door.OPEN, null, "Studio"))
    }

    @Test fun theTargetsOwnPinWinsOverTheName() {
        val keys = OpenDoorKeys()
        keys.sessionUp(Door.OPEN, null, "Studio", b)
        assertArrayEquals(a, keys.redial(Door.OPEN, a, "Studio"))
    }

    @Test fun anEmptyFingerprintChangesNothing() {
        val keys = OpenDoorKeys()
        assertNull(keys.sessionUp(Door.OPEN, null, "Studio", ByteArray(0)))
        assertNull(keys.last("Studio"))
    }

    @Test fun whatItGivesBackIsACopy() {
        val keys = OpenDoorKeys()
        val seen = a.copyOf()
        val kept = keys.sessionUp(Door.OPEN, null, "Studio", seen)!!
        seen[0] = 9
        kept[1] = 9
        keys.redial(Door.OPEN, null, "Studio")!![2] = 9
        assertArrayEquals(a, keys.last("Studio"))
    }

    /**
     * No automatic redial is ever unpinned once a session under its name saw a key: random lives of
     * taps (any key), sessions that came up or not, and redials, the target carried as StreamClient
     * carries it (the session's kept pin, else the tap's null).
     */
    @Test fun noRedialIsUnpinnedAfterASessionSawAKey() {
        val names = listOf("Studio", "Office", "Studio (2)")
        val fingerprints = listOf(a, b, ByteArray(32) { 7 })
        repeat(2_000) { seed ->
            val r = Random(seed)
            val keys = OpenDoorKeys()
            val sawAKey = HashSet<String>()
            // The target of each name's last dial, as Live.target carries it.
            val targetPin = HashMap<String, ByteArray?>()
            repeat(40) {
                val name = names[r.nextInt(names.size)]
                when (r.nextInt(3)) {
                    // A tap: any key.
                    0 -> targetPin[name] = null
                    // The last dial's session comes up with some key: the pin it keeps, if it had none.
                    1 -> if (name in targetPin) {
                        val pin = targetPin[name]
                        val answered = pin?.copyOf() ?: fingerprints[r.nextInt(fingerprints.size)]
                        targetPin[name] = keys.sessionUp(Door.OPEN, pin, name, answered) ?: pin
                        sawAKey.add(name)
                    }
                    // An automatic redial of that name's target.
                    else -> if (name in targetPin) {
                        val pin = keys.redial(Door.OPEN, targetPin[name], name)
                        if (name in sawAKey && pin == null) fail("seed $seed: a redial of $name went out unpinned after a session saw a key")
                        if (name in sawAKey) assertNotNull(pin)
                        targetPin[name] = pin
                    }
                }
            }
        }
    }

    @Test fun whatFollowsWhenThePinRefusesTheKey() {
        assertEquals(OpenDoorKeys.PinRefused.ASK, OpenDoorKeys.pinRefused(Door.BY_KEY))
        assertEquals(OpenDoorKeys.PinRefused.OTHER_KEY, OpenDoorKeys.pinRefused(Door.OPEN))
        assertEquals(OpenDoorKeys.PinRefused.NOT_THAT_MAC, OpenDoorKeys.pinRefused(Door.SAVED))
        // As StreamClient's targets come to it: a tap on an Open row, a typed address, a saved Mac.
        assertEquals(OpenDoorKeys.PinRefused.OTHER_KEY, OpenDoorKeys.pinRefused(OpenDoorKeys.door(saved = false, byKey = false)))
        assertEquals(OpenDoorKeys.PinRefused.ASK, OpenDoorKeys.pinRefused(OpenDoorKeys.door(saved = false, byKey = true)))
        assertEquals(OpenDoorKeys.PinRefused.NOT_THAT_MAC, OpenDoorKeys.pinRefused(OpenDoorKeys.door(saved = true, byKey = false)))
    }
}
