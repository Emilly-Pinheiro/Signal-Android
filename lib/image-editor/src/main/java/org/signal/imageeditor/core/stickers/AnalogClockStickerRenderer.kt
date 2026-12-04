package org.signal.imageeditor.core.stickers

import android.content.Context
import android.os.Parcel
import android.os.Parcelable

/**
 * Analog clock sticker renderer for the image editor.
 */
class AnalogClockStickerRenderer
@JvmOverloads constructor(
  time: Long,
  style: AnalogClockStickerDrawable.Style = AnalogClockStickerDrawable.Style.STANDARD
) : ClockStickerRenderer<AnalogClockStickerDrawable.Style, AnalogClockStickerDrawable>(time, style) {

  override fun createDrawable(context: Context): AnalogClockStickerDrawable {
    return AnalogClockStickerDrawable(context)
  }

  companion object CREATOR : Parcelable.Creator<AnalogClockStickerRenderer> {
    override fun createFromParcel(parcel: Parcel): AnalogClockStickerRenderer {
      return AnalogClockStickerRenderer(parcel.readLong(), AnalogClockStickerDrawable.Style.fromType(parcel.readInt()))
    }

    override fun newArray(size: Int): Array<AnalogClockStickerRenderer?> {
      return arrayOfNulls(size)
    }
  }
}
