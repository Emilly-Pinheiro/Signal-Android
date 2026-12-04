package org.signal.imageeditor.core.stickers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import org.signal.imageeditor.R
import java.time.LocalDateTime
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Animatable drawable of an analog clock. You can set a time, or start the animation to animate
 * the current time.
 */
class AnalogClockStickerDrawable(context: Context) : ClockStickerDrawable<AnalogClockStickerDrawable.Style>(context, Style.STANDARD) {

  private lateinit var clockFace: Drawable
  private lateinit var minuteHand: Drawable
  private lateinit var hourHand: Drawable
  private var clockCenter: Drawable? = null

  /** Percentage of hour hand height that should shoot past the center point **/
  private var hourOffset = 0f

  /** Percentage of minute hand height that should shoot past the center point **/
  private var minuteOffset = 0f

  init {
    applyStyle(Style.STANDARD)
  }

  override fun drawClock(canvas: Canvas, now: LocalDateTime) {
    clockFace.draw(canvas)

    val hourDeg = computeHourRotationDeg(now)
    val minuteDeg = computeMinuteRotationDeg(now)

    canvas.save()
    canvas.rotate(hourDeg, bounds.exactCenterX(), bounds.exactCenterY())
    hourHand.draw(canvas)
    canvas.restore()

    canvas.save()
    canvas.rotate(minuteDeg, bounds.exactCenterX(), bounds.exactCenterY())
    minuteHand.draw(canvas)
    canvas.restore()

    clockCenter?.draw(canvas)
  }

  fun nextFace() {
    setStyle(getStyle().next())
  }

  override fun applyStyle(style: Style) {
    clockFace = AppCompatResources.getDrawable(context, style.faceRes)!!
    minuteHand = AppCompatResources.getDrawable(context, style.minuteHandRes)!!
    hourHand = AppCompatResources.getDrawable(context, style.hourHandRes)!!
    clockCenter = style.centerCoverRes?.let { AppCompatResources.getDrawable(context, it) }

    hourOffset = style.hourOffset
    minuteOffset = style.minuteOffset
  }

  override fun onBoundsChange(bounds: Rect) {
    val dimen = min(bounds.width(), bounds.height())
    val scale: Float = dimen.toFloat() / clockFace.intrinsicWidth.toFloat()
    val centerX = bounds.centerX()
    val centerY = bounds.centerY()

    val hourW = (hourHand.intrinsicWidth * scale).roundToInt()
    val hourH = (hourHand.intrinsicHeight * scale).roundToInt()

    val minuteW = (minuteHand.intrinsicWidth * scale).roundToInt()
    val minuteH = (minuteHand.intrinsicHeight * scale).roundToInt()

    if (bounds.width() > bounds.height()) {
      val diff = (bounds.width() - bounds.height()) / 2
      clockFace.setBounds(bounds.left + diff, bounds.top, bounds.right - diff, bounds.bottom)
    } else {
      val diff = (bounds.height() - bounds.width()) / 2
      clockFace.setBounds(bounds.left, bounds.top - diff, bounds.right, bounds.bottom + diff)
    }
    val hourVertical = (hourH * hourOffset).roundToInt()
    val minuteVertical = (minuteH * minuteOffset).roundToInt()
    hourHand.setBounds(centerX - hourW / 2, (centerY - hourH + hourVertical), centerX + hourW / 2, centerY + hourVertical)
    minuteHand.setBounds(centerX - minuteW / 2, (centerY - minuteH + minuteVertical), centerX + minuteW / 2, centerY + minuteVertical)

    val centerVal = clockCenter
    if (centerVal != null) {
      val centerW = (centerVal.intrinsicWidth * scale).roundToInt()
      val centerH = (centerVal.intrinsicHeight * scale).roundToInt()

      centerVal.setBounds(centerX - centerW / 2, centerY - centerH / 2, centerX + centerW / 2, centerY + centerH / 2)
    }
  }

  override fun getIntrinsicWidth(): Int {
    return clockFace.intrinsicWidth
  }

  override fun getIntrinsicHeight(): Int {
    return clockFace.intrinsicHeight
  }

  private fun computeHourRotationDeg(localDateTime: LocalDateTime): Float {
    val hour = localDateTime.hour % 12
    val minute = localDateTime.minute
    val seconds = localDateTime.second

    return 360f * (hour + (minute / 60f) + (seconds / 3600f)) / 12f
  }

  private fun computeMinuteRotationDeg(localDateTime: LocalDateTime): Float {
    val minute = localDateTime.minute
    val seconds = localDateTime.second

    return 360f * (minute + (seconds / 60f)) / 60f
  }

  enum class Style(
    override val type: Int,
    @DrawableRes internal val faceRes: Int,
    @DrawableRes internal val minuteHandRes: Int,
    @DrawableRes internal val hourHandRes: Int,
    @DrawableRes internal val centerCoverRes: Int?,
    internal val hourOffset: Float,
    internal val minuteOffset: Float
  ) : ClockStickerStyle<Style> {
    STANDARD(0, R.drawable.clock_face_1, R.drawable.clock_minute_hand_1, R.drawable.clock_hour_hand_1, null, 0.28f, 0.2f),
    BLOCKY(1, R.drawable.clock_face_2, R.drawable.clock_minute_hand_2, R.drawable.clock_hour_hand_2, null, 0.238f, 0.1623f),
    LIGHT(2, R.drawable.clock_face_3, R.drawable.clock_minute_hand_3, R.drawable.clock_hour_hand_3, null, 0f, 0f),
    GREEN(3, R.drawable.clock_face_4, R.drawable.clock_minute_hand_4, R.drawable.clock_hour_hand_4, R.drawable.clock_center_cover_4, 0f, 0f);

    override fun next(): Style {
      return entries[(ordinal + 1) % entries.size]
    }

    companion object {
      fun fromType(type: Int) = entries.first { it.type == type }
    }
  }
}
