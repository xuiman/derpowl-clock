package fr.gabi.derpowlclock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.ref.WeakReference
import java.util.Calendar
import java.util.WeakHashMap

class OwlClockHook : IXposedHookLoadPackage {
    private var lastSettings: OwlSettings? = null
    private var primaryClock: WeakReference<TextView>? = null
    private val owlOwners = WeakHashMap<ImageView, TextView>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return

        hookStatusBarClock(lpparam)
        hookNotificationPanel(lpparam)
        XposedBridge.log("$TAG: hook SystemUI actif")
    }

    private fun hookStatusBarClock(lpparam: XC_LoadPackage.LoadPackageParam) {
        val clockClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.policy.Clock",
            lpparam.classLoader
        ) ?: run {
            XposedBridge.log("$TAG: classe Clock introuvable")
            return
        }
        try {
            XposedBridge.hookAllMethods(clockClass, "updateClock", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val clockView = param.thisObject as? TextView ?: return
                    clockView.post { attachOrUpdateOwl(clockView) }
                }
            })
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: hook Clock impossible: $t")
        }
    }

    private fun hookNotificationPanel(lpparam: XC_LoadPackage.LoadPackageParam) {
        val statusBarClass = findStatusBarClass(lpparam) ?: run {
            XposedBridge.log("$TAG: classe StatusBar introuvable pour le panneau de notifications")
            return
        }
        XposedBridge.log("$TAG: StatusBar détecté: ${statusBarClass.name}")
        hookExpandMethod(statusBarClass, "animateExpandNotificationsPanel")
        hookExpandMethod(statusBarClass, "animateExpandSettingsPanel")
        try {
            XposedBridge.hookAllMethods(statusBarClass, "animateCollapsePanels", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val rootView = findRootView(param.thisObject) as? ViewGroup ?: return
                    rootView.post { hideNotificationPanelOwl(rootView) }
                }
            })
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: hook de fermeture du panneau impossible: $t")
        }
    }

    private fun findStatusBarClass(lpparam: XC_LoadPackage.LoadPackageParam): Class<*>? {
        for (className in STATUS_BAR_CLASS_NAMES) {
            val clazz = XposedHelpers.findClassIfExists(className, lpparam.classLoader)
            if (clazz != null) return clazz
        }
        return null
    }

    private fun hookExpandMethod(statusBarClass: Class<*>, methodName: String) {
        try {
            XposedBridge.hookAllMethods(statusBarClass, methodName, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val rootView = findRootView(param.thisObject) as? ViewGroup
                    if (rootView == null) {
                        XposedBridge.log("$TAG: racine du panneau introuvable pour $methodName")
                        return
                    }
                    rootView.post { showNotificationPanelOwl(rootView) }
                }
            })
            XposedBridge.log("$TAG: hook $methodName actif")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: $methodName indisponible: ${t.message}")
        }
    }

    private fun findRootView(statusBar: Any): View? {
        for (fieldName in ROOT_VIEW_FIELDS) {
            val value = runCatching { XposedHelpers.getObjectField(statusBar, fieldName) }.getOrNull() ?: continue
            if (value is View) return value.rootView
            val nestedView = runCatching { XposedHelpers.getObjectField(value, "mStatusBarView") }.getOrNull()
            if (nestedView is View) return nestedView.rootView
        }
        return null
    }

    private fun attachOrUpdateOwl(clockView: TextView) {
        val parent = clockView.parent as? ViewGroup ?: return
        val settings = readSettings(clockView.context) ?: run {
            clockView.postDelayed({ attachOrUpdateOwl(clockView) }, SETTINGS_RETRY_MS)
            return
        }
        if (!isUsable(clockView)) return

        if (settings.target == OwlTarget.BOTH) {
            primaryClock = null
            attachOwl(clockView, parent, settings, moveToTarget = false)
            return
        }

        val primary = getPrimaryClock(clockView)
        if (primary !== clockView) {
            removeOwnedOwl(clockView)
            clockView.translationX = 0f
            return
        }

        if (!settings.enabled || settings.target == OwlTarget.NONE) {
            removeOwnedOwl(clockView)
            clockView.translationX = 0f
            return
        }

        attachOwl(clockView, parent, settings, moveToTarget = true)
    }

    private fun getPrimaryClock(clockView: TextView): TextView? {
        val current = primaryClock?.get()
        if (current == null || !isUsable(current)) {
            owlOwners.keys.toList().forEach { removeOwl(it) }
            primaryClock = WeakReference(clockView)
        }
        return primaryClock?.get()
    }

    private fun isUsable(clockView: TextView): Boolean {
        return clockView.isAttachedToWindow && clockView.isShown && clockView.width > 0
    }

    private fun attachOwl(
        clockView: TextView,
        parent: ViewGroup,
        settings: OwlSettings,
        moveToTarget: Boolean
    ) {
        val existing = findOwl(parent)
        val owlView = if (existing != null && owlOwners[existing] == clockView) {
            existing
        } else {
            if (existing != null) removeOwl(existing)
            ImageView(clockView.context).apply {
                tag = OWL_VIEW_TAG
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        owlOwners[owlView] = clockView
        val moduleContext = getModuleContext(clockView.context) ?: return
        val bitmap = loadOwlBitmap(moduleContext) ?: return
        owlView.setImageBitmap(bitmap)
        val params = createLayoutParams(parent, clockView.context, settings)

        if (owlView.parent == null) {
            val clockIndex = parent.indexOfChild(clockView)
            if (clockIndex < 0) return
            val index = if (settings.placement == OwlPlacement.BEFORE) clockIndex else clockIndex + 1
            parent.addView(owlView, index, params)
        } else {
            val clockIndex = parent.indexOfChild(clockView)
            val owlIndex = parent.indexOfChild(owlView)
            if (clockIndex < 0 || owlIndex < 0) return
            val isBefore = owlIndex < clockIndex
            val wantsBefore = settings.placement == OwlPlacement.BEFORE
            if (isBefore != wantsBefore) {
                parent.removeView(owlView)
                val newClockIndex = parent.indexOfChild(clockView)
                val newIndex = if (wantsBefore) newClockIndex else newClockIndex + 1
                parent.addView(owlView, newIndex, params)
            } else {
                owlView.layoutParams = params
            }
        }

        val calendar = Calendar.getInstance()
        owlView.rotation = if (settings.rotationEnabled) {
            calendar.get(Calendar.MINUTE) * 6f
        } else {
            0f
        }
        owlView.setColorFilter(
            settings.hourColors[calendar.get(Calendar.HOUR_OF_DAY)],
            PorterDuff.Mode.SRC_IN
        )

        if (moveToTarget) {
            owlView.post { positionClockAndOwl(clockView, owlView, parent, settings) }
        } else {
            clockView.translationX = 0f
            owlView.translationX = 0f
        }
    }

    private fun positionClockAndOwl(
        clockView: TextView,
        owlView: ImageView,
        parent: ViewGroup,
        settings: OwlSettings
    ) {
        val context = clockView.context
        val parentLocation = IntArray(2)
        parent.getLocationOnScreen(parentLocation)
        val screenWidth = context.resources.displayMetrics.widthPixels
        val edge = dp(context, 24)
        val desiredClockX = if (settings.target == OwlTarget.LEFT) {
            edge
        } else {
            screenWidth - edge - clockView.width
        }
        clockView.translationX = (desiredClockX - parentLocation[0] - clockView.left).toFloat()

        val owlWidth = owlView.width.takeIf { it > 0 } ?: dp(context, settings.sizeDp)
        val margin = dp(context, settings.marginDp)
        val desiredOwlX = if (settings.placement == OwlPlacement.BEFORE) {
            desiredClockX - owlWidth - margin
        } else {
            desiredClockX + clockView.width + margin
        }
        owlView.translationX = (desiredOwlX - parentLocation[0] - owlView.left).toFloat()
    }

    private fun removeOwnedOwl(clockView: TextView) {
        val owl = owlOwners.entries.firstOrNull { it.value === clockView }?.key ?: return
        removeOwl(owl)
    }

    private fun removeOwl(owl: ImageView) {
        (owl.parent as? ViewGroup)?.removeView(owl)
        owlOwners.remove(owl)
    }

    private fun showNotificationPanelOwl(rootView: ViewGroup) {
        val frame = rootView as? FrameLayout ?: run {
            XposedBridge.log("$TAG: racine du panneau non compatible")
            return
        }
        val settings = readSettings(frame.context) ?: return
        if (!settings.enabled || !settings.showInNotificationPanel) {
            hideNotificationPanelOwl(frame)
            return
        }
        val moduleContext = getModuleContext(frame.context) ?: return
        val bitmap = loadOwlBitmap(moduleContext) ?: return
        val overlay = findNotificationOverlay(frame) ?: run {
            val created = createNotificationOverlay(frame.context, bitmap)
            val params = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ).apply {
                topMargin = dp(frame.context, 56)
                marginEnd = dp(frame.context, 16)
            }
            frame.addView(created, params)
            created
        }
        updateNotificationOverlay(overlay, settings)

        overlay.animate().cancel()
        overlay.alpha = 0f
        overlay.scaleX = 0.6f
        overlay.scaleY = 0.6f
        overlay.translationY = -dp(frame.context, 24).toFloat()
        overlay.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .translationY(0f)
            .setDuration(280)
            .setInterpolator(OvershootInterpolator(1.2f))
            .start()
        XposedBridge.log("$TAG: chouette du panneau affichée")
    }

    private fun createNotificationOverlay(context: Context, bitmap: Bitmap): LinearLayout {
        val container = LinearLayout(context).apply {
            tag = NOTIFICATION_OVERLAY_TAG
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 20).toFloat()
                setColor(Color.rgb(33, 26, 46))
            }
        }
        val clock = TextView(context).apply {
            tag = NOTIFICATION_CLOCK_TAG
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT_BOLD)
        }
        val owl = ImageView(context).apply {
            tag = NOTIFICATION_OWL_ICON_TAG
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(bitmap)
        }
        container.addView(owl)
        container.addView(clock)
        return container
    }

    private fun updateNotificationOverlay(overlay: LinearLayout, settings: OwlSettings) {
        val clock = overlay.findViewWithTag<TextView>(NOTIFICATION_CLOCK_TAG) ?: return
        val owl = overlay.findViewWithTag<ImageView>(NOTIFICATION_OWL_ICON_TAG) ?: return
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val context = overlay.context

        clock.text = String.format("%02d:%02d", hour, minute)
        owl.layoutParams = LinearLayout.LayoutParams(dp(context, settings.sizeDp), dp(context, settings.sizeDp)).apply {
            marginStart = if (settings.placement == OwlPlacement.AFTER) dp(context, settings.marginDp) else 0
            marginEnd = if (settings.placement == OwlPlacement.BEFORE) dp(context, settings.marginDp) else 0
        }
        owl.rotation = if (settings.rotationEnabled) minute * 6f else 0f
        owl.setColorFilter(settings.hourColors[hour], PorterDuff.Mode.SRC_IN)

        overlay.removeAllViews()
        if (settings.placement == OwlPlacement.BEFORE) {
            overlay.addView(owl)
            overlay.addView(clock)
        } else {
            overlay.addView(clock)
            overlay.addView(owl)
        }
    }

    private fun hideNotificationPanelOwl(rootView: ViewGroup) {
        val overlay = findNotificationOverlay(rootView) ?: return
        overlay.animate().cancel()
        (overlay.parent as? ViewGroup)?.removeView(overlay)
    }

    private fun findNotificationOverlay(parent: ViewGroup): LinearLayout? {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            if (child.tag == NOTIFICATION_OVERLAY_TAG) return child as? LinearLayout
        }
        return null
    }

    private fun readSettings(context: Context): OwlSettings? {
        return try {
            val settings = OwlSettingsContract.read(context)
            if (settings == null) {
                XposedBridge.log("$TAG: provider de réglages indisponible")
                lastSettings
            } else {
                lastSettings = settings
                settings
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: lecture des réglages impossible: $t")
            lastSettings
        }
    }

    private fun getModuleContext(context: Context): Context? {
        return try {
            context.createPackageContext(
                PACKAGE_NAME,
                Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: contexte du module introuvable: $t")
            null
        }
    }

    private fun loadOwlBitmap(context: Context): Bitmap? {
        return try {
            context.assets.open("owl_status.png").use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: impossible de charger owl_status.png: $t")
            null
        }
    }

    private fun findOwl(parent: ViewGroup): ImageView? {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            if (child.tag == OWL_VIEW_TAG) return child as? ImageView
        }
        return null
    }

    private fun createLayoutParams(
        parent: ViewGroup,
        context: Context,
        settings: OwlSettings
    ): ViewGroup.MarginLayoutParams {
        val size = dp(context, settings.sizeDp)
        val margin = dp(context, settings.marginDp)
        val params: ViewGroup.MarginLayoutParams = if (parent is LinearLayout) {
            LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER_VERTICAL
            }
        } else {
            ViewGroup.MarginLayoutParams(size, size)
        }
        params.marginStart = if (settings.placement == OwlPlacement.AFTER) margin else 0
        params.marginEnd = if (settings.placement == OwlPlacement.BEFORE) margin else 0
        return params
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    private companion object {
        const val PACKAGE_NAME = "fr.gabi.derpowlclock"
        const val TAG = "DerpOwlClock"
        const val OWL_VIEW_TAG = "derpowl_status_icon"
        const val NOTIFICATION_OVERLAY_TAG = "derpowl_notification_overlay"
        const val NOTIFICATION_CLOCK_TAG = "derpowl_notification_clock"
        const val NOTIFICATION_OWL_ICON_TAG = "derpowl_notification_owl"
        const val SETTINGS_RETRY_MS = 5000L

        val STATUS_BAR_CLASS_NAMES = listOf(
            "com.android.systemui.statusbar.phone.StatusBar",
            "com.android.systemui.statusbar.StatusBar"
        )
        val ROOT_VIEW_FIELDS = listOf(
            "mStatusBarView",
            "mStatusBarWindow",
            "mNotificationPanel",
            "mPanelView"
        )
    }
}
