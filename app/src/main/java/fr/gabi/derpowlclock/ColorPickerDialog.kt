package fr.gabi.derpowlclock

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

object ColorPickerDialog {
    fun show(context: Context, initialColor: Int, onColorSelected: (Int) -> Unit) {
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 8))
        }
        val preview = View(context)
        preview.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(context, 48)
        )
        content.addView(preview)

        fun addChannel(label: String, value: Int): SeekBar {
            content.addView(
                TextView(context).apply {
                    text = label
                    setPadding(0, dp(context, 12), 0, 0)
                }
            )
            val seekBar = SeekBar(context).apply {
                max = 255
                progress = value
            }
            content.addView(
                seekBar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            return seekBar
        }

        val red = addChannel("Rouge", Color.red(initialColor))
        val green = addChannel("Vert", Color.green(initialColor))
        val blue = addChannel("Bleu", Color.blue(initialColor))

        fun selectedColor(): Int {
            return Color.rgb(red.progress, green.progress, blue.progress)
        }

        fun refreshPreview() {
            preview.setBackgroundColor(selectedColor())
        }

        val listener = object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                refreshPreview()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit

            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        }
        listOf(red, green, blue).forEach { it.setOnSeekBarChangeListener(listener) }
        refreshPreview()

        AlertDialog.Builder(context)
            .setTitle("Choisir la couleur")
            .setView(content)
            .setPositiveButton("Valider") { _, _ -> onColorSelected(selectedColor()) }
            .setNegativeButton("Annuler", null)
            .show()
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }
}
