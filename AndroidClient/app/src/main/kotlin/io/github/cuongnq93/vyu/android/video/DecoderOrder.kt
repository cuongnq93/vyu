package io.github.cuongnq93.vyu.android.video

/**
 * The order HevcDecoder tries decoders in for one picture size. A vendor's listed limit can be
 * below what its decoder does (the Nokia 5.4's Qualcomm decoder lists 1920x1088, and a Mac's
 * Desktop at Standard is 1800x1168, 1% more blocks), so a decoder that says it does not take the
 * size is still tried, after every one that says it does. Hardware before software within each:
 * the platform's software HEVC decoder lists 1280x720 at most.
 */
object DecoderOrder {
    /** One decoder as MediaCodecList describes it. */
    data class Decoder(val name: String, val hardware: Boolean, val takesFormat: Boolean)

    /** Every decoder, best first; a stable order within each group, as the list gave it. */
    fun rank(decoders: List<Decoder>): List<Decoder> =
        decoders.sortedWith(compareBy({ !it.takesFormat }, { !it.hardware }))
}
