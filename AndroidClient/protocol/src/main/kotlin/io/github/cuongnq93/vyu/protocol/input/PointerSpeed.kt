package io.github.cuongnq93.vyu.protocol.input

/** The trackpad's pointer speed, a device setting (design/android/components/SettingsPanel.md): five steps of the pad's travel. */
object PointerSpeed {
    val FACTORS: List<Float> = listOf(0.6f, 0.8f, 1f, 1.25f, 1.5f)
    const val DEFAULT = 2
    fun factor(index: Int): Float = FACTORS[index.coerceIn(0, FACTORS.lastIndex)]
}
