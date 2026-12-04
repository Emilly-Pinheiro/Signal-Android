package org.thoughtcrime.securesms.scribbles

import android.animation.FloatEvaluator
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.SeekBar
import androidx.annotation.ColorInt
import androidx.appcompat.widget.AppCompatSeekBar
import androidx.core.graphics.ColorUtils
import org.signal.core.ui.util.ViewUtil
import org.thoughtcrime.securesms.util.ColorSliderThumbDrawable
import org.thoughtcrime.securesms.util.calculateHslLightness
import org.thoughtcrime.securesms.util.forColorSeekBar
import org.thoughtcrime.securesms.util.toHue

/**
 * One stop shop to turn an AppCompatSeekBar into an HSV Color Slider.
 */
object HSVColorSlider {

  private const val MAX_HUE = 360
  private const val COLOR_DIVISIONS = 1023
  private const val BLACK_DIVISIONS = 175
  private const val WHITE_DIVISIONS = 125
  private const val MAX_SEEK_DIVISIONS = COLOR_DIVISIONS + BLACK_DIVISIONS + WHITE_DIVISIONS
  private const val STANDARD_LIGHTNESS = 0.4f
  private val EVALUATOR = FloatEvaluator()

  private val colors: IntArray = (0..BLACK_DIVISIONS).map { value ->
    ColorUtils.HSLToColor(
      floatArrayOf(
        MAX_HUE.toFloat(),
        1f,
        value / BLACK_DIVISIONS.toFloat() * STANDARD_LIGHTNESS
      )
    )
  }.toIntArray() + (0..COLOR_DIVISIONS).map { hue ->
    ColorUtils.HSLToColor(
      floatArrayOf(
        hue.toHue(COLOR_DIVISIONS),
        1f,
        calculateHslLightness(hue.toFloat(), STANDARD_LIGHTNESS)
      )
    )
  }.toIntArray() + (0..WHITE_DIVISIONS).map { value ->
    ColorUtils.HSLToColor(
      floatArrayOf(
        COLOR_DIVISIONS.toHue(COLOR_DIVISIONS),
        1f,
        EVALUATOR.evaluate(value / WHITE_DIVISIONS.toFloat(), calculateHslLightness(COLOR_DIVISIONS.toFloat(), STANDARD_LIGHTNESS), 1f)
      )
    )
  }.toIntArray()

  @ColorInt
  fun getLastColor(): Int {
    return colors.last()
  }

  fun AppCompatSeekBar.getColor(): Int {
    return colors[progress]
  }

  fun AppCompatSeekBar.setColor(color: Int) {
    val index = colors.indexOf(color)
    progress = if (index >= 0) {
      index
    } else {
      0
    }
  }

  fun AppCompatSeekBar.setUpForColor(
    @ColorInt thumbBorderColor: Int,
    onColorChanged: (Int) -> Unit,
    onDragStart: () -> Unit,
    onDragEnd: () -> Unit
  ) {
    max = MAX_SEEK_DIVISIONS
    thumb = createThumbDrawable(thumbBorderColor)
    progressDrawable = createColorProgressDrawable()
    setOnSeekBarChangeListener(
      object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
          val color = colors[progress]
          (thumb as ColorSliderThumbDrawable).setColor(color)
          onColorChanged(color)
        }

        override fun onStartTrackingTouch(seekBar: SeekBar?) {
          onDragStart()
        }

        override fun onStopTrackingTouch(seekBar: SeekBar?) {
          onDragEnd()
        }
      }
    )

    progress = BLACK_DIVISIONS + 1
    (thumb as ColorSliderThumbDrawable).setColor(colors[progress])
  }

  fun createThumbDrawable(@ColorInt borderColor: Int): Drawable {
    return ColorSliderThumbDrawable(
      borderColor = borderColor,
      thumbInnerSizeDp = 8,
      thumbMarginDp = 24
    )
  }

  private fun createColorProgressDrawable(): Drawable {
    val strokePaint = Paint().apply {
      color = Color.WHITE
      style = Paint.Style.STROKE
      strokeWidth = ViewUtil.dpToPx(4).toFloat()
    }
    return GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, colors).forColorSeekBar(
      insetHeightDp = 1,
      strokePaint = strokePaint
    )
  }
}
