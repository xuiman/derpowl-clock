package fr.gabi.derpowlclock

import android.content.Context
import android.content.SharedPreferences

class OwlPreferences(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun update(block: (SharedPreferences.Editor) -> SharedPreferences.Editor) {
        block(prefs.edit()).commit()
        appContext.contentResolver.notifyChange(OwlSettingsContract.uri, null)
    }

    var enabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_ENABLED, true)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_ENABLED, value) }
        }

    var target: OwlTarget
        get() {
            val name = prefs.getString(OwlSettings.KEY_TARGET, OwlTarget.LEFT.name)
            return runCatching { OwlTarget.valueOf(name ?: OwlTarget.LEFT.name) }
                .getOrDefault(OwlTarget.LEFT)
        }
        set(value) {
            update { it.putString(OwlSettings.KEY_TARGET, value.name) }
        }

    var placement: OwlPlacement
        get() {
            val name = prefs.getString(OwlSettings.KEY_PLACEMENT, OwlPlacement.BEFORE.name)
            return runCatching { OwlPlacement.valueOf(name ?: OwlPlacement.BEFORE.name) }
                .getOrDefault(OwlPlacement.BEFORE)
        }
        set(value) {
            update { it.putString(OwlSettings.KEY_PLACEMENT, value.name) }
        }

    var rotationEnabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_ROTATION_ENABLED, true)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_ROTATION_ENABLED, value) }
        }

    var showInNotificationPanel: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_SHOW_IN_NOTIFICATION_PANEL, false)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_SHOW_IN_NOTIFICATION_PANEL, value) }
        }

    var volumeReactionEnabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_VOLUME_REACTION, false)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_VOLUME_REACTION, value) }
        }

    var vibrationReactionEnabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_VIBRATION_REACTION, false)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_VIBRATION_REACTION, value) }
        }

    var chargingReactionEnabled: Boolean
        get() = prefs.getBoolean(OwlSettings.KEY_CHARGING_REACTION, false)
        set(value) {
            update { it.putBoolean(OwlSettings.KEY_CHARGING_REACTION, value) }
        }

    var sizeDp: Int
        get() = prefs.getInt(OwlSettings.KEY_SIZE_DP, 18).coerceIn(14, 48)
        set(value) {
            update { it.putInt(OwlSettings.KEY_SIZE_DP, value.coerceIn(14, 48)) }
        }

    var marginDp: Int
        get() = prefs.getInt(OwlSettings.KEY_MARGIN_DP, 4).coerceIn(0, 24)
        set(value) {
            update { it.putInt(OwlSettings.KEY_MARGIN_DP, value.coerceIn(0, 24)) }
        }

    fun getHourColor(hour: Int): Int {
        require(hour in 0 until OwlSettings.HOUR_COUNT)
        return prefs.getInt("hourColor$hour", OwlSettings.defaultHourColor(hour))
    }

    fun setHourColor(hour: Int, color: Int) {
        require(hour in 0 until OwlSettings.HOUR_COUNT)
        update { it.putInt("hourColor$hour", color) }
    }

    fun toSettings(): OwlSettings {
        return OwlSettings(
            enabled = enabled,
            target = target,
            placement = placement,
            rotationEnabled = rotationEnabled,
            showInNotificationPanel = showInNotificationPanel,
            volumeReactionEnabled = volumeReactionEnabled,
            vibrationReactionEnabled = vibrationReactionEnabled,
            chargingReactionEnabled = chargingReactionEnabled,
            sizeDp = sizeDp,
            marginDp = marginDp,
            hourColors = IntArray(OwlSettings.HOUR_COUNT) { getHourColor(it) }
        )
    }

    fun reset() {
        update { it.clear() }
    }

    private companion object {
        const val PREFS_NAME = "owl_settings"
    }
}
