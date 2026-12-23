package io.github.cuongnq93.vyu.protocol.policy

import io.github.cuongnq93.vyu.protocol.model.WindowInfo

/**
 * The Vyu bar's thumbnails in this device's order (iOSClient's StreamClient.windowOrder): the
 * windows the person arranged first, in their order, then every other in the Mac's. The order is
 * the device's, remembered per Mac; a window that closed simply drops out of it.
 */
object WindowOrder {
    fun arrange(windows: List<WindowInfo>, saved: List<Long>): List<WindowInfo> {
        val byId = windows.associateBy { it.id }
        val first = saved.mapNotNull { byId[it] }.distinctBy { it.id }
        val placed = first.map { it.id }.toSet()
        return first + windows.filter { it.id !in placed }
    }

    /** [order] with the id at [from] moved to [to] (clamped to the list). */
    fun moved(order: List<Long>, from: Int, to: Int): List<Long> {
        if (from !in order.indices) return order
        val list = order.toMutableList()
        val id = list.removeAt(from)
        list.add(to.coerceIn(0, list.size), id)
        return list
    }
}
