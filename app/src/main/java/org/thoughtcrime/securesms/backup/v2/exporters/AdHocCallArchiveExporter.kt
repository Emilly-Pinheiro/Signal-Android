/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.database

import android.database.Cursor
import org.signal.archive.proto.AdHocCall
import org.signal.core.util.requireLong
import org.thoughtcrime.securesms.backup.v2.exporters.CursorArchiveExporter
import org.thoughtcrime.securesms.backup.v2.util.clampToValidBackupRange
import org.thoughtcrime.securesms.database.CallTable

/**
 * Provides a nice iterable interface over a [CallTable] cursor, converting rows to [AdHocCall]s.
 * Important: Because this is backed by a cursor, you must close it. It's recommended to use `.use()` or try-with-resources.
 */
class AdHocCallArchiveExporter(cursor: Cursor) : CursorArchiveExporter<AdHocCall>(cursor) {
  override fun readCurrentRow(): AdHocCall {
    val callId = cursor.requireLong(CallTable.CALL_ID)

    return AdHocCall(
      callId = callId,
      recipientId = cursor.requireLong(CallTable.PEER),
      state = AdHocCall.State.GENERIC,
      callTimestamp = cursor.requireLong(CallTable.TIMESTAMP).clampToValidBackupRange()
    )
  }
}
