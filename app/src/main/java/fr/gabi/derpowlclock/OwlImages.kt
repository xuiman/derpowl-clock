package fr.gabi.derpowlclock

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff

object OwlImages {
    data class Bitmaps(
        val normal: Bitmap,
        val eyesClosed: Bitmap,
        val charged: Bitmap,
        val chargedEyesClosed: Bitmap
    )

    fun create(source: Bitmap, hourColor: Int, lightningColor: Int): Bitmaps {
        val normal = tint(source, hourColor)
        val charged = charged(normal, lightningColor)
        return Bitmaps(
            normal = normal,
            eyesClosed = eyesClosed(normal, hourColor),
            charged = charged,
            chargedEyesClosed = eyesClosed(charged, hourColor)
        )
    }

    private fun tint(source: Bitmap, color: Int): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        Canvas(result).drawColor(color, PorterDuff.Mode.SRC_IN)
        return result
    }

    private fun eyesClosed(source: Bitmap, color: Int): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(result)
        val scaleX = source.width / 192f
        val scaleY = source.height / 192f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = 6f * scaleX
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(58f * scaleX, 24f * scaleY, 73f * scaleX, 24f * scaleY, paint)
        canvas.drawLine(134f * scaleX, 16f * scaleY, 148f * scaleX, 16f * scaleY, paint)
        return result
    }

    private fun charged(source: Bitmap, lightningColor: Int): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
        val canvas = Canvas(result)
        val scaleX = source.width / 192f
        val scaleY = source.height / 192f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lightningColor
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
        canvas.save()
        canvas.translate(6f * scaleX, 0f)
        canvas.drawPath(path, paint)
        canvas.restore()
        return result
    }
}
