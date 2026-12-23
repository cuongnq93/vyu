package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.pairing.PairingEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingEntryTest {
    @Test fun appendTakesDigitsOnly() {
        assertEquals("4", PairingEntry.append("", '4'))
        assertEquals("", PairingEntry.append("", 'x'))
        assertEquals("12", PairingEntry.append("1", '2'))
    }

    @Test fun appendStopsAtTwelve() {
        val full = "482913557208"
        assertEquals(full, PairingEntry.append(full, '9'))
        assertEquals(full, PairingEntry.append(full.dropLast(1), '8'))
    }

    @Test fun deleteOnEmptyStaysEmpty() {
        assertEquals("", PairingEntry.delete(""))
        assertEquals("48", PairingEntry.delete("482"))
    }

    @Test fun sanitizeKeepsDigitsAndCaps() {
        assertEquals("4829135", PairingEntry.sanitize("4829 135"))
        assertEquals("482913557208", PairingEntry.sanitize("4829 1355 7208 99"))
    }

    @Test fun remainingAndComplete() {
        assertEquals(12, PairingEntry.remaining(""))
        assertEquals(7, PairingEntry.remaining("48291"))
        assertEquals(0, PairingEntry.remaining("482913557208"))
        assertFalse(PairingEntry.complete("48291"))
        assertTrue(PairingEntry.complete("482913557208"))
    }

    @Test fun groupedLengthCountsSpaces() {
        assertEquals(0, PairingEntry.groupedLength(0))
        assertEquals(4, PairingEntry.groupedLength(4))
        assertEquals(6, PairingEntry.groupedLength(5))
        assertEquals(14, PairingEntry.groupedLength(12))
    }

    @Test fun restShowsTheUntypedTemplate() {
        assertEquals("0000 0000 0000", PairingEntry.rest(""))
        assertEquals("000 0000", PairingEntry.rest("48291"))
        assertEquals(" 0000 0000", PairingEntry.rest("4829"))
        assertEquals("", PairingEntry.rest("482913557208"))
    }
}
