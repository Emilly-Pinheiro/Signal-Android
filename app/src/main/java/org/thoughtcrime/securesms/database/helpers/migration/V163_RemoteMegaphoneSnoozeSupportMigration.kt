package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.signal.core.database.SqlUtil
import org.thoughtcrime.securesms.database.SQLiteDatabase

/**
 * Add columns needed to track remote megaphone specific snooze rates.
 */
@Suppress("ClassName")
object V163_RemoteMegaphoneSnoozeSupportMigration : SignalDatabaseMigration {
  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (!SqlUtil.columnExists(db, "remote_megaphone", "primary_action_data")) {
      db.execSQL("ALTER TABLE remote_megaphone ADD COLUMN primary_action_data TEXT DEFAULT NULL")
    }

    if (!SqlUtil.columnExists(db, "remote_megaphone", "secondary_action_data")) {
      db.execSQL("ALTER TABLE remote_megaphone ADD COLUMN secondary_action_data TEXT DEFAULT NULL")
    }

    if (!SqlUtil.columnExists(db, "remote_megaphone", "snoozed_at")) {
      db.execSQL("ALTER TABLE remote_megaphone ADD COLUMN snoozed_at INTEGER DEFAULT 0")
    }

    if (!SqlUtil.columnExists(db, "remote_megaphone", "seen_count")) {
      db.execSQL("ALTER TABLE remote_megaphone ADD COLUMN seen_count INTEGER DEFAULT 0")
    }
  }
}
