package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.video.AnnexB
import io.github.cuongnq93.vyu.protocol.video.FrameMapping
import io.github.cuongnq93.vyu.protocol.video.SpsReader
import io.github.cuongnq93.vyu.protocol.wire.ParameterSets
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class VideoTest {
    /** VPS, SPS and PPS from VyuHost --synthetic's software encoder at 1512×948: a coded 1512×952 with 2 rows cropped. */
    private val synthetic = Hex.decode(
        "0403001740010c01ffff216000000300b0000003000003007b3c090022420101216000000300b0000003000003007ba002f4803b9f79cf924489bf9713600800084401c0252f053240",
    )

    @Test fun theSyntheticHostsSizeComesFromItsSps() {
        val sets = ParameterSets.decode(synthetic)!!
        assertEquals(4, sets.nalUnitHeaderLength)
        assertEquals(listOf(32, 33, 34), sets.sets.map(SpsReader::nalType))
        assertEquals(SpsReader.Size(1512, 948), SpsReader.size(sets))
    }

    @Test fun emulationPreventionBytesAreTakenOut() {
        assertArrayEquals(byteArrayOf(0, 0, 1), SpsReader.unescape(byteArrayOf(9, 9, 0, 0, 3, 1), 2))
        assertArrayEquals(byteArrayOf(0, 0, 0, 0), SpsReader.unescape(byteArrayOf(0, 0, 3, 0, 0, 3), 0))
    }

    @Test fun noSpsOrABrokenOneHasNoSize() {
        val sets = ParameterSets.decode(synthetic)!!
        assertNull(SpsReader.size(ParameterSets(4, listOf(sets.sets[0], sets.sets[2]))))
        assertNull(SpsReader.size(sets.sets[1].copyOfRange(0, 8)))
    }

    @Test fun fourByteLengthsBecomeStartCodesInPlace() {
        val au = byteArrayOf(0, 0, 0, 2, 0x26, 1, 0, 0, 0, 1, 0x02, 9, 9)
        val c = AnnexB.convert(au, 11, 4)!!
        assertSame(au, c.bytes)
        assertEquals(11, c.length)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x26, 1, 0, 0, 0, 1, 0x02), au.copyOfRange(0, 11))
    }

    @Test fun twoByteLengthsAreCopied() {
        val c = AnnexB.convert(byteArrayOf(0, 2, 0x26, 1, 0, 1, 0x02), 7, 2)!!
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x26, 1, 0, 0, 0, 1, 0x02), c.bytes.copyOfRange(0, c.length))
    }

    @Test fun aLengthPastTheEndIsRefused() {
        assertNull(AnnexB.convert(byteArrayOf(0, 0, 0, 9, 1, 2), 6, 4))
        assertNull(AnnexB.convert(byteArrayOf(0, 0, 0, 1, 5, 0, 0), 7, 4))
    }

    @Test fun csdIsEachSetAfterAStartCode() =
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 1, 2, 0, 0, 0, 1, 3), AnnexB.csd(ParameterSets(4, listOf(byteArrayOf(1, 2), byteArrayOf(3)))))

    private fun assertRect(expected: FrameMapping.Rect, actual: FrameMapping.Rect?) {
        actual!!
        assertEquals(expected.left, actual.left, 0.01f)
        assertEquals(expected.top, actual.top, 0.01f)
        assertEquals(expected.width, actual.width, 0.01f)
        assertEquals(expected.height, actual.height, 0.01f)
    }

    @Test fun aWidePictureInATallViewHasBarsAboveAndBelow() =
        assertRect(FrameMapping.Rect(0f, 275f, 400f, 250f), FrameMapping.fit(400f, 800f, 1600, 1000))

    @Test fun aTallPictureInAWideViewHasBarsBeside() =
        assertRect(FrameMapping.Rect(300f, 0f, 400f, 800f), FrameMapping.fit(1000f, 800f, 500, 1000))

    @Test fun noSizeNoPicture() {
        assertNull(FrameMapping.fit(0f, 800f, 1600, 1000))
        assertNull(FrameMapping.fit(400f, 800f, 0, 1000))
    }

    @Test fun pointsMapToFractionsOfTheFrame() {
        val r = FrameMapping.Rect(0f, 275f, 400f, 250f)
        assertEquals(FrameMapping.Fraction(0.5, 0.5), FrameMapping.toFrame(200f, 400f, r, clamp = false))
        assertNull(FrameMapping.toFrame(200f, 100f, r, clamp = false))
        assertEquals(FrameMapping.Fraction(0.5, 0.0), FrameMapping.toFrame(200f, 100f, r, clamp = true))
        assertEquals(FrameMapping.Fraction(1.0, 1.0), FrameMapping.toFrame(500f, 900f, r, clamp = true))
    }
}
