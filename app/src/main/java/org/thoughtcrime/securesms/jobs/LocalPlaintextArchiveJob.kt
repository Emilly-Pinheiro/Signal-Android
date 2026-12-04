package org.thoughtcrime.securesms.jobs

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.signal.core.util.PendingIntentFlags.immutable
import org.signal.core.util.Stopwatch
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.backup.LocalExportProgress
import org.thoughtcrime.securesms.backup.v2.local.LocalArchiver
import org.thoughtcrime.securesms.components.settings.app.AppSettingsActivity
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.JsonJobData
import org.thoughtcrime.securesms.keyvalue.protos.LocalBackupCreationProgress
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class LocalPlaintextArchiveJob internal constructor(
  private val destinationUri: String,
  private val includeMedia: Boolean,
  parameters: Parameters
) : Job(parameters) {

  companion object {
    const val KEY: String = "LocalPlaintextArchiveJob"

    private val TAG = Log.tag(LocalPlaintextArchiveJob::class.java)

    private const val KEY_DESTINATION_URI = "destination_uri"
    private const val KEY_INCLUDE_MEDIA = "include_media"
  }

  private var exportDir: DocumentFile? = null

  override fun serialize(): ByteArray? {
    return JsonJobData.Builder()
      .putString(KEY_DESTINATION_URI, destinationUri)
      .putBoolean(KEY_INCLUDE_MEDIA, includeMedia)
      .serialize()
  }

  override fun getFactoryKey(): String {
    return KEY
  }

  override fun run(): Result {
    Log.i(TAG, "Executing plaintext archive job...")

    val contentIntent = PendingIntent.getActivity(
      context,
      0,
      AppSettingsActivity.chats(context).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
      immutable()
    )

    LocalArchiveProgressNotification(
      context = context,
      postProgress = LocalExportProgress::setPlaintextProgress,
      contentIntent = contentIntent,
      tag = TAG
    ).use { notification ->
      notification.setIndeterminateProgress()
      notification.setProgress(LocalBackupCreationProgress(exporting = LocalBackupCreationProgress.Exporting(phase = LocalBackupCreationProgress.ExportPhase.INITIALIZING)))

      val stopwatch = Stopwatch("plaintext-archive-export")

      val root = DocumentFile.fromTreeUri(context, Uri.parse(destinationUri))
      if (root == null || !root.canWrite()) {
        Log.w(TAG, "Cannot write to destination directory.")
        return Result.failure()
      }

      val timestamp = SimpleDateFormat("yyyy-MM-dd-HH-mm-ss", Locale.US).format(Date())
      val fileName = "signal-export-$timestamp"

      exportDir = root.createDirectory(fileName)
      val exportDir = this.exportDir ?: run {
        Log.w(TAG, "Unable to create export directory")
        return Result.failure()
      }

      exportDir.createFile("application/octet-stream", ".nomedia")

      stopwatch.split("create-dir")

      try {
        SignalDatabase.attachments.createRemoteKeyForAttachmentsThatNeedArchiveUpload()
        SignalDatabase.attachmentMetadata.insertNewKeysForExistingAttachments()

        notification.collectProgressDuring(LocalExportProgress.plaintextProgress) {
          val result = LocalArchiver.exportPlaintext(exportDir, context.contentResolver, includeMedia, stopwatch, cancellationSignal = { isCanceled })
          Log.i(TAG, "Plaintext archive finished with result: $result")
          if (isCanceled) {
            exportDir.delete()
            notification.setProgress(LocalBackupCreationProgress(canceled = LocalBackupCreationProgress.Canceled()))
            return Result.failure()
          } else if (result !is org.signal.core.util.Result.Success) {
            exportDir.delete()
            notification.setProgress(LocalBackupCreationProgress(failed = LocalBackupCreationProgress.Failed()))
            return Result.failure()
          }
        }

        stopwatch.split("archive-create")
        notification.setProgress(LocalBackupCreationProgress(succeeded = LocalBackupCreationProgress.Succeeded()))
      } catch (e: IOException) {
        Log.w(TAG, "Error during plaintext archive!", e)
        notification.setProgress(LocalBackupCreationProgress(failed = LocalBackupCreationProgress.Failed()))
        exportDir.delete()
        throw e
      }

      stopwatch.stop(TAG)
    }

    return Result.success()
  }

  override fun onFailure() {
    exportDir?.delete()
    val current = LocalExportProgress.plaintextProgress.value
    if (current.canceled == null && current.failed == null) {
      LocalExportProgress.setPlaintextProgress(LocalBackupCreationProgress(failed = LocalBackupCreationProgress.Failed()))
    }
  }

  class Factory : Job.Factory<LocalPlaintextArchiveJob?> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): LocalPlaintextArchiveJob {
      val data = JsonJobData.deserialize(serializedData)
      return LocalPlaintextArchiveJob(
        destinationUri = data.getString(KEY_DESTINATION_URI),
        includeMedia = data.getBoolean(KEY_INCLUDE_MEDIA),
        parameters = parameters
      )
    }
  }
}
