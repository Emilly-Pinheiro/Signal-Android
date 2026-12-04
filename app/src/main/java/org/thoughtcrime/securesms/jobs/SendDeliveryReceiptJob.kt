package org.thoughtcrime.securesms.jobs

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.core.util.logging.Log.tag
import org.signal.libsignal.zkgroup.groupsend.GroupSendFullToken
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.JsonJobData
import org.thoughtcrime.securesms.jobmanager.impl.DecryptionsDrainedConstraint
import org.whispersystems.signalservice.internal.push.ReceiptMessage

class SendDeliveryReceiptJob private constructor(
  parameters: Parameters,
  recipientId: RecipientId,
  messageSentTimestamps: List<Long>,
  messageIds: List<MessageId>,
  receiptSentTimestamp: Long
) : BaseSendReceiptJob(parameters, recipientId, messageSentTimestamps, messageIds, receiptSentTimestamp) {

  companion object {
    const val KEY: String = "SendDeliveryReceiptJob"

    private const val KEY_RECIPIENT = "recipient"
    private const val KEY_RECEIPT_TIMESTAMP = "timestamp"
    private const val KEY_MESSAGE_SENT_TIMESTAMPS = "message_sent_timestamps"
    private const val KEY_MESSAGE_IDS = "message_db_ids"

    private const val KEY_LEGACY_MESSAGE_SENT_TIMESTAMP = "message_id"
    private const val KEY_LEGACY_MESSAGE_ID = "message_db_id"

    private val TAG = tag(SendDeliveryReceiptJob::class.java)

    fun create(
      recipientId: RecipientId,
      messageSentTimestamps: List<Long>,
      messageIds: List<MessageId>
    ): List<SendDeliveryReceiptJob> {
      return messageSentTimestamps.zip(messageIds)
        .chunked(SendReadReceiptJob.MAX_TIMESTAMPS)
        .map { chunk -> SendDeliveryReceiptJob(recipientId, chunk.map { it.first }, chunk.map { it.second }) }
    }
  }

  private constructor(recipientId: RecipientId, messageSentTimestamps: List<Long>, messageIds: List<MessageId>) : this(
    parameters = BaseSendReceiptJob.buildReceiptParameters(recipientId, extraConstraints = listOf(DecryptionsDrainedConstraint.KEY)),
    recipientId = recipientId,
    messageSentTimestamps = messageSentTimestamps,
    messageIds = messageIds,
    receiptSentTimestamp = System.currentTimeMillis()
  )

  override val tag: String = TAG
  override val receiptType: ReceiptMessage.Type = ReceiptMessage.Type.DELIVERY
  override val receiptDescription: String = "delivery receipt"

  override fun serialize(): ByteArray? {
    return JsonJobData.Builder().putString(KEY_RECIPIENT, recipientId.serialize())
      .putLongArray(KEY_MESSAGE_SENT_TIMESTAMPS, messageSentTimestamps.toLongArray())
      .putStringListAsArray(KEY_MESSAGE_IDS, messageIds.map { it.serialize() })
      .putLong(KEY_RECEIPT_TIMESTAMP, receiptTimestamp)
      .serialize()
  }

  override fun getFactoryKey(): String {
    return KEY
  }

  override fun validateRecipient(recipient: RecipientRecord): Result? {
    if (recipient.registered == RecipientTable.RegisteredState.NOT_REGISTERED) {
      Log.w(TAG, "${recipient.id} is unregistered!")
      return Result.failure()
    }
    return null
  }

  override fun resolveGroupSendFullToken(): GroupSendFullToken? {
    for (messageId in messageIds) {
      val threadId = SignalDatabase.messages.getThreadIdForMessage(messageId.id)
      if (threadId != -1L) {
        return SignalDatabase.groups.getGroupSendFullToken(threadId, recipientId)
      }
    }

    return null
  }

  class Factory : Job.Factory<SendDeliveryReceiptJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): SendDeliveryReceiptJob {
      val data = JsonJobData.deserialize(serializedData)

      val recipientId = RecipientId.from(data.getString(KEY_RECIPIENT))
      val timestamp = data.getLong(KEY_RECEIPT_TIMESTAMP)
      val sentTimestamps: List<Long>
      val messageIds: List<MessageId>

      if (data.hasLongArray(KEY_MESSAGE_SENT_TIMESTAMPS)) {
        sentTimestamps = data.getLongArray(KEY_MESSAGE_SENT_TIMESTAMPS).toList()
        messageIds = if (data.hasStringArray(KEY_MESSAGE_IDS)) data.getStringArrayAsList(KEY_MESSAGE_IDS).map { MessageId.deserialize(it) } else emptyList()
      } else {
        sentTimestamps = listOf(data.getLong(KEY_LEGACY_MESSAGE_SENT_TIMESTAMP))
        messageIds = if (data.hasString(KEY_LEGACY_MESSAGE_ID)) listOf(MessageId.deserialize(data.getString(KEY_LEGACY_MESSAGE_ID))) else emptyList()
      }

      return SendDeliveryReceiptJob(parameters, recipientId, sentTimestamps, messageIds, timestamp)
    }
  }
}
