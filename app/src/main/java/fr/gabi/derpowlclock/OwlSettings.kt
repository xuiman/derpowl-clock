package fr.gabi.derpowlclock

import android.graphics.Color
import android.os.Bundle

enum class OwlTarget {
    LEFT,
    RIGHT,
    BOTH,
    NONE
}

enum class OwlPlacement {
    BEFORE,
    AFTER
}

data class OwlSettings(
    val enabled: Boolean,
    val target: OwlTarget,
    val placement: OwlPlacement,
    val rotationEnabled: Boolean,
    val showInNotificationPanel: Boolean,
    val volumeReactionEnabled: Boolean,
    val vibrationReactionEnabled: Boolean,
    val chargingReactionEnabled: Boolean,
    val sizeDp: Int,
    val marginDp: Int,
    val hourColors: IntArray
) {
    fun toBundle(): Bundle {
        return Bundle().apply {
            putBoolean(KEY_ENABLED, enabled)
            putString(KEY_TARGET, target.name)
            putString(KEY_PLACEMENT, placement.name)
            putBoolean(KEY_ROTATION_ENABLED, rotationEnabled)
            putBoolean(KEY_SHOW_IN_NOTIFICATION_PANEL, showInNotificationPanel)
            putBoolean(KEY_VOLUME_REACTION, volumeReactionEnabled)
            putBoolean(KEY_VIBRATION_REACTION, vibrationReactionEnabled)
            putBoolean(KEY_CHARGING_REACTION, chargingReactionEnabled)
            putInt(KEY_SIZE_DP, sizeDp)
            putInt(KEY_MARGIN_DP, marginDp)
            putIntArray(KEY_HOUR_COLORS, hourColors)
        }
    }

    companion object {
        const val HOUR_COUNT = 24
        const val KEY_ENABLED = "enabled"
        const val KEY_TARGET = "target"
        const val KEY_PLACEMENT = "placement"
        const val KEY_ROTATION_ENABLED = "rotationEnabled"
        const val KEY_SHOW_IN_NOTIFICATION_PANEL = "showInNotificationPanel"
        const val KEY_VOLUME_REACTION = "volumeReactionEnabled"
        const val KEY_VIBRATION_REACTION = "vibrationReactionEnabled"
        const val KEY_CHARGING_REACTION = "chargingReactionEnabled"
        const val KEY_SIZE_DP = "sizeDp"
        const val KEY_MARGIN_DP = "marginDp"
        const val KEY_HOUR_COLORS = "hourColors"

        fun defaults(): OwlSettings {
            return OwlSettings(
                enabled = true,
                target = OwlTarget.LEFT,
                placement = OwlPlacement.BEFORE,
                rotationEnabled = true,
                showInNotificationPanel = false,
                volumeReactionEnabled = false,
                vibrationReactionEnabled = false,
                chargingReactionEnabled = false,
                sizeDp = 18,
                marginDp = 4,
                hourColors = IntArray(HOUR_COUNT) { defaultHourColor(it) }
            )
        }

        fun fromBundle(bundle: Bundle): OwlSettings {
            val targetName = bundle.getString(KEY_TARGET) ?: OwlTarget.LEFT.name
            val placementName = bundle.getString(KEY_PLACEMENT) ?: OwlPlacement.BEFORE.name
            val target = runCatching { OwlTarget.valueOf(targetName) }.getOrDefault(OwlTarget.LEFT)
            val placement = runCatching { OwlPlacement.valueOf(placementName) }.getOrDefault(OwlPlacement.BEFORE)
            val colors = IntArray(HOUR_COUNT) { defaultHourColor(it) }
            bundle.getIntArray(KEY_HOUR_COLORS)?.forEachIndexed { index, color ->
                if (index < colors.size) colors[index] = color
            }
            return OwlSettings(
                enabled = bundle.getBoolean(KEY_ENABLED, true),
                target = target,
                placement = placement,
                rotationEnabled = bundle.getBoolean(KEY_ROTATION_ENABLED, true),
                showInNotificationPanel = bundle.getBoolean(KEY_SHOW_IN_NOTIFICATION_PANEL, false),
                volumeReactionEnabled = bundle.getBoolean(KEY_VOLUME_REACTION, false),
                vibrationReactionEnabled = bundle.getBoolean(KEY_VIBRATION_REACTION, false),
                chargingReactionEnabled = bundle.getBoolean(KEY_CHARGING_REACTION, false),
                sizeDp = bundle.getInt(KEY_SIZE_DP, 18).coerceIn(14, 48),
                marginDp = bundle.getInt(KEY_MARGIN_DP, 4).coerceIn(0, 24),
                hourColors = colors
            )
        }

        fun defaultHourColor(hour: Int): Int {
            val hue = ((hour % HOUR_COUNT) * 15f) % 360f
            return Color.HSVToColor(floatArrayOf(hue, 0.85f, 1f))
        }
    }
}
