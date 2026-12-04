package org.thoughtcrime.securesms.jobs

import org.signal.core.models.recipients.RecipientId
import org.signal.core.util.logging.Log
import org.signal.libsignal.zkgroup.groupsend.GroupSendFullToken
import org.thoughtcrime.securesms.database.MessageTable.MarkedMessageInfo
import org.thoughtcrime.securesms.database.RecipientTable.RegisteredState
import org.thoughtcrime.securesms.database.SignalDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.database.model.StoryType
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.JsonJobData
import org.thoughtcrime.securesms.keyvalue.SignalStore
import org.thoughtcrime.securesms.recipients.RecipientUtil
import org.whispersystems.signalservice.internal.push.ReceiptMessage

class SendViewedReceiptJob private constructor(
  parameters: Parameters,
  private val threadId: Long,
  recipientId: RecipientId,
  messageSentTimestamps: List<Long>,
  messageIds: List<MessageId>,
  timestamp: Long
) : BaseSendReceiptJob(parameters, recipientId, messageSentTimestamps, messageIds, timestamp) {

  companion object {
    const val KEY: String = "SendViewedReceiptJob"

    private val TAG = Log.tag(SendViewedReceiptJob::class.java)

    private const val KEY_THREAD = "thread"
    private const val KEY_RECIPIENT = "recipient"
    private const val KEY_MESSAGE_SENT_TIMESTAMPS = "message_ids"
    private const val KEY_MESSAGE_IDS = "message_db_ids"
    private const val KEY_TIMESTAMP = "timestamp"

    /**
     * Enqueues all the necessary jobs for viewed receipts, ensuring that they're all within the
     * maximum size.
     */
    @JvmStatic
    fun enqueue(threadId: Long, recipientId: RecipientId, markedMessageInfos: List<MarkedMessageInfo>) {
      BaseSendReceiptJob.enqueueMarkedMessages(TAG, markedMessageInfos) { sentTimestamps, messageIds ->
        SendViewedReceiptJob(threadId, recipientId, sentTimestamps, messageIds)
      }
    }
  }

  constructor(threadId: Long, recipientId: RecipientId, syncTimestamp: Long, messageId: MessageId) : this(threadId, recipientId, listOf(syncTimestamp), listOf(messageId))

  private constructor(threadId: Long, recipientId: RecipientId, messageSentTimestamps: List<Long>, messageIds: List<MessageId>) : this(
    parameters = BaseSendReceiptJob.buildReceiptParameters(recipientId),
    threadId = threadId,
    recipientId = recipientId,
    messageSentTimestamps = SendReadReceiptJob.ensureSize(messageSentTimestamps, SendReadReceiptJob.MAX_TIMESTAMPS),
    messageIds = SendReadReceiptJob.ensureSize(messageIds, SendReadReceiptJob.MAX_TIMESTAMPS),
    timestamp = System.currentTimeMillis()
  )

  override val tag: String = TAG
  override val receiptType: ReceiptMessage.Type = ReceiptMessage.Type.VIEWED
  override val receiptDescription: String = "viewed receipt"

  override fun serialize(): ByteArray? {
    return JsonJobData.Builder()
      .putString(KEY_RECIPIENT, recipientId.serialize())
      .putLongListAsArray(KEY_MESSAGE_SENT_TIMESTAMPS, messageSentTimestamps)
      .putStringListAsArray(KEY_MESSAGE_IDS, messageIds.map { it.serialize() })
      .putLong(KEY_TIMESTAMP, receiptTimestamp)
      .putLong(KEY_THREAD, threadId)
      .serialize()
  }

  override fun getFactoryKey(): String = KEY

  override fun prepareReceiptBatch(): ReceiptBatch {
    val canSendNonStoryReceipts = SignalStore.settings.isReadReceiptsEnabled
    val canSendStoryReceipts = SignalStore.story.viewedReceiptsEnabled

    val foundMessageIds = mutableListOf<MessageId>()
    val filteredSentTimestamps = mutableListOf<Long>()
    val storyTypes = SignalDatabase.messages.getStoryTypes(this.messageIds)

    for (i in storyTypes.indices) {
      val storyType = storyTypes[i]
      if ((storyType == StoryType.NONE && canSendNonStoryReceipts) || (storyType.isStory && canSendStoryReceipts)) {
        foundMessageIds.add(this.messageIds[i])
        filteredSentTimestamps.add(this.messageSentTimestamps[i])
      }
    }

    if (storyTypes.isEmpty() && !SignalStore.settings.isReadReceiptsEnabled) {
      Log.w(TAG, "Read receipts not enabled!")
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    if (foundMessageIds.isEmpty()) {
      Log.w(TAG, "No messages in this batch are allowed to be sent!")
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    if (filteredSentTimestamps.isEmpty()) {
      Log.w(TAG, "No sync timestamps!")
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    if (!RecipientUtil.isMessageRequestAccepted(threadId)) {
      Log.w(TAG, "Refusing to send receipts to untrusted recipient")
      return ReceiptBatch.ShortCircuit(Result.success())
    }

    return ReceiptBatch.Ready(filteredSentTimestamps, foundMessageIds)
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

    if (recipient.registered == RegisteredState.NOT_REGISTERED) {
      Log.w(TAG, "${recipient.id} not registered!")
      return Result.success()
    }

    if (recipient.id == SignalStore.releaseChannel.releaseChannelRecipientId) {
      Log.w(TAG, "Refusing to send receipts to release channel")
      return Result.success()
    }

    return null
  }

  override fun resolveGroupSendFullToken(): GroupSendFullToken? {
    return SignalDatabase.groups.getGroupSendFullToken(threadId, recipientId)
  }

  class Factory : Job.Factory<SendViewedReceiptJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): SendViewedReceiptJob {
      val data = JsonJobData.deserialize(serializedData)

      val timestamp = data.getLong(KEY_TIMESTAMP)
      val syncTimestamps = data.getLongArrayAsList(KEY_MESSAGE_SENT_TIMESTAMPS)
      val rawMessageIds = if (data.hasStringArray(KEY_MESSAGE_IDS)) data.getStringArrayAsList(KEY_MESSAGE_IDS) else emptyList()
      val messageIds = rawMessageIds.map { MessageId.deserialize(it) }
      val threadId = data.getLong(KEY_THREAD)
      val recipientId = RecipientId.from(data.getString(KEY_RECIPIENT))

      return SendViewedReceiptJob(parameters, threadId, recipientId, syncTimestamps, messageIds, timestamp)
    }
  }
}
