package org.thoughtcrime.securesms.jobs

import androidx.annotation.VisibleForTesting
import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.libsignal.zkgroup.groupsend.GroupSendFullToken
import org.thoughtcrime.securesms.database.MessageTable.MarkedMessageInfo
import org.thoughtcrime.securesms.database.RecipientTable.RegisteredState
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.JsonJobData
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientUtil
import org.whispersystems.signalservice.internal.push.ReceiptMessage

class SendReadReceiptJob private constructor(
  parameters: Parameters,
  private val threadId: Long,
  recipientId: RecipientId,
  messageSentTimestamps: List<Long>,
  messageIds: List<MessageId>,
  timestamp: Long
) : BaseSendReceiptJob(parameters, recipientId, messageSentTimestamps, messageIds, timestamp) {

  companion object {
    const val KEY: String = "SendReadReceiptJob"

    private val TAG = Log.tag(SendReadReceiptJob::class.java)

    const val MAX_TIMESTAMPS: Int = 500

    private const val KEY_THREAD = "thread"
    private const val KEY_RECIPIENT = "recipient"
    private const val KEY_MESSAGE_SENT_TIMESTAMPS = "message_ids"
    private const val KEY_MESSAGE_IDS = "message_db_ids"
    private const val KEY_TIMESTAMP = "timestamp"

    /**
     * Enqueues all the necessary jobs for read receipts, ensuring that they're all within the
     * maximum size.
     */
    @JvmStatic
    fun enqueue(threadId: Long, recipientId: RecipientId, markedMessageInfos: List<MarkedMessageInfo>) {
      if (!SignalStore.settings.isReadReceiptsEnabled) {
        return
      }

      if (recipientId == Recipient.self().id) {
        return
      }

      BaseSendReceiptJob.enqueueMarkedMessages(TAG, markedMessageInfos) { sentTimestamps, messageIds ->
        SendReadReceiptJob(threadId, recipientId, sentTimestamps, messageIds)
      }
    }

    @JvmStatic
    fun <E> ensureSize(list: List<E>, maxSize: Int): List<E> {
      if (list.size > maxSize) {
        throw IllegalArgumentException("Too large! Size: ${list.size}, maxSize: $maxSize")
      }
      return list
    }
  }

  @VisibleForTesting
  constructor(threadId: Long, recipientId: RecipientId, messageSentTimestamps: List<Long>, messageIds: List<MessageId>) : this(
    parameters = BaseSendReceiptJob.buildReceiptParameters(recipientId),
    threadId = threadId,
    recipientId = recipientId,
    messageSentTimestamps = ensureSize(messageSentTimestamps, MAX_TIMESTAMPS),
    messageIds = ensureSize(messageIds, MAX_TIMESTAMPS),
    timestamp = System.currentTimeMillis()
  )

  override val tag: String = TAG
  override val receiptType: ReceiptMessage.Type = ReceiptMessage.Type.READ
  override val receiptDescription: String = "read receipt"

  override fun serialize(): ByteArray? {
    return JsonJobData.Builder()
      .putString(KEY_RECIPIENT, recipientId.serialize())
      .putLongArray(KEY_MESSAGE_SENT_TIMESTAMPS, messageSentTimestamps.toLongArray())
      .putStringListAsArray(KEY_MESSAGE_IDS, messageIds.map { it.serialize() })
      .putLong(KEY_TIMESTAMP, receiptTimestamp)
      .putLong(KEY_THREAD, threadId)
      .serialize()
  }

  override fun getFactoryKey(): String = KEY

  override fun prepareReceiptBatch(): ReceiptBatch {
    if (!SignalStore.settings.isReadReceiptsEnabled || messageSentTimestamps.isEmpty()) {
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    if (!RecipientUtil.isMessageRequestAccepted(threadId)) {
      Log.w(TAG, "Refusing to send receipts to untrusted recipient")
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    return ReceiptBatch.Ready(messageSentTimestamps, messageIds)
  }

  override fun validateRecipient(recipient: RecipientRecord): Result? {
    if (recipient.isBlocked) {
      Log.w(TAG, "Refusing to send receipts to blocked recipient")
      return Result.success()
    }

    if (recipient.groupId != null) {
      Log.w(TAG, "Refusing to send receipts to group")
      return Result.success()
    }

    if (recipient.distributionListId != null) {
      Log.w(TAG, "Refusing to send receipts to distribution list")
      return Result.success()
    }

    if (recipient.registered == RegisteredState.NOT_REGISTERED) {
      Log.w(TAG, "${recipient.id} not registered!")
      return Result.success()
    }

    return null
  }

  override fun resolveGroupSendFullToken(): GroupSendFullToken? {
    return SignalDatabase.groups.getGroupSendFullToken(threadId, recipientId)
  }

  class Factory : Job.Factory<SendReadReceiptJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): SendReadReceiptJob {
      val data = JsonJobData.deserialize(serializedData)

      val timestamp = data.getLong(KEY_TIMESTAMP)
      val sentTimestamps = if (data.hasLongArray(KEY_MESSAGE_SENT_TIMESTAMPS)) data.getLongArray(KEY_MESSAGE_SENT_TIMESTAMPS).toList() else emptyList()
      val rawMessageIds = if (data.hasStringArray(KEY_MESSAGE_IDS)) data.getStringArrayAsList(KEY_MESSAGE_IDS) else emptyList()
      val messageIds = rawMessageIds.map { MessageId.deserialize(it) }
      val threadId = data.getLong(KEY_THREAD)
      val recipientId = RecipientId.from(data.getString(KEY_RECIPIENT))

      return SendReadReceiptJob(parameters, threadId, recipientId, sentTimestamps, messageIds, timestamp)
    }
  }
}
