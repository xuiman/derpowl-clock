package fr.gabi.derpowlclock

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import java.util.Calendar
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var preferences: OwlPreferences
    private lateinit var previewBar: LinearLayout
    private lateinit var previewClock: TextView
    private lateinit var previewOwl: ImageView
    private var previewSource: Bitmap? = null
    private var previewBitmaps: OwlImages.Bitmaps? = null
    private var previewBitmapHourColor: Int? = null
    private var previewBitmapLightningColor: Int? = null
    private var previewBlinkVisible = false
    private var previewVolumeOffset = 0
    private var previewVolumeDirection = 1
    private var previewShaking = false
    private var previewCharging = false
    private var batteryReceiverRegistered = false
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != Intent.ACTION_BATTERY_CHANGED) return
            previewCharging = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            updatePreview()
        }
    }
    private val previewHandler = Handler(Looper.getMainLooper())
    private val previewTicker = object : Runnable {
        override fun run() {
            if (preferences.vibrationReactionEnabled) {
                previewBlinkVisible = true
                previewHandler.postDelayed({
                    previewBlinkVisible = false
                    updatePreview()
                }, 120)
            } else {
                previewBlinkVisible = false
            }
            updatePreview()
            previewHandler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = OwlPreferences(this)
        title = "DerpOwl Clock"

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(32))
        }
        val scroll = ScrollView(this)
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        setContentView(scroll)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = cardLayoutParams()
        }
        header.addView(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_launcher)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                    marginEnd = dp(12)
                }
            }
        )
        header.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(
                    TextView(this@MainActivity).apply {
                        text = "DerpOwl Clock"
                        textSize = 24f
                        setTextColor(getColor(R.color.primary_dark))
                        setTypeface(Typeface.DEFAULT_BOLD)
                    }
                )
                addView(
                    TextView(this@MainActivity).apply {
                        text = "Personnalise ta chouette"
                        textSize = 14f
                        setTextColor(getColor(R.color.text_secondary))
                    }
                )
            }
        )
        content.addView(header)

        addSectionTitle(content, "Aperçu instantané")
        previewBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.bg_preview_card)
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        previewClock = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
            setTypeface(Typeface.DEFAULT_BOLD)
        }
        previewOwl = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        assets.open("owl_status.png").use { stream ->
            previewSource = BitmapFactory.decodeStream(stream)
            previewOwl.setImageBitmap(previewSource)
        }
        content.addView(previewBar, cardLayoutParams())

        val settingsCard = createCard()
        content.addView(settingsCard)
        addSectionTitle(settingsCard, "Réglages")
        addSwitch(settingsCard, "Activer la chouette", preferences.enabled) { value ->
            preferences.enabled = value
            updatePreview()
        }

        addSpinner(
            settingsCard,
            "Position de la chouette",
            arrayOf("À gauche de l’horloge", "À droite de l’horloge"),
            preferences.placement.ordinal
        ) { index ->
            preferences.placement = OwlPlacement.values()[index]
            updatePreview()
        }

        addSwitch(settingsCard, "Rotation selon les minutes", preferences.rotationEnabled) { value ->
            preferences.rotationEnabled = value
            updatePreview()
        }

        addSwitch(settingsCard, "Réaction au volume", preferences.volumeReactionEnabled) { value ->
            preferences.volumeReactionEnabled = value
            if (value) {
                previewVolumeDirection *= -1
                previewVolumeOffset = previewVolumeDirection * dp(16)
                previewHandler.postDelayed({
                    previewVolumeOffset = 0
                    updatePreview()
                }, 200)
            } else {
                previewVolumeOffset = 0
            }
            updatePreview()
        }

        addSwitch(settingsCard, "Vibration : secouer + cligner", preferences.vibrationReactionEnabled) { value ->
            preferences.vibrationReactionEnabled = value
            if (value) {
                previewBlinkVisible = true
                shakePreviewOwl()
                previewHandler.postDelayed({
                    previewBlinkVisible = false
                    updatePreview()
                }, 120)
            } else {
                previewBlinkVisible = false
            }
            updatePreview()
        }

        addSwitch(settingsCard, "Charge : éclairs", preferences.chargingReactionEnabled) { value ->
            preferences.chargingReactionEnabled = value
            updatePreview()
        }

        addColorRow(settingsCard, "Couleur de l’éclair", preferences.lightningColor) { color ->
            preferences.lightningColor = color
        }

        addSeekBar(settingsCard, "Taille", 14, 48, preferences.sizeDp) { value ->
            preferences.sizeDp = value
            updatePreview()
        }

        addSeekBar(settingsCard, "Marge", 0, 24, preferences.marginDp) { value ->
            preferences.marginDp = value
            updatePreview()
        }

        val colorsCard = createCard()
        content.addView(colorsCard)
        addSectionTitle(colorsCard, "Couleurs par heure")
        for (hour in 0 until OwlSettings.HOUR_COUNT) {
            addHourRow(colorsCard, hour)
        }

        content.addView(
            TextView(this).apply {
                text = "L’aperçu et les réglages sont appliqués instantanément."
                textSize = 14f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(4), 0, dp(16))
            }
        )

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val resetButton = Button(this).apply {
            text = "Réinitialiser"
            setAllCaps(false)
            setBackgroundResource(R.drawable.bg_secondary_button)
            setTextColor(getColor(R.color.primary))
            setOnClickListener {
                preferences.reset()
                recreate()
            }
        }
        actions.addView(
            resetButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8)
            }
        )
        val closeButton = Button(this).apply {
            text = "Terminé"
            setAllCaps(false)
            setBackgroundResource(R.drawable.bg_primary_button)
            setTextColor(Color.WHITE)
            setOnClickListener { finish() }
        }
        actions.addView(
            closeButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(8)
            }
        )
        content.addView(actions)

        updatePreview()
    }

    override fun onResume() {
        super.onResume()
        registerBatteryReceiver()
        previewHandler.removeCallbacks(previewTicker)
        previewHandler.post(previewTicker)
    }

    override fun onPause() {
        unregisterBatteryReceiver()
        previewHandler.removeCallbacksAndMessages(null)
        previewBlinkVisible = false
        previewVolumeOffset = 0
        previewShaking = false
        super.onPause()
    }

    private fun createCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_settings_card)
            setPadding(dp(16), dp(8), dp(16), dp(16))
            layoutParams = cardLayoutParams()
        }
    }

    private fun cardLayoutParams(): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(0, 0, 0, dp(16))
        }
    }

    private fun addSectionTitle(parent: LinearLayout, label: String) {
        parent.addView(
            TextView(this).apply {
                text = label
                textSize = 20f
                setTextColor(getColor(R.color.text_primary))
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(0, dp(12), 0, dp(8))
            }
        )
    }

    private fun addSwitch(parent: LinearLayout, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(
            TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        row.addView(
            Switch(this).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, value -> onChange(value) }
            }
        )
        parent.addView(row)
    }

    private fun addSpinner(
        parent: LinearLayout,
        label: String,
        labels: Array<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit
    ) {
        parent.addView(
            TextView(this).apply {
                text = label
                textSize = 14f
                setTextColor(getColor(R.color.text_secondary))
                setPadding(0, dp(12), 0, dp(4))
            }
        )
        val spinner = Spinner(this).apply {
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        spinner.setSelection(selectedIndex)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                onSelect(position)
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        parent.addView(
            spinner,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun addSeekBar(
        parent: LinearLayout,
        label: String,
        min: Int,
        max: Int,
        value: Int,
        onChange: (Int) -> Unit
    ) {
        val labelView = TextView(this).apply {
            text = "$label : $value dp"
            textSize = 16f
            setTextColor(getColor(R.color.text_primary))
            setPadding(0, dp(12), 0, 0)
        }
        parent.addView(labelView)
        val seekBar = SeekBar(this).apply {
            this.max = max - min
            progress = value - min
            setPadding(dp(4), 0, dp(4), 0)
        }
        seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val newValue = min + progress
                labelView.text = "$label : $newValue dp"
                if (fromUser) onChange(newValue)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
        parent.addView(
            seekBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
    }

    private fun addHourRow(parent: LinearLayout, hour: Int) {
        addColorRow(
            parent,
            String.format(Locale.getDefault(), "%02d h → %02d h", hour, (hour + 1) % 24),
            preferences.getHourColor(hour)
        ) { color ->
            preferences.setHourColor(hour, color)
        }
    }

    private fun addColorRow(
        parent: LinearLayout,
        label: String,
        initialColor: Int,
        onColorChange: (Int) -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dp(4), 0, dp(4))
        }
        row.addView(
            TextView(this).apply {
                text = label
                textSize = 16f
                setTextColor(getColor(R.color.text_primary))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        var selectedColor = initialColor
        val colorButton = Button(this)
        colorButton.setAllCaps(false)
        colorButton.textSize = 14f
        styleColorButton(colorButton, selectedColor)
        colorButton.setOnClickListener {
            ColorPickerDialog.show(this, selectedColor) { color ->
                selectedColor = color
                onColorChange(color)
                styleColorButton(colorButton, color)
                updatePreview()
            }
        }
        row.addView(colorButton, LinearLayout.LayoutParams(dp(110), dp(48)))
        parent.addView(row)
    }

    private fun styleColorButton(button: Button, color: Int) {
        button.text = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        button.setBackground(
            GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(color)
                setStroke(dp(1), getColor(R.color.input_stroke))
            }
        )
        val luminance = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        button.setTextColor(if (luminance < 160) Color.WHITE else Color.BLACK)
    }

    private fun registerBatteryReceiver() {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(batteryReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(batteryReceiver, filter)
        }
        batteryReceiverRegistered = true
        if (sticky?.action == Intent.ACTION_BATTERY_CHANGED) {
            previewCharging = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        }
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) return
        unregisterReceiver(batteryReceiver)
        batteryReceiverRegistered = false
    }

    private fun updatePreview() {
        if (!::previewBar.isInitialized) return
        val settings = preferences.toSettings()
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        previewBar.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        previewBar.alpha = if (settings.enabled) 1f else 0.45f
        previewClock.text = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
        previewOwl.layoutParams = LinearLayout.LayoutParams(dp(settings.sizeDp), dp(settings.sizeDp)).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginStart = if (settings.placement == OwlPlacement.AFTER) dp(settings.marginDp) else 0
            marginEnd = if (settings.placement == OwlPlacement.BEFORE) dp(settings.marginDp) else 0
        }
        val useCharged = settings.chargingReactionEnabled && previewCharging
        val useBlink = previewBlinkVisible && settings.vibrationReactionEnabled
        getPreviewBitmaps(settings, hour)?.let { bitmaps ->
            previewOwl.setImageBitmap(
                when {
                    useCharged && useBlink -> bitmaps.chargedEyesClosed
                    useCharged -> bitmaps.charged
                    useBlink -> bitmaps.eyesClosed
                    else -> bitmaps.normal
                }
            )
        }
        previewOwl.clearColorFilter()
        val scale = if (useCharged) 1.25f else 1f
        previewOwl.scaleX = scale
        previewOwl.scaleY = scale
        previewOwl.translationX = previewVolumeOffset.toFloat()
        val second = calendar.get(Calendar.SECOND)
        if (!previewShaking) {
            previewOwl.rotation = if (settings.rotationEnabled) {
                (minute + second / 60f) * 6f
            } else {
                0f
            }
        }

        previewBar.removeAllViews()
        if (settings.placement == OwlPlacement.BEFORE) {
            previewBar.addView(previewOwl)
            previewBar.addView(previewClock)
        } else {
            previewBar.addView(previewClock)
            previewBar.addView(previewOwl)
        }
    }

    private fun getPreviewBitmaps(settings: OwlSettings, hour: Int): OwlImages.Bitmaps? {
        val source = previewSource ?: return null
        val hourColor = settings.hourColors[hour]
        if (previewBitmaps == null || previewBitmapHourColor != hourColor ||
            previewBitmapLightningColor != settings.lightningColor
        ) {
            previewBitmaps = OwlImages.create(source, hourColor, settings.lightningColor)
            previewBitmapHourColor = hourColor
            previewBitmapLightningColor = settings.lightningColor
        }
        return previewBitmaps
    }

    private fun shakePreviewOwl() {
        previewShaking = true
        val baseRotation = previewOwl.rotation
        val deltas = floatArrayOf(12f, -12f, 8f, -8f, 0f)
        deltas.forEachIndexed { index, delta ->
            previewHandler.postDelayed({ previewOwl.rotation = baseRotation + delta }, (index * 60).toLong())
        }
        previewHandler.postDelayed({
            previewShaking = false
            previewOwl.rotation = baseRotation
        }, 320)
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
