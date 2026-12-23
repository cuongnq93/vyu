package io.github.cuongnq93.vyu.android.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import androidx.window.layout.WindowLayoutInfo
import io.github.cuongnq93.vyu.protocol.layout.FoldInfo
import io.github.cuongnq93.vyu.protocol.layout.LayoutRect

/**
 * The fold across this activity's window, as androidx.window reports it (spec §11): half open or
 * flat, across or down, its band and whether it hides what is under it. The band is in the window's
 * coordinates, which are the stream screen's (it fills the window from its top left, edge to edge),
 * turned into dp. Null on a device without a fold (the Nokia) and before the first report.
 */
@Composable
fun rememberFoldInfo(): FoldInfo? {
    val activity = LocalActivity.current ?: return null
    val density = LocalDensity.current.density
    val reports = remember(activity) { WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity) }
    val info by reports.collectAsStateWithLifecycle<WindowLayoutInfo?>(initialValue = null)
    val fold = info?.displayFeatures?.filterIsInstance<FoldingFeature>()?.firstOrNull() ?: return null
    val b = fold.bounds
    return FoldInfo(
        halfOpened = fold.state == FoldingFeature.State.HALF_OPENED,
        horizontal = fold.orientation == FoldingFeature.Orientation.HORIZONTAL,
        bounds = LayoutRect(b.left / density, b.top / density, b.width() / density, b.height() / density),
        occludes = fold.occlusionType == FoldingFeature.OcclusionType.FULL,
    )
}
