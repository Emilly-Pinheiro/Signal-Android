/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.imageeditor.core.stickers

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.os.Parcel
import org.signal.imageeditor.core.Bounds
import org.signal.imageeditor.core.RendererContext
import org.signal.imageeditor.core.SelectableRenderer
import org.signal.imageeditor.core.TappableRenderer
import org.signal.imageeditor.core.renderers.InvalidateableRenderer

/**
 * Base renderer for interactive clock stickers that cycle through [ClockStickerStyle] variants
 * on tap and delegate rendering to a lazily created [ClockStickerDrawable] (Template Method).
 */
abstract class ClockStickerRenderer<S : ClockStickerStyle<S>, D : ClockStickerDrawable<S>>(
  val time: Long,
  val style: S
) : InvalidateableRenderer(), SelectableRenderer, TappableRenderer {

  private var currentStyle: S = style
  private var clockStickerDrawable: D? = null
  private val insetBounds = Rect(
    Bounds.FULL_BOUNDS.left.toInt(),
    Bounds.FULL_BOUNDS.top.toInt(),
    Bounds.FULL_BOUNDS.right.toInt(),
    Bounds.FULL_BOUNDS.bottom.toInt()
  ).apply { inset(261, 261) }

  protected abstract fun createDrawable(context: Context): D

  override fun onTapped() {
    currentStyle = currentStyle.next()
    clockStickerDrawable?.setStyle(currentStyle)
    invalidate()
  }

  override fun onSelected(selected: Boolean) = Unit

  override fun getSelectionBounds(bounds: RectF) {
    bounds.set(Bounds.FULL_BOUNDS)
  }

  override fun describeContents(): Int {
    return 0
  }

  override fun writeToParcel(dest: Parcel, flags: Int) {
    dest.writeLong(time)
    dest.writeInt(currentStyle.type)
  }

  override fun render(rendererContext: RendererContext) {
    val drawable = clockStickerDrawable ?: createDrawable(rendererContext.context.applicationContext).apply {
      bounds = insetBounds
      setTime(time)
      setStyle(currentStyle)
    }.also { clockStickerDrawable = it }

    drawable.draw(rendererContext.canvas)
  }

  override fun hitTest(x: Float, y: Float): Boolean {
    return Bounds.FULL_BOUNDS.contains(x, y)
  }
}
