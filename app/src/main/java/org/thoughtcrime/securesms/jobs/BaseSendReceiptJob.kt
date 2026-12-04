/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.jobs

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.libsignal.zkgroup.groupsend.GroupSendFullToken
import org.signal.network.service.SendRequest
import org.thoughtcrime.securesms.crypto.SealedSenderAccessUtil
import org.thoughtcrime.securesms.database.MessageTable.MarkedMessageInfo
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.CoroutineJob
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.jobmanager.impl.SealedSenderConstraint
import org.thoughtcrime.securesms.net.SignalNetwork
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.OutgoingContent
import org.thoughtcrime.securesms.util.toSendMessageResult
import org.whispersystems.signalservice.api.crypto.ContentHint
import org.whispersystems.signalservice.internal.push.ReceiptMessage
import java.util.concurrent.TimeUnit

/**
 * Abstract base [CoroutineJob] for sending delivery, read, and viewed receipts implementing the
 * shared validation, sealed-sender dispatch, message-log persistence, and error-folding skeleton
 * (Template Method).
 */
abstract class BaseSendReceiptJob protected constructor(
  parameters: Parameters,
  protected val recipientId: RecipientId,
  protected val messageSentTimestamps: List<Long>,
  protected val messageIds: List<MessageId>,
  protected val receiptTimestamp: Long
) : CoroutineJob(parameters) {

  protected abstract val tag: String
  protected abstract val receiptType: ReceiptMessage.Type
  protected abstract val receiptDescription: String

  protected sealed interface ReceiptBatch {
    data class Ready(val sentTimestamps: List<Long>, val messageIds: List<MessageId>) : ReceiptBatch
    data class ShortCircuit(val result: Result) : ReceiptBatch
  }

  protected open fun prepareReceiptBatch(): ReceiptBatch {
    return if (messageSentTimestamps.isEmpty()) {
      ReceiptBatch.ShortCircuit(Result.success())
    } else {
      ReceiptBatch.Ready(messageSentTimestamps, messageIds)
    }
  }

  protected abstract fun validateRecipient(recipient: RecipientRecord): Result?

  protected abstract fun resolveGroupSendFullToken(): GroupSendFullToken?

  final override suspend fun doRun(): Result {
    if (!Recipient.self().isRegistered) {
      return Result.failure()
    }

    val batch = when (val prepared = prepareReceiptBatch()) {
      is ReceiptBatch.Ready -> prepared
      is ReceiptBatch.ShortCircuit -> return prepared.result
    }

    val recipient = SignalDatabase.recipients.getRecord(recipientId)

    if (recipient.id == Recipient.self().id) {
      Log.i(tag, "Not sending $receiptDescription to self, aborting.")
      return Result.success()
    }

    validateRecipient(recipient)?.let { return it }

    val serviceId = recipient.serviceId
    if (serviceId == null) {
      Log.w(tag, "${recipient.id} has no serviceId!")
      return Result.failure()
    }

    val result = SignalNetwork.messageService.sendMessage(
      serviceId = serviceId,
      sealedSenderAccess = SealedSenderAccessUtil.getSealedSenderAccessFor(recipient) { resolveGroupSendFullToken() },
      request = SendRequest(
        content = OutgoingContent.receipt(receiptType, batch.sentTimestamps, recipient.needsPniSignature),
        timestamp = receiptTimestamp,
        urgent = false
      )
    )

    return result.fold(
      ifRight = { success ->
        if (batch.messageIds.isNotEmpty()) {
          SignalDatabase.messageLog.insertIfPossible(
            recipientId,
            receiptTimestamp,
            success.toSendMessageResult(serviceId),
            ContentHint.IMPLICIT,
            batch.messageIds,
            false
          )
        }
        Result.success()
      },
      ifLeft = { error ->
        error.toSyncJobResult(tag, receiptDescription, defaultBackoff())
      }
    )
  }

  override fun onFailure() {
    Log.w(tag, "Failed to send $receiptDescription to: $recipientId")
  }

  companion object {
    internal fun buildReceiptParameters(
      recipientId: RecipientId,
      extraConstraints: List<String> = emptyList()
    ): Parameters {
      val builder = Parameters.Builder()
        .addConstraint(NetworkConstraint.KEY)
        .addConstraint(SealedSenderConstraint.KEY)
        .setLifespan(TimeUnit.DAYS.toMillis(1))
        .setMaxAttempts(Parameters.UNLIMITED)
        .setQueue(recipientId.toReceiptQueueKey())

      for (constraint in extraConstraints) {
        builder.addConstraint(constraint)
      }

      return builder.build()
    }

    internal fun enqueueMarkedMessages(
      tag: String,
      markedMessageInfos: List<MarkedMessageInfo>,
      createJob: (sentTimestamps: List<Long>, messageIds: List<MessageId>) -> Job
    ) {
      val jobManager = AppDependencies.jobManager
      val messageIdChunks = markedMessageInfos.chunked(SendReadReceiptJob.MAX_TIMESTAMPS)

      if (messageIdChunks.size > 1) {
        Log.w(tag, "Large receipt count! Had to break into multiple chunks. Total count: ${markedMessageInfos.size}")
      }

      for (chunk in messageIdChunks) {
        val sentTimestamps = chunk.map { it.syncMessageId.timetamp }
        val messageIds = chunk.map { it.messageId }
        jobManager.add(createJob(sentTimestamps, messageIds))
      }
    }
  }
}
