/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.exporters

import android.database.Cursor
import java.io.Closeable

/**
 * Abstract base for cursor-backed Backup V2 archive exporters implementing the shared
 * [Iterator] bounds/advancement and [Closeable] lifecycle (Template Method).
 */
abstract class CursorArchiveExporter<T>(protected val cursor: Cursor) : Iterator<T>, Closeable {

  override fun hasNext(): Boolean {
    return cursor.count > 0 && !cursor.isLast
  }

  final override fun next(): T {
    if (!cursor.moveToNext()) {
      throw NoSuchElementException()
    }

    return readCurrentRow()
  }

  protected abstract fun readCurrentRow(): T

  override fun close() {
    cursor.close()
  }
}
