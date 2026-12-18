package fr.gabi.derpowlclock

import android.app.Activity
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.PorterDuff
import android.os.Bundle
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        preferences = OwlPreferences(this)
        title = "DerpOwl Clock"

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
        }
        val scroll = ScrollView(this)
        scroll.addView(
            content,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        setContentView(scroll)

        content.addView(
            TextView(this).apply {
                text = "Aperçu instantané"
                textSize = 22f
                gravity = Gravity.CENTER
            }
        )

        previewBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(Color.rgb(32, 32, 32))
        }
        previewClock = TextView(this).apply {
            textSize = 18f
            setTextColor(Color.WHITE)
        }
        previewOwl = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        assets.open("owl_status.png").use { stream ->
            previewOwl.setImageBitmap(BitmapFactory.decodeStream(stream))
        }
        content.addView(
            previewBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        addSwitch(content, "Activer la chouette", preferences.enabled) { value ->
            preferences.enabled = value
            updatePreview()
        }

        addSpinner(
            content,
            "Horloge ciblée",
            arrayOf("Gauche de l’écran", "Droite de l’écran", "Les deux", "Aucune"),
            preferences.target.ordinal
        ) { index ->
            preferences.target = OwlTarget.values()[index]
            updatePreview()
        }

        addSpinner(
            content,
            "Position de la chouette",
            arrayOf("À gauche de l’horloge", "À droite de l’horloge"),
            preferences.placement.ordinal
        ) { index ->
            preferences.placement = OwlPlacement.values()[index]
            updatePreview()
        }

        addSwitch(content, "Rotation selon les minutes", preferences.rotationEnabled) { value ->
            preferences.rotationEnabled = value
            updatePreview()
        }

        addSeekBar(content, "Taille", 14, 48, preferences.sizeDp) { value ->
            preferences.sizeDp = value
            updatePreview()
        }

        addSeekBar(content, "Marge", 0, 24, preferences.marginDp) { value ->
            preferences.marginDp = value
            updatePreview()
        }

        addSectionTitle(content, "Couleurs par heure")
        for (hour in 0 until OwlSettings.HOUR_COUNT) {
            addHourRow(content, hour)
        }

        content.addView(
            TextView(this).apply {
                text = "L’aperçu est instantané ; sur le téléphone, les changements sont appliqués au prochain rafraîchissement de l’horloge."
                setPadding(0, dp(16), 0, dp(8))
            }
        )

        val resetButton = Button(this).apply {
            text = "Réinitialiser"
            setOnClickListener {
                preferences.reset()
                recreate()
            }
        }
        content.addView(
            resetButton,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        updatePreview()
    }

    private fun addSectionTitle(parent: LinearLayout, label: String) {
        parent.addView(
            TextView(this).apply {
                text = label
                textSize = 20f
                setPadding(0, dp(20), 0, dp(8))
            }
        )
    }

    private fun addSwitch(parent: LinearLayout, label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(
            TextView(this).apply {
                text = label
                textSize = 16f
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
                textSize = 16f
                setPadding(0, dp(16), 0, dp(4))
            }
        )
        val spinner = Spinner(this)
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
            setPadding(0, dp(12), 0, 0)
        }
        parent.addView(labelView)
        val seekBar = SeekBar(this).apply {
            this.max = max - min
            progress = value - min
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
                text = String.format(Locale.getDefault(), "%02d h → %02d h", hour, (hour + 1) % 24)
                textSize = 16f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        val colorButton = Button(this)
        styleColorButton(colorButton, preferences.getHourColor(hour))
        colorButton.setOnClickListener {
            ColorPickerDialog.show(this, preferences.getHourColor(hour)) { color ->
                preferences.setHourColor(hour, color)
                styleColorButton(colorButton, color)
                updatePreview()
            }
        }
        row.addView(colorButton, LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT))
        parent.addView(row)
    }

    private fun styleColorButton(button: Button, color: Int) {
        button.text = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
        button.setBackgroundColor(color)
        val luminance = 0.299 * Color.red(color) + 0.587 * Color.green(color) + 0.114 * Color.blue(color)
        button.setTextColor(if (luminance < 160) Color.WHITE else Color.BLACK)
    }

    private fun updatePreview() {
        if (!::previewBar.isInitialized) return
        val settings = preferences.toSettings()
        val calendar = Calendar.getInstance()
        val hour = calendar.get(Calendar.HOUR_OF_DAY)
        val minute = calendar.get(Calendar.MINUTE)
        val horizontalGravity = when (settings.target) {
            OwlTarget.RIGHT -> Gravity.END
            OwlTarget.BOTH -> Gravity.CENTER_HORIZONTAL
            else -> Gravity.START
        }

        previewBar.gravity = horizontalGravity or Gravity.CENTER_VERTICAL
        previewBar.alpha = if (settings.enabled && settings.target != OwlTarget.NONE) 1f else 0.45f
        previewClock.text = String.format(Locale.getDefault(), "%02d:%02d", hour, minute)
        previewOwl.layoutParams = LinearLayout.LayoutParams(dp(settings.sizeDp), dp(settings.sizeDp)).apply {
            gravity = Gravity.CENTER_VERTICAL
            marginStart = if (settings.placement == OwlPlacement.AFTER) dp(settings.marginDp) else 0
            marginEnd = if (settings.placement == OwlPlacement.BEFORE) dp(settings.marginDp) else 0
        }
        previewOwl.rotation = if (settings.rotationEnabled) minute * 6f else 0f
        previewOwl.setColorFilter(settings.hourColors[hour], PorterDuff.Mode.SRC_IN)

        previewBar.removeAllViews()
        if (settings.placement == OwlPlacement.BEFORE) {
            previewBar.addView(previewOwl)
            previewBar.addView(previewClock)
        } else {
            previewBar.addView(previewClock)
            previewBar.addView(previewOwl)
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }
}
