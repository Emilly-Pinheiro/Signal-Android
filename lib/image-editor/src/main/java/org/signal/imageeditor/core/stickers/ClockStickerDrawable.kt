/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.imageeditor.core.stickers

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import org.signal.core.util.toLocalDateTime
import java.time.LocalDateTime

/**
 * Contract for cyclic visual styles supported by clock stickers.
 */
interface ClockStickerStyle<S : ClockStickerStyle<S>> {
  val type: Int
  fun next(): S
}

/**
 * Base animatable [Drawable] for clock stickers implementing the shared time, style, and
 * 1-second animation scheduling lifecycle (Template Method).
 */
abstract class ClockStickerDrawable<S : ClockStickerStyle<S>>(
  val context: Context,
  initialStyle: S
) : Drawable(), Animatable {

  private var animating = false
  private var displayStyle: S = initialStyle
  private var time: Long? = null

  final override fun draw(canvas: Canvas) {
    val now = time?.toLocalDateTime() ?: LocalDateTime.now()
    drawClock(canvas, now)

    if (animating) {
      scheduleSelf(this::invalidateSelf, SystemClock.uptimeMillis() + 1000)
    }
  }

  protected abstract fun drawClock(canvas: Canvas, now: LocalDateTime)

  protected abstract fun applyStyle(style: S)

  fun setStyle(style: S) {
    displayStyle = style
    applyStyle(style)
    onBoundsChange(bounds)
  }

  fun getStyle(): S {
    return displayStyle
  }

  fun setTime(newTime: Long?) {
    time = newTime
    invalidateSelf()
  }

  override fun setAlpha(alpha: Int) = Unit

  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int {
    return PixelFormat.TRANSLUCENT
  }

  override fun start() {
    animating = true
    invalidateSelf()
  }

  override fun stop() {
    animating = false
    unscheduleSelf(this::invalidateSelf)
  }

  override fun isRunning(): Boolean {
    return animating
  }
}
