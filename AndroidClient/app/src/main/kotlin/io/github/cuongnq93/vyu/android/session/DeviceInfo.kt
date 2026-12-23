package io.github.cuongnq93.vyu.android.session

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import io.github.cuongnq93.vyu.android.BuildConfig
import io.github.cuongnq93.vyu.protocol.model.Hello
import io.github.cuongnq93.vyu.protocol.model.VyuProtocol
import kotlin.math.roundToInt

/** This device as the Mac sees it (spec §4.3, §10). */
class DeviceInfo(private val context: Context) {
    /** The name the person gave this device, else its model. */
    val name: String = Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim()?.takeIf { it.isNotEmpty() }
        ?: Build.MODEL

    val model: String = Build.MODEL

    /** What the Mac's log, its menu and ClientStats call this device: "‹name› (‹model›)". */
    val label: String get() = "$name ($model)"

    fun hello() = Hello(
        appVersion = BuildConfig.VERSION_NAME,
        build = BuildConfig.VERSION_CODE.toString(),
        protocolVersion = VyuProtocol.CURRENT,
        device = label,
    )

    /** The frame rate to ask for: the screen's highest, 60 in battery saver. */
    fun wantedFps(): Int {
        if (context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true) return 60
        val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
        val highest = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f
        return highest.roundToInt().coerceIn(30, 120)
    }
}
