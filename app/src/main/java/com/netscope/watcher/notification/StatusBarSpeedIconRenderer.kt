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

        val maxWidth = ICON_SIZE_PX - HORIZONTAL_PADDING_PX

        val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = condensedBold
            textAlign = Paint.Align.CENTER
            textSize = fitTextSize(
                paint = this,
                text = unitText,
                startSize = UNIT_MAX_TEXT_SIZE,
                minSize = UNIT_MIN_TEXT_SIZE,
                maxWidth = maxWidth
            )
        }
        val unitBounds = Rect()
        unitPaint.getTextBounds(unitText, 0, unitText.length, unitBounds)

        val maxValueHeight = (ICON_SIZE_PX - 2f * VERTICAL_PADDING_PX - LINE_GAP_PX - unitBounds.height())
            .coerceAtLeast(VALUE_MIN_TEXT_SIZE * 0.6f)

        val valueBounds = Rect()
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = condensedBold
            textAlign = Paint.Align.CENTER
        }
        fitValuePaint(
            paint = valuePaint,
            text = valueText,
            maxWidth = maxWidth,
            maxHeight = maxValueHeight,
            outBounds = valueBounds
        )

        val totalHeight = valueBounds.height() + LINE_GAP_PX + unitBounds.height()
        val top = (ICON_SIZE_PX - totalHeight) / 2f
        val centerX = ICON_SIZE_PX / 2f

        val valueBaseline = top - valueBounds.top
        val unitBaseline = top + valueBounds.height() + LINE_GAP_PX - unitBounds.top

        canvas.drawText(valueText, centerX, valueBaseline, valuePaint)
        canvas.drawText(unitText, centerX, unitBaseline, unitPaint)

        val icon = IconCompat.createWithBitmap(bitmap)
        cachedKey = key
        cachedIcon = icon
        return icon
    }

    private fun fitValuePaint(
        paint: Paint,
        text: String,
        maxWidth: Float,
        maxHeight: Float,
        outBounds: Rect
    ) {
        var size = VALUE_MAX_TEXT_SIZE
        while (size >= VALUE_MIN_TEXT_SIZE) {
            paint.textScaleX = 1f
            paint.textSize = size
            paint.getTextBounds(text, 0, text.length, outBounds)
            val width = maxOf(paint.measureText(text), outBounds.width().toFloat())
            if (outBounds.height() <= maxHeight) {
                if (width <= maxWidth) {
                    return
                }
                val scaleX = maxWidth / width
                if (scaleX >= VALUE_MIN_SCALE_X) {
                    paint.textScaleX = scaleX
                    paint.getTextBounds(text, 0, text.length, outBounds)
                    return
                }
            }
            size -= 1f
        }
        paint.textScaleX = 1f
        paint.textSize = VALUE_MIN_TEXT_SIZE
        paint.getTextBounds(text, 0, text.length, outBounds)
        val width = maxOf(paint.measureText(text), outBounds.width().toFloat())
        if (width > maxWidth && width > 0f) {
            paint.textScaleX = (maxWidth / width).coerceAtLeast(VALUE_MIN_SCALE_X)
            paint.getTextBounds(text, 0, text.length, outBounds)
        }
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
            size -= 1f
            paint.textSize = size
        }
        return size
    }

    private companion object {
        const val ICON_SIZE_PX = 96
        const val HORIZONTAL_PADDING_PX = 2f
        const val VERTICAL_PADDING_PX = 1f
        const val LINE_GAP_PX = 4f
        const val VALUE_MAX_TEXT_SIZE = 80f
        const val VALUE_MIN_TEXT_SIZE = 40f
        const val VALUE_MIN_SCALE_X = 0.80f
        const val UNIT_MAX_TEXT_SIZE = 36f
        const val UNIT_MIN_TEXT_SIZE = 24f
    }
}
