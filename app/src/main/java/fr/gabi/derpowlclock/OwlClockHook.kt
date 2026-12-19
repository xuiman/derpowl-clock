package fr.gabi.derpowlclock

import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Calendar
import java.util.WeakHashMap

class OwlClockHook : IXposedHookLoadPackage {
    private var lastSettings: OwlSettings? = null
    private val owlOwners = WeakHashMap<ImageView, TextView>()
    private val trackedClocks = WeakHashMap<TextView, Boolean>()
    private val layoutListeners = WeakHashMap<View, ViewTreeObserver.OnGlobalLayoutListener>()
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
        hookClockUpdates(lpparam)
        hookTimeViewTracking(lpparam)
        XposedBridge.log("$TAG: hook SystemUI actif")
    }

    private fun hookClockUpdates(lpparam: XC_LoadPackage.LoadPackageParam) {
        val clockClass = XposedHelpers.findClassIfExists(CLOCK_CLASS, lpparam.classLoader) ?: return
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

    private fun hookTimeViewTracking(lpparam: XC_LoadPackage.LoadPackageParam) {
        try {
            val viewClass = XposedHelpers.findClass("android.view.View", lpparam.classLoader)
            XposedBridge.hookAllMethods(viewClass, "onAttachedToWindow", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? TextView ?: return
                    if (view.javaClass.name != CLOCK_CLASS) return
                    view.post { logTimeView(view) }
                }
            })
            val textViewClass = XposedHelpers.findClass("android.widget.TextView", lpparam.classLoader)
            XposedBridge.hookAllMethods(textViewClass, "setText", object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    val view = param.thisObject as? TextView ?: return
                    if (view.javaClass.name != CLOCK_CLASS) return
                    val text = view.text?.toString() ?: return
                    if (!TIME_PATTERN.matches(text)) return
                    view.post { logTimeView(view) }
                }
            })
            XposedBridge.log("$TAG: suivi des vues d’heure actif")
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: suivi des vues d’heure impossible: $t")
        }
    }

    private fun logTimeView(view: TextView) {
        if (!loggedTimeViews.containsKey(view)) {
            loggedTimeViews[view] = true
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            val idName = runCatching { view.resources.getResourceEntryName(view.id) }
                .getOrElse { view.id.toString() }
            XposedBridge.log(
                "$TAG: TIME class=${view.javaClass.name}, id=$idName, text=${view.text}, " +
                    "bounds=${location[0]},${location[1]},${view.width}x${view.height}, " +
                    "root=${view.rootView.javaClass.name}"
            )
        }
        attachOrUpdateOwl(view)
    }

    private fun attachOrUpdateOwl(clockView: TextView) {
        trackedClocks[clockView] = true
        val parent = clockView.parent as? ViewGroup ?: return
        val settings = readSettings(clockView.context) ?: run {
            clockView.postDelayed({ attachOrUpdateOwl(clockView) }, SETTINGS_RETRY_MS)
            return
        }
        if (!isUsable(clockView) || isKeyguardView(clockView)) {
            removeOwnedOwl(clockView)
            return
        }
        if (!settings.enabled) {
            removeOwnedOwl(clockView)
            return
        }
        attachOwl(clockView, parent, settings)
    }

    private fun attachOwl(clockView: TextView, parent: ViewGroup, settings: OwlSettings) {
        if (!settings.enabled) {
            removeOwnedOwl(clockView)
            return
        }
        val owlView = findOwl(parent, clockView) ?: ImageView(clockView.context).apply {
            tag = OWL_VIEW_TAG
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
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
                updateLayoutParams(owlView, params)
            }
        }

        clockView.translationX = 0f
        clockView.translationY = 0f
        updateOwlAppearance(owlView, settings)
        ensureLayoutListener(clockView.rootView)
        owlView.post { positionOwlNextToClock(clockView, owlView, parent, settings) }
    }

    private fun updateOwlAppearance(owlView: ImageView, settings: OwlSettings) {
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
    }

    private fun positionOwlNextToClock(
        clockView: TextView,
        owlView: ImageView,
        parent: ViewGroup,
        settings: OwlSettings
    ) {
        if (!isUsable(clockView)) return
        val context = clockView.context
        val clockLocation = IntArray(2)
        val parentLocation = IntArray(2)
        clockView.getLocationOnScreen(clockLocation)
        parent.getLocationOnScreen(parentLocation)
        val screenWidth = context.resources.displayMetrics.widthPixels
        val owlWidth = owlView.width.takeIf { it > 0 } ?: dp(context, settings.sizeDp)
        val owlHeight = owlView.height.takeIf { it > 0 } ?: dp(context, settings.sizeDp)
        val margin = dp(context, settings.marginDp)
        val minX = dp(context, 8)
        val maxX = (screenWidth - minX - owlWidth).coerceAtLeast(minX)
        val clockLeft = clockLocation[0]
        val clockRight = clockLeft + clockView.width
        var desiredX = if (settings.placement == OwlPlacement.BEFORE) {
            clockLeft - owlWidth - margin
        } else {
            clockRight + margin
        }
        if (desiredX < minX && settings.placement == OwlPlacement.BEFORE) {
            desiredX = clockRight + margin
        } else if (desiredX > maxX && settings.placement == OwlPlacement.AFTER) {
            desiredX = clockLeft - owlWidth - margin
        }
        val newX = desiredX.coerceIn(minX, maxX)
        val baseOwlX = parentLocation[0] + owlView.left
        owlView.translationX = (newX - baseOwlX).toFloat()

        val desiredY = clockLocation[1] + (clockView.height - owlHeight) / 2
        val baseOwlY = parentLocation[1] + owlView.top
        owlView.translationY = (desiredY - baseOwlY).toFloat()
    }

    private fun ensureLayoutListener(root: View) {
        if (layoutListeners.containsKey(root)) return
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            val settings = lastSettings
            if (settings != null) {
                for (clock in trackedClocks.keys.toList()) {
                    if (clock.rootView !== root) continue
                    val parent = clock.parent as? ViewGroup ?: continue
                    if (!settings.enabled || !isUsable(clock) || isKeyguardView(clock)) {
                        removeOwnedOwl(clock)
                    } else {
                        val owl = findOwl(parent, clock)
                        if (owl == null) {
                            attachOwl(clock, parent, settings)
                        } else {
                            positionOwlNextToClock(clock, owl, parent, settings)
                        }
                    }
                }
            }
        }
        root.viewTreeObserver.addOnGlobalLayoutListener(listener)
        layoutListeners[root] = listener
    }

    private fun updateLayoutParams(owlView: ImageView, params: ViewGroup.MarginLayoutParams) {
        val current = owlView.layoutParams as? ViewGroup.MarginLayoutParams
        val changed = current == null ||
            current.width != params.width || current.height != params.height ||
            current.marginStart != params.marginStart || current.marginEnd != params.marginEnd
        val gravityChanged = current is LinearLayout.LayoutParams &&
            params is LinearLayout.LayoutParams && current.gravity != params.gravity
        if (changed || gravityChanged) owlView.layoutParams = params
    }

    private fun findOwl(parent: ViewGroup, clockView: TextView): ImageView? {
        for (index in 0 until parent.childCount) {
            val child = parent.getChildAt(index)
            if (child.tag == OWL_VIEW_TAG && owlOwners[child] === clockView) {
                return child as? ImageView
            }
        }
        return null
    }

    private fun removeOwnedOwl(clockView: TextView) {
        val owl = owlOwners.entries.firstOrNull { it.value === clockView }?.key ?: return
        removeOwl(owl)
    }

    private fun removeOwl(owl: ImageView) {
        (owl.parent as? ViewGroup)?.removeView(owl)
        owlOwners.remove(owl)
    }

    private fun isUsable(clockView: TextView): Boolean {
        return clockView.isAttachedToWindow && clockView.isShown && clockView.width > 0
    }

    private fun isKeyguardView(view: View): Boolean {
        var current: View? = view
        for (index in 0 until 6) {
            val currentView = current ?: return false
            if (currentView.javaClass.name.contains("Keyguard")) return true
            current = currentView.parent as? View
        }
        return false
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
        trackedClocks.keys.toList().forEach { clock ->
            clock.post { attachOrUpdateOwl(clock) }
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

    private fun createLayoutParams(
        parent: ViewGroup,
        context: Context,
        settings: OwlSettings
    ): ViewGroup.MarginLayoutParams {
        val size = dp(context, settings.sizeDp)
        val margin = dp(context, settings.marginDp)
        val params: ViewGroup.MarginLayoutParams = if (parent is LinearLayout) {
            LinearLayout.LayoutParams(size, size).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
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
        const val CLOCK_CLASS = "com.android.systemui.statusbar.policy.Clock"
        const val OWL_VIEW_TAG = "derpowl_status_icon"
        const val SETTINGS_RETRY_MS = 5000L
        val TIME_PATTERN = Regex("^\\d{1,2}:\\d{2}$")
    }
}
