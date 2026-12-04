package org.thoughtcrime.securesms.database.helpers.migration

import android.app.Application
import org.signal.core.database.SqlUtil
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.database.SQLiteDatabase
import org.thoughtcrime.securesms.database.helpers.SignalDatabaseMigrations

/**
 * A bad cherry-pick for a database change requires us to attempt to alter the table again
 * to fix it.
 */
@Suppress("ClassName")
object V162_ThreadUnreadSelfMentionCountFixup : SignalDatabaseMigration {

  override fun migrate(context: Application, db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (!SqlUtil.columnExists(db, "thread", "unread_self_mention_count")) {
      Log.i(SignalDatabaseMigrations.TAG, "Fixing up thread table and unread_self_mention_count column")
      db.execSQL("ALTER TABLE thread ADD COLUMN unread_self_mention_count INTEGER DEFAULT 0")
    }
  }
}
