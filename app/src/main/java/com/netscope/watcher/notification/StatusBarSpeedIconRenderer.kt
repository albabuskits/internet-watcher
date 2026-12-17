package com.netscope.watcher.notification

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.graphics.drawable.IconCompat
import com.netscope.watcher.domain.model.SpeedUnit
import com.netscope.watcher.domain.util.ByteFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Renders a high-contrast monochrome speed badge (value on top, unit below) as
 * an [IconCompat] bitmap for NotificationCompat.Builder.setSmallIcon so the
 * live internet speed number is visible in the top status bar even when the
 * notification shade is closed.
 */
@Singleton
class StatusBarSpeedIconRenderer @Inject constructor() {

    private var cachedKey: String? = null
    private var cachedIcon: IconCompat? = null

    private val condensedBold: Typeface =
        Typeface.create("sans-serif-condensed", Typeface.BOLD)

    @Synchronized
    fun render(bytesPerSecond: Long, speedUnit: SpeedUnit): IconCompat {
        val (valueText, unitText) = ByteFormatter.formatCompactSpeedParts(bytesPerSecond, speedUnit)
        val key = "$valueText|$unitText"
        cachedIcon?.let { existing ->
            if (cachedKey == key) return existing
        }

        val bitmap = Bitmap.createBitmap(ICON_SIZE_PX, ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = condensedBold
            textAlign = Paint.Align.CENTER
            textSize = fitTextSize(
                paint = this,
                text = valueText,
                startSize = VALUE_MAX_TEXT_SIZE,
                minSize = VALUE_MIN_TEXT_SIZE,
                maxWidth = ICON_SIZE_PX - HORIZONTAL_PADDING_PX
            )
        }

        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = condensedBold
            textAlign = Paint.Align.CENTER
            textSize = fitTextSize(
                paint = this,
                text = unitText,
                startSize = UNIT_MAX_TEXT_SIZE,
                minSize = UNIT_MIN_TEXT_SIZE,
                maxWidth = ICON_SIZE_PX - HORIZONTAL_PADDING_PX
            )
        }

        val valueBounds = Rect()
        valuePaint.getTextBounds(valueText, 0, valueText.length, valueBounds)
        val unitBounds = Rect()
        unitPaint.getTextBounds(unitText, 0, unitText.length, unitBounds)

        val centerX = ICON_SIZE_PX / 2f
        val topSlotCenterY = ICON_SIZE_PX * 0.34f
        val bottomSlotCenterY = ICON_SIZE_PX * 0.78f

        val valueBaseline = topSlotCenterY + (valueBounds.height() / 2f) - valueBounds.bottom
        val unitBaseline = bottomSlotCenterY + (unitBounds.height() / 2f) - unitBounds.bottom

        canvas.drawText(valueText, centerX, valueBaseline, valuePaint)
        canvas.drawText(unitText, centerX, unitBaseline, unitPaint)

        val icon = IconCompat.createWithBitmap(bitmap)
        cachedKey = key
        cachedIcon = icon
        return icon
    }

    private fun fitTextSize(
        paint: Paint,
        text: String,
        startSize: Float,
        minSize: Float,
        maxWidth: Float
    ): Float {
        var size = startSize
        paint.textSize = size
        while (paint.measureText(text) > maxWidth && size > minSize) {
            size -= 2f
            paint.textSize = size
        }
        return size
    }

    private companion object {
        const val ICON_SIZE_PX = 96
        const val HORIZONTAL_PADDING_PX = 4f
        const val VALUE_MAX_TEXT_SIZE = 56f
        const val VALUE_MIN_TEXT_SIZE = 28f
        const val UNIT_MAX_TEXT_SIZE = 32f
        const val UNIT_MIN_TEXT_SIZE = 20f
    }
}
