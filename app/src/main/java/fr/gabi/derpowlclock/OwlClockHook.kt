package fr.gabi.derpowlclock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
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
import java.util.ArrayDeque
import java.util.Calendar
import java.util.WeakHashMap

class OwlClockHook : IXposedHookLoadPackage {
    private var lastSettings: OwlSettings? = null
    private var primaryClock: WeakReference<TextView>? = null
    private val owlOwners = WeakHashMap<ImageView, TextView>()
    private var notificationPanelRoot: FrameLayout? = null
    private var notificationPanelTimeView: TextView? = null
    private var notificationPanelOwl: ImageView? = null
    private var notificationLayoutListener: ViewTreeObserver.OnGlobalLayoutListener? = null
    private var notificationSettings: OwlSettings? = null
    private val loggedTimeViews = WeakHashMap<TextView, Boolean>()
    private var settingsObserverRegistered = false
    private val settingsObserver: ContentObserver by lazy {
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshOwls()
            }
        }
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return

        hookStatusBarClock(lpparam)
        hookNotificationPanel(lpparam)
        hookTimeViewTracking(lpparam)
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

    private fun hookTimeViewTracking(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val viewClass = XposedHelpers.findClass("android.view.View", lpparam.classLoader)
            XposedBridge.hookAllMethods(viewClass, "onAttachedToWindow", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? TextView ?: return
                    val text = view.text?.toString() ?: return
                    if (!TIME_PATTERN.matches(text)) return
                    view.post { logTimeView(view, animate = true) }
                }
            })
            val textViewClass = XposedHelpers.findClass("android.widget.TextView", lpparam.classLoader)
            XposedBridge.hookAllMethods(textViewClass, "setText", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? TextView ?: return
                    val text = view.text?.toString() ?: return
                    if (!TIME_PATTERN.matches(text)) return
                    view.post { logTimeView(view, animate = false) }
                }
            })
            XposedBridge.log("$TAG: suivi des vues d’heure actif")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: suivi des vues d’heure impossible: $t")
        }
    }

    private fun logTimeView(view: TextView, animate: Boolean) {
        if (!loggedTimeViews.containsKey(view)) {
            loggedTimeViews[view] = true
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val idName = runCatching { view.resources.getResourceEntryName(view.id) }
                .getOrElse { view.id.toString() }
            val parents = mutableListOf<String>()
            var parent = view.parent
            repeat(4) {
                if (parent is View) {
                    parents += parent.javaClass.name
                    parent = parent.parent
                }
            }
            XposedBridge.log(
                "$TAG: TIME class=${view.javaClass.name}, id=$idName, text=${view.text}, " +
                    "textSize=${view.textSize}, bounds=${location[0]},${location[1]},${view.width}x${view.height}, " +
                    "root=${view.rootView.javaClass.name}, parents=${parents.joinToString(" <- ")}"
            )
        }
        if (view.javaClass.name == CLOCK_CLASS) {
            attachOrUpdateOwl(view)
        }
        updateNotificationPanelClock(view, animate)
    }

    private fun updateNotificationPanelClock(view: TextView, animate: Boolean) {
        if (view.javaClass.name != ANIMATABLE_CLOCK_CLASS) return
        val frame = view.rootView as? FrameLayout ?: return
        val settings = readSettings(view.context) ?: return
        if (!settings.enabled || !settings.showInNotificationPanel) {
            hideNotificationPanelOwl(frame)
            return
        }
        showNotificationTimeOwl(frame, view, settings, animate)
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
        val isStatusBarClock = clockView.rootView.javaClass.name == STATUS_BAR_ROOT
        if (!isStatusBarClock && settings.target != OwlTarget.BOTH) return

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
        if (settings.target == OwlTarget.LEFT) {
            clockView.translationX = 0f
            owlView.translationX = 0f
            return
        }
        val parentLocation = IntArray(2)
        parent.getLocationOnScreen(parentLocation)
        val screenWidth = context.resources.displayMetrics.widthPixels
        val textWidth = clockView.paint.measureText(clockView.text.toString())
        val horizontalGravity = clockView.gravity and Gravity.HORIZONTAL_GRAVITY_MASK
        val baseTextLeft = when (horizontalGravity) {
            Gravity.END -> parentLocation[0] + clockView.left + clockView.width - clockView.paddingRight - textWidth
            Gravity.CENTER_HORIZONTAL -> parentLocation[0] + clockView.left + (clockView.width - textWidth) / 2f
            else -> (parentLocation[0] + clockView.left + clockView.paddingLeft).toFloat()
        }
        val leftMargin = dp(context, 24)
        val rightMargin = dp(context, 88)
        val desiredTextLeft = if (settings.target == OwlTarget.LEFT) {
            leftMargin.toFloat()
        } else {
            screenWidth - rightMargin - textWidth
        }
        var delta = desiredTextLeft - baseTextLeft

        val owlWidth = owlView.width.takeIf { it > 0 } ?: dp(context, settings.sizeDp)
        val baseOwlLeft = (parentLocation[0] + owlView.left).toFloat()
        val minOwlLeft = dp(context, 8).toFloat()
        val maxOwlLeft = (screenWidth - rightMargin - owlWidth).coerceAtLeast(dp(context, 8)).toFloat()
        val desiredOwlLeft = baseOwlLeft + delta
        if (desiredOwlLeft < minOwlLeft) {
            delta += minOwlLeft - desiredOwlLeft
        } else if (desiredOwlLeft > maxOwlLeft) {
            delta -= desiredOwlLeft - maxOwlLeft
        }
        clockView.translationX = delta
        owlView.translationX = delta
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
        frame.postDelayed({
            val timeView = findTimeView(frame)
            if (timeView == null) {
                XposedBridge.log("$TAG: horloge du panneau introuvable")
                return@postDelayed
            }
            showNotificationTimeOwl(frame, timeView, settings)
        }, 150)
    }

    private fun showNotificationTimeOwl(
        frame: FrameLayout,
        timeView: TextView,
        settings: OwlSettings,
        animate: Boolean = true
    ) {
        val moduleContext = getModuleContext(frame.context) ?: return
        val bitmap = loadOwlBitmap(moduleContext) ?: return
        val created = notificationPanelOwl?.parent !== frame
        if (created) {
            hideNotificationPanelOwl(frame)
            val owl = ImageView(frame.context).apply {
                tag = NOTIFICATION_OVERLAY_TAG
                scaleType = ImageView.ScaleType.FIT_CENTER
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                setImageBitmap(bitmap)
            }
            frame.addView(
                owl,
                FrameLayout.LayoutParams(
                    dp(frame.context, settings.sizeDp),
                    dp(frame.context, settings.sizeDp),
                    Gravity.TOP or Gravity.START
                )
            )
            notificationPanelRoot = frame
            notificationPanelOwl = owl
            val listener = ViewTreeObserver.OnGlobalLayoutListener {
                val currentTime = notificationPanelTimeView
                val currentOwl = notificationPanelOwl
                val currentSettings = notificationSettings
                if (currentTime != null && currentOwl != null && currentSettings != null) {
                    positionNotificationTimeOwl(frame, currentTime, currentOwl, currentSettings)
                }
            }
            notificationLayoutListener = listener
            frame.viewTreeObserver.addOnGlobalLayoutListener(listener)
        }
        notificationPanelTimeView = timeView
        notificationSettings = settings
        val owl = notificationPanelOwl ?: return
        updateNotificationTimeOwl(owl, settings)
        positionNotificationTimeOwl(frame, timeView, owl, settings)
        if (animate || created) {
            owl.animate().cancel()
            owl.alpha = 0f
            owl.scaleX = 0.85f
            owl.scaleY = 0.85f
            owl.animate()
                .alpha(1f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(280)
                .setInterpolator(OvershootInterpolator(1.2f))
                .start()
            XposedBridge.log("$TAG: chouette ancrée à l’horloge du panneau")
        }
    }

    private fun findTimeView(root: View): TextView? {
        val stack = ArrayDeque<View>()
        stack.addLast(root)
        var best: TextView? = null
        while (stack.isNotEmpty()) {
            val view = stack.removeFirst()
            if (view is TextView && view.isShown && view.width > 0 && TIME_PATTERN.matches(view.text.toString())) {
                if (best == null || view.textSize > best.textSize) best = view
            }
            if (view is ViewGroup) {
                for (index in 0 until view.childCount) {
                    stack.addLast(view.getChildAt(index))
                }
            }
        }
        return best
    }

    private fun positionNotificationTimeOwl(
        frame: FrameLayout,
        timeView: TextView,
        owl: ImageView,
        settings: OwlSettings
    ) {
        val timeLocation = IntArray(2)
        val rootLocation = IntArray(2)
        timeView.getLocationOnScreen(timeLocation)
        frame.getLocationOnScreen(rootLocation)
        val context = frame.context
        val requestedSize = dp(context, settings.sizeDp)
        val margin = dp(context, settings.marginDp)
        val minX = dp(context, 8)
        val timeLeft = timeLocation[0] - rootLocation[0]
        val timeRight = timeLeft + timeView.width
        val availableBefore = (timeLeft - minX - margin).coerceAtLeast(dp(context, 8))
        val size = if (settings.placement == OwlPlacement.BEFORE) {
            requestedSize.coerceAtMost(availableBefore)
        } else {
            requestedSize
        }
        var desiredX = if (settings.placement == OwlPlacement.BEFORE) {
            timeLeft - size - margin
        } else {
            timeRight + margin
        }
        val maxX = (frame.width - size - dp(context, 8)).coerceAtLeast(minX)
        if (desiredX < minX && settings.placement == OwlPlacement.BEFORE) {
            desiredX = timeRight + margin
        } else if (desiredX > maxX && settings.placement == OwlPlacement.AFTER) {
            desiredX = timeLeft - size - margin
        }
        val desiredY = timeLocation[1] - rootLocation[1] + (timeView.height - size) / 2
        val minY = dp(context, 8)
        val maxY = (frame.height - size - dp(context, 8)).coerceAtLeast(minY)
        val newX = desiredX.coerceIn(minX, maxX)
        val newY = desiredY.coerceIn(minY, maxY)
        val params = owl.layoutParams as? FrameLayout.LayoutParams
            ?: FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.START)
        if (
            params.width != size || params.height != size ||
            params.leftMargin != newX || params.topMargin != newY
        ) {
            params.width = size
            params.height = size
            params.leftMargin = newX
            params.topMargin = newY
            owl.layoutParams = params
        }
    }

    private fun updateNotificationTimeOwl(owl: ImageView, settings: OwlSettings) {
        val calendar = Calendar.getInstance()
        owl.rotation = if (settings.rotationEnabled) {
            calendar.get(Calendar.MINUTE) * 6f
        } else {
            0f
        }
        owl.setColorFilter(
            settings.hourColors[calendar.get(Calendar.HOUR_OF_DAY)],
            PorterDuff.Mode.SRC_IN
        )
    }

    private fun hideNotificationPanelOwl(rootView: ViewGroup) {
        val frame = notificationPanelRoot ?: (rootView as? FrameLayout)
        notificationLayoutListener?.let { listener ->
            frame?.viewTreeObserver?.removeOnGlobalLayoutListener(listener)
        }
        notificationLayoutListener = null
        notificationPanelRoot = null
        notificationPanelTimeView = null
        notificationSettings = null
        notificationPanelOwl?.let { owl ->
            owl.animate().cancel()
            (owl.parent as? ViewGroup)?.removeView(owl)
        }
        notificationPanelOwl = null
    }

    private fun ensureSettingsObserver(context: Context) {
        if (settingsObserverRegistered) return
        try {
            context.contentResolver.registerContentObserver(OwlSettingsContract.uri, true, settingsObserver)
            settingsObserverRegistered = true
            XposedBridge.log("$TAG: observateur des réglages actif")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: observateur des réglages impossible: $t")
        }
    }

    private fun refreshOwls() {
        val clocks = owlOwners.values.toSet() + listOfNotNull(primaryClock?.get())
        clocks.forEach { clock ->
            clock.post { attachOrUpdateOwl(clock) }
        }
        val frame = notificationPanelRoot
        val timeView = notificationPanelTimeView
        if (frame != null && timeView != null) {
            frame.post {
                val settings = readSettings(frame.context) ?: return@post
                showNotificationTimeOwl(frame, timeView, settings, animate = false)
            }
        }
    }

    private fun readSettings(context: Context): OwlSettings? {
        return try {
            val moduleContext = getModuleContext(context) ?: return lastSettings
            ensureSettingsObserver(moduleContext)
            val settings = OwlSettingsContract.read(moduleContext)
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
        const val STATUS_BAR_ROOT = "com.android.systemui.statusbar.window.StatusBarWindowView"
        const val ANIMATABLE_CLOCK_CLASS = "com.android.systemui.shared.clocks.AnimatableClockView"
        const val CLOCK_CLASS = "com.android.systemui.statusbar.policy.Clock"
        const val OWL_VIEW_TAG = "derpowl_status_icon"
        const val NOTIFICATION_OVERLAY_TAG = "derpowl_notification_overlay"
        const val NOTIFICATION_CLOCK_TAG = "derpowl_notification_clock"
        const val NOTIFICATION_OWL_ICON_TAG = "derpowl_notification_owl"
        const val SETTINGS_RETRY_MS = 5000L

        val TIME_PATTERN = Regex("^\\d{1,2}:\\d{2}$")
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
