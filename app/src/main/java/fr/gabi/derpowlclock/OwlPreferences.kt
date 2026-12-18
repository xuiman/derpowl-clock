package fr.gabi.derpowlclock

import android.content.Context

class OwlPreferences(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(OwlSettings.KEY_ENABLED, value).apply()
        }

    var target: OwlTarget
        get() {
            val name = prefs.getString(OwlSettings.KEY_TARGET, OwlTarget.LEFT.name)
            return runCatching { OwlTarget.valueOf(name ?: OwlTarget.LEFT.name) }
                .getOrDefault(OwlTarget.LEFT)
        }
        set(value) {
            prefs.edit().putString(OwlSettings.KEY_TARGET, value.name).apply()
        }

    var placement: OwlPlacement
        get() {
            val name = prefs.getString(OwlSettings.KEY_PLACEMENT, OwlPlacement.BEFORE.name)
            return runCatching { OwlPlacement.valueOf(name ?: OwlPlacement.BEFORE.name) }
                .getOrDefault(OwlPlacement.BEFORE)
        }
        set(value) {
            prefs.edit().putString(OwlSettings.KEY_PLACEMENT, value.name).apply()
        }

    var rotationEnabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_ROTATION_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(OwlSettings.KEY_ROTATION_ENABLED, value).apply()
        }

    var sizeDp: Int
        get() = prefs.getInt(OwlSettings.KEY_SIZE_DP, 18).coerceIn(14, 48)
        set(value) {
            prefs.edit().putInt(OwlSettings.KEY_SIZE_DP, value.coerceIn(14, 48)).apply()
        }

    var marginDp: Int
        get() = prefs.getInt(OwlSettings.KEY_MARGIN_DP, 4).coerceIn(0, 24)
        set(value) {
            prefs.edit().putInt(OwlSettings.KEY_MARGIN_DP, value.coerceIn(0, 24)).apply()
        }

    fun getHourColor(hour: Int): Int {
        require(hour in 0 until OwlSettings.HOUR_COUNT)
        return prefs.getInt("hourColor$hour", OwlSettings.defaultHourColor(hour))
    }

    fun setHourColor(hour: Int, color: Int) {
        require(hour in 0 until OwlSettings.HOUR_COUNT)
        prefs.edit().putInt("hourColor$hour", color).apply()
    }

    fun toSettings(): OwlSettings {
        return OwlSettings(
            enabled = enabled,
            target = target,
            placement = placement,
            rotationEnabled = rotationEnabled,
            sizeDp = sizeDp,
            marginDp = marginDp,
            hourColors = IntArray(OwlSettings.HOUR_COUNT) { getHourColor(it) }
        )
    }

    fun reset() {
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS_NAME = "owl_settings"
    }
}
