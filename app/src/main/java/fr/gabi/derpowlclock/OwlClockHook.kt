package fr.gabi.derpowlclock

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PorterDuff
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.Calendar

class OwlClockHook : IXposedHookLoadPackage {
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName != "com.android.systemui") return

        val clockClass = XposedHelpers.findClassIfExists(
            "com.android.systemui.statusbar.policy.Clock",
            lpparam.classLoader
        ) ?: return

        XposedBridge.hookAllMethods(clockClass, "updateClock", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                val clockView = param.thisObject as? TextView ?: return
                clockView.post { attachOrUpdateOwl(clockView) }
            }
        })
        XposedBridge.log("$TAG: hook SystemUI actif")
    }

    private fun attachOrUpdateOwl(clockView: TextView) {
        val parent = clockView.parent as? ViewGroup ?: return
        val settings = readSettings(clockView.context)
        val existing = findOwl(parent)

        if (!settings.enabled || !isTargetClock(clockView, settings.target)) {
            existing?.let { parent.removeView(it) }
            return
        }

        val moduleContext = getModuleContext(clockView.context) ?: return
        val bitmap = loadOwlBitmap(moduleContext) ?: return
        val owlView = existing ?: ImageView(clockView.context).apply {
            tag = OWL_VIEW_TAG
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setImageBitmap(bitmap)
        }
        val params = createLayoutParams(parent, clockView.context, settings)

        if (existing == null) {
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
    }

    private fun readSettings(context: Context): OwlSettings {
        return try {
            OwlSettingsContract.read(context) ?: OwlSettings.defaults()
        } catch (t: Throwable) {
            XposedBridge.log("$TAG: lecture des réglages impossible: $t")
            OwlSettings.defaults()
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

    private fun isTargetClock(clockView: TextView, target: OwlTarget): Boolean {
        if (target == OwlTarget.BOTH) return true
        if (target == OwlTarget.NONE || clockView.width <= 0) return false
        val location = IntArray(2)
        clockView.getLocationOnScreen(location)
        val clockCenter = location[0] + clockView.width / 2f
        val screenCenter = clockView.resources.displayMetrics.widthPixels / 2f
        return if (target == OwlTarget.LEFT) clockCenter < screenCenter else clockCenter >= screenCenter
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
    }
}
