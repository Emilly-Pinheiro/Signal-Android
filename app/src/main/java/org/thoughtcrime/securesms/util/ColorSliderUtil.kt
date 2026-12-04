/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt
import androidx.annotation.Dimension
import org.signal.core.ui.util.ViewUtil
import org.signal.core.util.Util

private const val DEFAULT_MAX_HUE = 360

/**
 * Computes perceptual HSL lightness curve across the 0..360 hue range used by color slider bars.
 */
fun calculateHslLightness(hue: Float, valueFor60To80: Float = 0.3f): Float {
  val point1 = PointF()
  val point2 = PointF()

  if (hue >= 0f && hue < 60f) {
    point1.set(0f, 0.45f)
    point2.set(60f, valueFor60To80)
  } else if (hue >= 60f && hue < 180f) {
    return valueFor60To80
  } else if (hue >= 180f && hue < 240f) {
    point1.set(180f, valueFor60To80)
    point2.set(240f, 0.5f)
  } else if (hue >= 240f && hue < 300f) {
    point1.set(240f, 0.5f)
    point2.set(300f, 0.4f)
  } else if (hue >= 300f && hue < 360f) {
    point1.set(300f, 0.4f)
    point2.set(360f, 0.45f)
  } else {
    return 0.45f
  }

  return interpolateLinear(point1, point2, hue)
}

private fun interpolateLinear(point1: PointF, point2: PointF, x: Float): Float {
  return ((point1.y * (point2.x - x)) + (point2.y * (x - point1.x))) / (point2.x - point1.x)
}

/**
 * Maps a numeric slider position in `0..max` onto the hue range `0..maxHue`.
 */
fun Number.toHue(max: Number, maxHue: Int = DEFAULT_MAX_HUE): Float {
  return Util.clamp(toFloat() * (maxHue / max.toFloat()), 0f, maxHue.toFloat())
}

/**
 * Decorates a [Drawable] with pill-shaped rounded clipping and an optional outline stroke for use
 * as a color [android.widget.SeekBar] progress track.
 */
fun Drawable.forColorSeekBar(
  @Dimension(unit = Dimension.DP) insetHeightDp: Int,
  strokePaint: Paint? = null
): Drawable {
  val height: Int = ViewUtil.dpToPx(insetHeightDp)
  val radii: FloatArray = FloatArray(8) { 50f }
  val bounds = RectF()
  val clipPath = Path()

  return customizeOnDraw { wrapped, canvas ->
    canvas.save()
    bounds.set(this.bounds)
    bounds.inset(0f, (height / 2f) + 1)

    clipPath.rewind()
    clipPath.addRoundRect(bounds, radii, Path.Direction.CW)

    if (strokePaint != null) {
      canvas.drawPath(clipPath, strokePaint)
    }
    canvas.clipPath(clipPath)
    wrapped.draw(canvas)
    canvas.restore()
  }
}

/**
 * Circular thumb [Drawable] with a configurable border and inner fill color for color sliders.
 */
class ColorSliderThumbDrawable(
  @ColorInt borderColor: Int,
  @Dimension(unit = Dimension.DP) thumbInnerSizeDp: Int,
  @Dimension(unit = Dimension.DP) thumbMarginDp: Int
) : Drawable() {

  private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = borderColor
  }

  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.TRANSPARENT
  }

  private val borderWidth: Int = ViewUtil.dpToPx(thumbMarginDp)
  private val thumbInnerSize: Int = ViewUtil.dpToPx(thumbInnerSizeDp)
  private val innerRadius: Float = thumbInnerSize / 2f
  private val thumbSize: Float = (thumbInnerSize + borderWidth).toFloat()
  private val thumbRadius: Float = thumbSize / 2f

  override fun getIntrinsicHeight(): Int = ViewUtil.dpToPx(48)

  override fun getIntrinsicWidth(): Int = ViewUtil.dpToPx(48)

  fun setColor(@ColorInt color: Int) {
    paint.color = color
    invalidateSelf()
  }

  override fun draw(canvas: Canvas) {
    canvas.drawCircle(
      (bounds.width() / 2f) + bounds.left,
      (bounds.height() / 2f) + bounds.top,
      thumbRadius,
      borderPaint
    )
    canvas.drawCircle(
      (bounds.width() / 2f) + bounds.left,
      (bounds.height() / 2f) + bounds.top,
      innerRadius,
      paint
    )
  }

  override fun setAlpha(alpha: Int) = Unit

  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSPARENT
}
