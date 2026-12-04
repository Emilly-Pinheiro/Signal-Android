package org.signal.imageeditor.core.stickers

import android.content.Context
import android.os.Parcel
import android.os.Parcelable

/**
 * Digital clock sticker renderer for the image editor.
 */
class DigitalClockStickerRenderer
@JvmOverloads constructor(
  time: Long,
  style: DigitalClockStickerDrawable.Style = DigitalClockStickerDrawable.Style.LIGHT_NO_BG
) : ClockStickerRenderer<DigitalClockStickerDrawable.Style, DigitalClockStickerDrawable>(time, style) {

  override fun createDrawable(context: Context): DigitalClockStickerDrawable {
    return DigitalClockStickerDrawable(context)
  }

  companion object CREATOR : Parcelable.Creator<DigitalClockStickerRenderer> {
    override fun createFromParcel(parcel: Parcel): DigitalClockStickerRenderer {
      return DigitalClockStickerRenderer(
        parcel.readLong(),
        DigitalClockStickerDrawable.Style.fromType(parcel.readInt())
      )
    }

    override fun newArray(size: Int): Array<DigitalClockStickerRenderer?> {
      return arrayOfNulls(size)
    }
  }
}
