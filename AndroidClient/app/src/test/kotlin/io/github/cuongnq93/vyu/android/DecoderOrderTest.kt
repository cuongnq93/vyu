package io.github.cuongnq93.vyu.android

import io.github.cuongnq93.vyu.android.video.DecoderOrder
import io.github.cuongnq93.vyu.android.video.DecoderOrder.Decoder
import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderOrderTest {
    private val software = Decoder("c2.android.hevc.decoder", hardware = false, takesFormat = false)
    private val qcom = Decoder("OMX.qcom.video.decoder.hevc", hardware = true, takesFormat = false)

    @Test
    fun aHardwareDecoderOverItsListedLimitComesBeforeSoftwareThatAlsoRefuses() {
        // The Nokia 5.4 with 1800x1168: neither lists the size; the software one is listed first.
        assertEquals(listOf(qcom, software), DecoderOrder.rank(listOf(software, qcom)))
    }

    @Test
    fun decodersThatTakeTheSizeComeFirstHardwareBeforeSoftware() {
        val qcomTakes = qcom.copy(takesFormat = true)
        val softwareTakes = software.copy(takesFormat = true)
        val other = Decoder("c2.vendor.hevc.decoder", hardware = true, takesFormat = false)
        assertEquals(
            listOf(qcomTakes, softwareTakes, other),
            DecoderOrder.rank(listOf(other, softwareTakes, qcomTakes)),
        )
    }

    @Test
    fun theListsOwnOrderIsKeptWithinAGroup() {
        val a = Decoder("a", hardware = true, takesFormat = true)
        val b = Decoder("b", hardware = true, takesFormat = true)
        assertEquals(listOf(b, a), DecoderOrder.rank(listOf(b, a)))
    }

    @Test
    fun noDecodersGiveNone() {
        assertEquals(emptyList<Decoder>(), DecoderOrder.rank(emptyList()))
    }
}
