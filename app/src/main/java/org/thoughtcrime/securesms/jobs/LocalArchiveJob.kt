package org.thoughtcrime.securesms.jobs

import android.net.Uri
import org.signal.core.util.Stopwatch
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.backup.BackupFileIOError
import org.thoughtcrime.securesms.backup.FullBackupExporter.BackupCanceledException
import org.thoughtcrime.securesms.backup.LocalExportProgress
import org.thoughtcrime.securesms.backup.v2.local.ArchiveFileSystem
import org.thoughtcrime.securesms.backup.v2.local.LocalArchiver
import org.thoughtcrime.securesms.backup.v2.local.SnapshotFileSystem
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.keyvalue.protos.LocalBackupCreationProgress
import java.io.IOException

/**
 * Local backup job for installs using new backupv2 folder format.
 *
 * @see LocalBackupJob.enqueue
 */
class LocalArchiveJob internal constructor(parameters: Parameters) : Job(parameters) {

  companion object {
    const val KEY: String = "LocalArchiveJob"

    private val TAG = Log.tag(LocalArchiveJob::class.java)
  }

  override fun serialize(): ByteArray? {
    return null
  }

  override fun getFactoryKey(): String {
    return KEY
  }

  override fun run(): Result {
    Log.i(TAG, "Executing backup job...")

    BackupFileIOError.clearNotification(context)

    LocalArchiveProgressNotification(
      context = context,
      postProgress = LocalExportProgress::setEncryptedProgress,
      tag = TAG
    ).use { notification ->
      notification.setIndeterminateProgress()
      notification.setProgress(LocalBackupCreationProgress(exporting = LocalBackupCreationProgress.Exporting(phase = LocalBackupCreationProgress.ExportPhase.INITIALIZING)))

      val stopwatch = Stopwatch("archive-export")

      val backupDirectoryUri = SignalStore.backup.newLocalBackupsDirectory?.let { Uri.parse(it) }
      if (backupDirectoryUri == null || backupDirectoryUri.path == null) {
        throw IOException("Backup Directory has not been selected!")
      }
      val archiveFileSystem = ArchiveFileSystem.fromUri(context, backupDirectoryUri)

      if (archiveFileSystem == null) {
        BackupFileIOError.ACCESS_ERROR.postNotification(context)
        Log.w(TAG, "Cannot write to backup directory location.")
        return Result.failure()
      }
      stopwatch.split("create-fs")

      archiveFileSystem.deleteOldTemporaryBackups()
      stopwatch.split("delete-old")

      val snapshotFileSystem: SnapshotFileSystem = archiveFileSystem.createSnapshot() ?: return Result.failure()
      stopwatch.split("create-snapshot")

      try {
        SignalDatabase.attachments.createRemoteKeyForAttachmentsThatNeedArchiveUpload()
        SignalDatabase.attachmentMetadata.insertNewKeysForExistingAttachments()

        val exportSucceeded = notification.collectProgressDuring(LocalExportProgress.encryptedProgress) {
          try {
            val result = LocalArchiver.export(snapshotFileSystem, archiveFileSystem.filesFileSystem, stopwatch, cancellationSignal = { isCanceled })
            Log.i(TAG, "Archive finished with result: $result")
            result is org.signal.core.util.Result.Success
          } catch (e: Exception) {
            Log.w(TAG, "Unable to create local archive", e)
            false
          }
        }
        if (!exportSucceeded) {
          return Result.failure()
        }

        stopwatch.split("archive-create")

        snapshotFileSystem.finalize()
        stopwatch.split("archive-finalize")

        notification.setProgress(LocalBackupCreationProgress(exporting = LocalBackupCreationProgress.Exporting(phase = LocalBackupCreationProgress.ExportPhase.FINALIZING)))
      } catch (e: BackupCanceledException) {
        notification.setProgress(LocalBackupCreationProgress(idle = LocalBackupCreationProgress.Idle()))
        Log.w(TAG, "Archive cancelled")
        throw e
      } catch (e: IOException) {
        Log.w(TAG, "Error during archive!", e)
        notification.setProgress(LocalBackupCreationProgress(idle = LocalBackupCreationProgress.Idle()))
        BackupFileIOError.postNotificationForException(context, e)
        throw e
      } finally {
        val cleanUpWasRequired = archiveFileSystem.cleanupSnapshot(snapshotFileSystem)
        if (cleanUpWasRequired) {
          Log.w(TAG, "Archive failed. Snapshot temp folder needed to be deleted")
        }
      }
      stopwatch.split("new-archive-done")

      archiveFileSystem.deleteOldBackups()
      stopwatch.split("delete-old")

      archiveFileSystem.deleteUnusedFiles(
        deletionProgressListener = { completed, total ->
          notification.setProgress(LocalBackupCreationProgress(exporting = LocalBackupCreationProgress.Exporting(phase = LocalBackupCreationProgress.ExportPhase.FINALIZING, frameExportCount = completed.toLong(), frameTotalCount = total.toLong())))
        }
      )
      stopwatch.split("delete-unused")

      stopwatch.stop(TAG)

      notification.setProgress(LocalBackupCreationProgress(idle = LocalBackupCreationProgress.Idle()))
      SignalStore.backup.newLocalBackupsLastBackupTime = System.currentTimeMillis()
    }

    return Result.success()
  }

  override fun onFailure() {
    LocalExportProgress.setEncryptedProgress(LocalBackupCreationProgress(idle = LocalBackupCreationProgress.Idle()))
  }

  class Factory : Job.Factory<LocalArchiveJob?> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): LocalArchiveJob {
      return LocalArchiveJob(parameters)
    }
  }
}
