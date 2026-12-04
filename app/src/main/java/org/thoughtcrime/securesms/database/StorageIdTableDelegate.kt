/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.database.Cursor
import androidx.core.content.contentValuesOf
import org.signal.core.database.SqlUtil
import org.signal.core.database.select
import org.signal.core.database.update
import org.signal.core.database.withinTransaction
import org.signal.core.util.Base64
import org.signal.core.util.readToList
import org.signal.core.util.readToMap
import org.signal.core.util.requireNonNullString
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.whispersystems.signalservice.api.storage.StorageId

/**
 * Reusable generic delegate encapsulating Base64-encoded [StorageId] CRUD, key rotation, and
 * deleted-tombstone pruning queries for storage-synced SQLite tables.
 */
internal class StorageIdTableDelegate<K>(
  private val readableDatabase: () -> SQLiteDatabase,
  private val writableDatabase: () -> SQLiteDatabase,
  private val tableName: String,
  private val keyColumn: String,
  private val storageIdColumn: String,
  private val deletedTimestampColumn: String,
  private val keyFromCursor: (Cursor) -> K,
  private val keyToArg: (K) -> Any,
  private val wrapStorageId: (ByteArray) -> StorageId
) {

  fun applyStorageIdUpdate(key: K, storageId: StorageId) {
    applyStorageIdUpdates(mapOf(key to storageId))
  }

  fun applyStorageIdUpdates(storageIds: Map<K, StorageId>) {
    writableDatabase().withinTransaction { db ->
      storageIds.forEach { (key, storageId) ->
        db.update(tableName)
          .values(storageIdColumn to Base64.encodeWithPadding(storageId.raw))
          .where("$keyColumn = ?", keyToArg(key))
          .run()
      }
    }
  }

  fun getStorageSyncIdsMap(): Map<K, StorageId> {
    return readableDatabase()
      .select(keyColumn, storageIdColumn)
      .from(tableName)
      .where("$storageIdColumn IS NOT NULL")
      .run()
      .readToMap { cursor ->
        val id = keyFromCursor(cursor)
        val encodedKey = cursor.requireNonNullString(storageIdColumn)
        val key = Base64.decodeOrThrow(encodedKey)
        id to wrapStorageId(key)
      }
  }

  fun getStorageSyncIds(): List<StorageId> {
    return readableDatabase()
      .select(storageIdColumn)
      .from(tableName)
      .where("$storageIdColumn IS NOT NULL")
      .run()
      .readToList { cursor ->
        val encodedKey = cursor.requireNonNullString(storageIdColumn)
        val key = Base64.decodeOrThrow(encodedKey)
        wrapStorageId(key)
      }
  }

  fun rotateStorageIds(keys: Collection<K>) {
    writableDatabase().withinTransaction { db ->
      keys.forEach { key ->
        db.update(tableName)
          .values(storageIdColumn to Base64.encodeWithPadding(StorageSyncHelper.generateKey()))
          .where("$keyColumn = ?", keyToArg(key))
          .run()
      }
    }
  }

  fun rotateStorageIdByColumn(idColumn: String, id: Any) {
    writableDatabase()
      .update(tableName)
      .values(storageIdColumn to Base64.encodeWithPadding(StorageSyncHelper.generateKey()))
      .where("$idColumn = ?", id)
      .run()
  }

  fun removeStorageIdsFromOldDeleted(deletedBefore: Long, db: SQLiteDatabase = writableDatabase()): Int {
    return db
      .update(tableName)
      .values(storageIdColumn to null)
      .where("$storageIdColumn NOT NULL AND $deletedTimestampColumn > 0 AND $deletedTimestampColumn < ?", deletedBefore)
      .run()
  }

  fun removeStorageIdsFromLocalOnlyDeleted(storageIds: Collection<StorageId>): Int {
    var updated = 0

    SqlUtil.buildCollectionQuery(storageIdColumn, storageIds.map { Base64.encodeWithPadding(it.raw) }, "$deletedTimestampColumn > 0 AND")
      .forEach { query ->
        updated += writableDatabase().update(
          tableName,
          contentValuesOf(storageIdColumn to null),
          query.where,
          query.whereArgs
        )
      }

    return updated
  }
}
