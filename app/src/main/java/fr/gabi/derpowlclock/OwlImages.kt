package fr.gabi.derpowlclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

object OwlImages {
    fun eyesClosed(source: Bitmap): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(result)
        val scaleX = source.width / 192f
        val scaleY = source.height / 192f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = 6f * scaleX
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(58f * scaleX, 24f * scaleY, 73f * scaleX, 24f * scaleY, paint)
        canvas.drawLine(134f * scaleX, 16f * scaleY, 148f * scaleX, 16f * scaleY, paint)
        return result
    }

    fun charged(source: Bitmap): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(result)
        val scaleX = source.width / 192f
        val scaleY = source.height / 192f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(255, 210, 0)
            style = Paint.Style.FILL
        }
        val path = Path().apply {
            moveTo(160f * scaleX, 20f * scaleY)
            lineTo(145f * scaleX, 55f * scaleY)
            lineTo(160f * scaleX, 55f * scaleY)
            lineTo(145f * scaleX, 90f * scaleY)
            lineTo(180f * scaleX, 45f * scaleY)
            lineTo(163f * scaleX, 45f * scaleY)
            lineTo(178f * scaleX, 20f * scaleY)
            close()
        }
        canvas.drawPath(path, paint)
        return result
    }
}
