package org.signal.imageeditor.core.stickers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.text.TextPaint
import android.text.format.DateFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

/**
 * Animatable drawable of a digital clock. You can set a time, or start the animation to animate
 * the current time. Supports 12/24 hr time.
 */
class DigitalClockStickerDrawable(
  context: Context,
  displayStyle: Style = Style.LIGHT_NO_BG
) : ClockStickerDrawable<DigitalClockStickerDrawable.Style>(context, displayStyle) {

  companion object {
    private const val BG_PADDING = 40f
    private const val BG_CORNER_RADIUS = 40f
    private const val AM_PM_SPACING = 7f
    private const val LIGHT_BG_COLOR = 0x66FFFFFF
    private const val DARK_BG_COLOR = 0x66000000
    private const val RED_TEXT_COLOR = 0xFFFF4747.toInt()
    private const val TIME_TEXT_SIZE = 204f
    private const val AM_PM_TEXT_SIZE = 50f

    /** Box dimensions that wrap the sticker. Dimensions are relative to this value from designs.  */
    private const val STICKER_BOX_SIZE = 512f

    /** Additional scaling factor as sticker is still small within the box */
    private const val STICKER_SCALING_ADJUSTMENT = 1.2f
  }

  private val ampmTypeface = Typeface.createFromAsset(context.assets, "fonts/Inter-Medium.otf")
  private val digitTypeface = Typeface.createFromAsset(context.assets, "fonts/Hatsuishi-Regular.otf")

  private var wrapped = false
  private var scale = 1f

  private val digitPaint = TextPaint().apply {
    this.typeface = digitTypeface
    this.textSize = TIME_TEXT_SIZE
    this.textAlign = Paint.Align.LEFT
    this.color = Color.WHITE
  }

  private val ampmPaint = TextPaint().apply {
    this.typeface = ampmTypeface
    this.textSize = AM_PM_TEXT_SIZE
    this.textAlign = Paint.Align.LEFT
    this.color = Color.WHITE
  }

  private val bgPaint = Paint().apply {
    color = Color.WHITE
  }

  init {
    setStyle(displayStyle)
  }

  override fun drawClock(canvas: Canvas, now: LocalDateTime) {
    val centerX = bounds.exactCenterX()
    val centerY = bounds.exactCenterY()

    val timeMetrics = digitPaint.fontMetrics
    val is24Hours = DateFormat.is24HourFormat(context)
    val timeHeight = timeMetrics.bottom + timeMetrics.top + timeMetrics.leading
    val baseline = centerY - timeHeight / 2f
    if (is24Hours) {
      digitPaint.textAlign = Paint.Align.CENTER
      val timeStr = getHoursString(now)
      val width = digitPaint.measureText(timeStr)
      if (wrapped) {
        drawBackgroundBox(canvas, centerX, baseline, width, timeMetrics)
      }
      canvas.drawText(timeStr, centerX, baseline, digitPaint)
    } else {
      digitPaint.textAlign = Paint.Align.LEFT
      val timeStr = getHoursString(now)
      val timeWidth = digitPaint.measureText(timeStr)
      val amPmStr = getAmPmString(now)
      val amPmWidth = ampmPaint.measureText(amPmStr)
      val ampmSpacing = AM_PM_SPACING * scale
      val totalWidth = timeWidth + amPmWidth + ampmSpacing

      if (wrapped) {
        drawBackgroundBox(canvas, centerX, baseline, totalWidth, timeMetrics)
      }

      canvas.drawText(timeStr, centerX - totalWidth / 2f, baseline, digitPaint)
      canvas.drawText(amPmStr, centerX + ampmSpacing + timeWidth - (totalWidth / 2f), baseline, ampmPaint)
    }
  }

  private fun drawBackgroundBox(
    canvas: Canvas,
    centerX: Float,
    baseline: Float,
    contentWidth: Float,
    timeMetrics: Paint.FontMetrics
  ) {
    val bgPadding = getBgPadding()
    val bgCornerRadius = getBgCornerRadius()
    canvas.drawRoundRect(
      centerX - contentWidth / 2f - bgPadding,
      baseline + timeMetrics.top - bgPadding,
      centerX + contentWidth / 2f + bgPadding,
      baseline + timeMetrics.bottom + bgPadding,
      bgCornerRadius,
      bgCornerRadius,
      bgPaint
    )
  }

  fun nextStyle() {
    setStyle(getStyle().next())
  }

  override fun applyStyle(style: Style) {
    digitPaint.color = style.textColor
    ampmPaint.color = style.textColor
    style.backgroundColor?.let { bgPaint.color = it }
    wrapped = style.backgroundColor != null
  }

  private fun getBgPadding(): Float {
    return BG_PADDING * scale
  }

  private fun getBgCornerRadius(): Float {
    return BG_CORNER_RADIUS * scale
  }

  private fun getAmPmString(time: LocalDateTime): String {
    return DateTimeFormatter.ofPattern("a", Locale.getDefault()).format(time)
  }

  private fun getHoursString(time: LocalDateTime): String {
    return if (!DateFormat.is24HourFormat(context)) {
      DateTimeFormatter.ofPattern("h:mm", Locale.getDefault()).format(time)
    } else {
      DateTimeFormatter.ofPattern("H:mm", Locale.getDefault()).format(time)
    }
  }

  override fun onBoundsChange(bounds: Rect) {
    val dimension = min(bounds.width(), bounds.height())
    scale = (dimension / STICKER_BOX_SIZE) * STICKER_SCALING_ADJUSTMENT
    digitPaint.textSize = scale * TIME_TEXT_SIZE
    ampmPaint.textSize = scale * AM_PM_TEXT_SIZE
  }

  enum class Style(
    override val type: Int,
    internal val textColor: Int,
    internal val backgroundColor: Int?
  ) : ClockStickerStyle<Style> {
    LIGHT_NO_BG(0, Color.WHITE, null),
    DARK_NO_BG(1, Color.BLACK, null),
    LIGHT(2, Color.WHITE, LIGHT_BG_COLOR),
    DARK(3, Color.WHITE, DARK_BG_COLOR),
    DARK_WITH_RED_TEXT(4, RED_TEXT_COLOR, DARK_BG_COLOR);

    override fun next(): Style {
      return entries[(ordinal + 1) % entries.size]
    }

    companion object {
      fun fromType(type: Int) = entries.first { it.type == type }
    }
  }
}
