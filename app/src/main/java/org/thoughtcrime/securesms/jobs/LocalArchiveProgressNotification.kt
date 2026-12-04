/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.jobs

import android.app.PendingIntent
import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import org.signal.core.util.UnableToStartException
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.protos.LocalBackupCreationProgress
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.service.GenericForegroundService
import org.thoughtcrime.securesms.service.NotificationController
import java.io.Closeable
import org.signal.appsettings.R as AppSettingsR
import org.signal.core.ui.R as CoreUiR

/**
 * Reusable foreground notification and progress-reporting controller shared by local archive
 * export jobs ([LocalArchiveJob] and [LocalPlaintextArchiveJob]).
 */
internal class LocalArchiveProgressNotification(
  private val context: Context,
  private val postProgress: (LocalBackupCreationProgress) -> Unit,
  contentIntent: PendingIntent? = null,
  tag: String
) : Closeable {

  private val notification: NotificationController? = try {
    if (contentIntent != null) {
      GenericForegroundService.startForegroundTask(
        context,
        context.getString(R.string.LocalBackupJob_creating_signal_backup),
        NotificationChannels.getInstance().BACKUPS,
        CoreUiR.drawable.ic_signal_backup,
        contentIntent
      )
    } else {
      GenericForegroundService.startForegroundTask(
        context,
        context.getString(R.string.LocalBackupJob_creating_signal_backup),
        NotificationChannels.getInstance().BACKUPS,
        CoreUiR.drawable.ic_signal_backup
      )
    }
  } catch (e: UnableToStartException) {
    Log.w(tag, "Unable to start foreground backup service, continuing without service")
    null
  }

  private var previousPhase: NotificationPhase? = null

  fun setIndeterminateProgress() {
    notification?.setIndeterminateProgress()
  }

  fun setProgress(progress: LocalBackupCreationProgress) {
    postProgress(progress)
    updateNotification(progress)
  }

  inline fun <R> collectProgressDuring(progressFlow: Flow<LocalBackupCreationProgress>, block: () -> R): R {
    val progressScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    progressScope.launch {
      progressFlow.collect { progress ->
        updateNotification(progress)
      }
    }

    return try {
      block()
    } finally {
      progressScope.cancel()
    }
  }

  fun updateNotification(progress: LocalBackupCreationProgress) {
    val controller = notification ?: return

    val exporting = progress.exporting
    val transferring = progress.transferring

    when {
      exporting != null -> {
        val phase = NotificationPhase.Export(exporting.phase)
        val contentText = when (exporting.phase) {
          LocalBackupCreationProgress.ExportPhase.MESSAGE -> {
            if (exporting.frameTotalCount > 0) {
              context.getString(
                AppSettingsR.string.BackupCreationProgressRow__processing_messages_s_of_s_d,
                "%,d".format(exporting.frameExportCount),
                "%,d".format(exporting.frameTotalCount),
                (exporting.frameExportCount * 100 / exporting.frameTotalCount).toInt()
              )
            } else {
              context.getString(AppSettingsR.string.BackupCreationProgressRow__processing_messages)
            }
          }
          LocalBackupCreationProgress.ExportPhase.FINALIZING -> context.getString(AppSettingsR.string.BackupCreationProgressRow__finalizing)
          LocalBackupCreationProgress.ExportPhase.NONE -> context.getString(AppSettingsR.string.BackupCreationProgressRow__processing_backup)
          else -> context.getString(AppSettingsR.string.BackupCreationProgressRow__preparing_backup)
        }
        if (previousPhase != phase || exporting.phase == LocalBackupCreationProgress.ExportPhase.MESSAGE) {
          controller.replaceContentText(contentText)
          previousPhase = phase
        }
        if (exporting.frameTotalCount == 0L) {
          controller.setIndeterminateProgress()
        } else {
          controller.setProgress(exporting.frameTotalCount, exporting.frameExportCount)
        }
      }

      transferring != null -> {
        if (previousPhase !is NotificationPhase.Transfer) {
          controller.replaceContentText(AppDependencies.application.getString(R.string.LocalArchiveJob__exporting_media))
          previousPhase = NotificationPhase.Transfer
        }
        if (transferring.total == 0L) {
          controller.setIndeterminateProgress()
        } else {
          controller.setProgress(transferring.total, transferring.completed)
        }
      }

      else -> {
        controller.setIndeterminateProgress()
      }
    }
  }

  override fun close() {
    notification?.close()
  }

  private sealed interface NotificationPhase {
    data class Export(val phase: LocalBackupCreationProgress.ExportPhase) : NotificationPhase
    data object Transfer : NotificationPhase
  }
}
