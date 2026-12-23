package io.github.cuongnq93.vyu.protocol

import io.github.cuongnq93.vyu.protocol.model.WindowInfo
import io.github.cuongnq93.vyu.protocol.policy.WindowOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Vyu bar's thumbnails in this device's order, remembered per Mac (design/android/components/WindowThumbnail.md). */
class WindowOrderTest {
    private fun w(id: Long) = WindowInfo(id, "t$id", "App", "app.$id", 800, 500)
    private val mac = listOf(w(1), w(2), w(3), w(4))

    @Test fun noSavedOrderIsTheMacs() = assertEquals(listOf(1L, 2L, 3L, 4L), WindowOrder.arrange(mac, emptyList()).map { it.id })

    @Test fun savedOnesFirstThenTheRestInTheMacsOrder() =
        assertEquals(listOf(3L, 1L, 2L, 4L), WindowOrder.arrange(mac, listOf(3L, 1L)).map { it.id })

    @Test fun closedWindowsInTheSavedOrderAreSkipped() =
        assertEquals(listOf(2L, 1L, 3L, 4L), WindowOrder.arrange(mac, listOf(9L, 2L, 1L)).map { it.id })

    @Test fun moveForwardAndBack() {
        assertEquals(listOf(2L, 3L, 1L, 4L), WindowOrder.moved(listOf(1L, 2L, 3L, 4L), from = 0, to = 2))
        assertEquals(listOf(4L, 1L, 2L, 3L), WindowOrder.moved(listOf(1L, 2L, 3L, 4L), from = 3, to = 0))
        assertEquals(listOf(1L, 2L, 3L, 4L), WindowOrder.moved(listOf(1L, 2L, 3L, 4L), from = 1, to = 1))
    }

    @Test fun aMoveOutOfRangeIsClamped() =
        assertEquals(listOf(2L, 3L, 4L, 1L), WindowOrder.moved(listOf(1L, 2L, 3L, 4L), from = 0, to = 9))
}
