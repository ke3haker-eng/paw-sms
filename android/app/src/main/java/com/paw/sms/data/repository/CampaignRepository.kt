package com.paw.sms.data.repository

import androidx.room.withTransaction
import com.paw.sms.data.local.PawDatabase
import com.paw.sms.data.local.entity.CampaignEntity
import com.paw.sms.data.local.entity.DeliveryLogEntity
import com.paw.sms.data.local.entity.MessagePartEntity
import com.paw.sms.data.local.entity.RecipientEntity
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.CampaignTransferBundle
import com.paw.sms.domain.model.DeliveryLog
import com.paw.sms.domain.model.PartStatus
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.RecipientStatus
import com.paw.sms.domain.model.TransferRecipient
import com.paw.sms.domain.util.MessagePersonalizer
import com.paw.sms.domain.util.PhoneNormalizer
import com.paw.sms.domain.util.SmsSegmentCalculator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CampaignRepository @Inject constructor(
    private val db: PawDatabase
) {
    private val campaignDao = db.campaignDao()
    private val recipientDao = db.recipientDao()
    private val partDao = db.messagePartDao()
    private val logDao = db.deliveryLogDao()

    fun observeAllCampaigns(): Flow<List<Campaign>> =
        campaignDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeCampaign(id: String): Flow<Campaign?> =
        campaignDao.observeById(id).map { it?.toDomain() }

    fun observeCampaignRecipients(campaignId: String): Flow<List<Recipient>> =
        recipientDao.observeForCampaign(campaignId).map { list -> list.map { it.toDomain() } }

    fun observeCampaignLogs(campaignId: String): Flow<List<DeliveryLog>> =
        logDao.observeForCampaign(campaignId).map { list -> list.map { it.toDomain() } }

    suspend fun getCampaign(id: String): Campaign? = campaignDao.getById(id)?.toDomain()

    suspend fun getCampaignRecipients(campaignId: String): List<Recipient> =
        recipientDao.getForCampaign(campaignId).map { it.toDomain() }

    suspend fun getCampaignLogs(campaignId: String): List<DeliveryLog> =
        logDao.getForCampaign(campaignId).map { it.toDomain() }

    /**
     * Creates a campaign atomically with duplicate submission protection via clientRequestId.
     * If a campaign with the same clientRequestId already exists, returns it without creating duplicates.
     */
    suspend fun createOrGetCampaign(
        clientRequestId: String,
        name: String,
        messageTemplate: String,
        recipients: List<TransferRecipient>,
        simSubscriptionId: Int,
        simDisplayName: String,
        batchSize: Int,
        delayMs: Long,
        defaultRegion: String,
        sourceOrigin: String,
        confirmedByUser: Boolean
    ): Pair<Campaign, Boolean> = db.withTransaction {
        val existing = campaignDao.getByClientRequestId(clientRequestId)
        if (existing != null) {
            return@withTransaction existing.toDomain() to false
        }

        val now = System.currentTimeMillis()
        val campaignId = UUID.randomUUID().toString()
        val seenPhones = HashSet<String>()
        val recipientEntities = mutableListOf<RecipientEntity>()
        val partEntities = mutableListOf<MessagePartEntity>()

        for (rawRec in recipients) {
            val norm = PhoneNormalizer.normalize(rawRec.phone, defaultRegion)
            val dedupKey = norm.normalized.ifBlank { rawRec.phone.trim() }
            if (!seenPhones.add(dedupKey)) continue

            val rendered = MessagePersonalizer.personalize(
                template = messageTemplate,
                name = rawRec.name,
                phone = norm.normalized.ifBlank { rawRec.phone },
                customFields = rawRec.customFields
            )
            val segInfo = SmsSegmentCalculator.analyze(rendered)
            val partCount = segInfo.segmentCount.coerceAtLeast(1)
            val recId = UUID.randomUUID().toString()

            recipientEntities.add(
                RecipientEntity(
                    id = recId,
                    campaignId = campaignId,
                    name = rawRec.name.trim(),
                    rawPhone = rawRec.phone.trim(),
                    normalizedPhone = norm.normalized,
                    isValid = norm.isValid,
                    validationWarning = norm.warning,
                    groupName = rawRec.groups.firstOrNull() ?: rawRec.group.ifBlank { "Default" },
                    groups = rawRec.groups.ifEmpty { listOf(rawRec.group.ifBlank { "Default" }) },
                    customFields = rawRec.customFields,
                    status = if (norm.isValid) RecipientStatus.PENDING else RecipientStatus.FAILED,
                    renderedMessage = rendered,
                    partCount = partCount,
                    partsSent = 0,
                    partsDelivered = 0,
                    errorCode = if (norm.isValid) null else -1,
                    errorMessage = if (norm.isValid) null else (norm.warning ?: "Invalid phone number"),
                    retryCount = 0,
                    sentAt = null,
                    deliveredAt = null,
                    updatedAt = now
                )
            )

            if (norm.isValid) {
                for (pIdx in 0 until partCount) {
                    partEntities.add(
                        MessagePartEntity(
                            id = "${recId}_$pIdx",
                            campaignId = campaignId,
                            recipientId = recId,
                            partIndex = pIdx,
                            totalParts = partCount,
                            status = PartStatus.PENDING,
                            errorCode = null,
                            errorMessage = null,
                            updatedAt = now
                        )
                    )
                }
            }
        }

        val pendingCount = recipientEntities.count { it.status == RecipientStatus.PENDING }
        val failedCount = recipientEntities.count { it.status == RecipientStatus.FAILED }
        val initialStatus = when {
            recipientEntities.isEmpty() -> CampaignStatus.FAILED
            pendingCount == 0 -> CampaignStatus.FAILED
            confirmedByUser -> CampaignStatus.QUEUED
            else -> CampaignStatus.READY
        }

        val campaign = CampaignEntity(
            id = campaignId,
            clientRequestId = clientRequestId,
            name = name.trim().ifBlank { "Campaign ${now % 10000}" },
            messageTemplate = messageTemplate,
            status = initialStatus,
            simSubscriptionId = simSubscriptionId,
            simDisplayName = simDisplayName,
            batchSize = batchSize.coerceIn(1, 50),
            delayMs = delayMs.coerceIn(500L, 60_000L),
            totalRecipients = recipientEntities.size,
            sentCount = 0,
            deliveredCount = 0,
            failedCount = failedCount,
            unknownCount = 0,
            cancelledCount = 0,
            pendingCount = pendingCount,
            sourceOrigin = sourceOrigin,
            confirmedByUser = confirmedByUser,
            lastError = if (pendingCount == 0) "No valid recipients" else null,
            createdAt = now,
            updatedAt = now,
            startedAt = null,
            completedAt = null
        )

        campaignDao.insert(campaign)
        if (recipientEntities.isNotEmpty()) recipientDao.insertAll(recipientEntities)
        if (partEntities.isNotEmpty()) partDao.insertAll(partEntities)

        campaign.toDomain() to true
    }

    suspend fun confirmAndQueueCampaign(campaignId: String): Campaign? = db.withTransaction {
        val current = campaignDao.getById(campaignId) ?: return@withTransaction null
        if (current.status == CampaignStatus.DRAFT || current.status == CampaignStatus.READY) {
            val updated = current.copy(
                status = CampaignStatus.QUEUED,
                confirmedByUser = true,
                updatedAt = System.currentTimeMillis()
            )
            campaignDao.update(updated)
            updated.toDomain()
        } else {
            current.toDomain()
        }
    }

    suspend fun updateCampaignStatus(campaignId: String, status: CampaignStatus, error: String? = null) {
        if (error != null) {
            campaignDao.updateStatusWithError(campaignId, status, error)
        } else {
            campaignDao.updateStatus(campaignId, status)
        }
    }

    suspend fun markStartedIfNeeded(campaignId: String) = db.withTransaction {
        val c = campaignDao.getById(campaignId) ?: return@withTransaction
        val now = System.currentTimeMillis()
        campaignDao.update(
            c.copy(
                status = CampaignStatus.RUNNING,
                startedAt = c.startedAt ?: now,
                updatedAt = now
            )
        )
    }

    /**
     * Marks any recipients stuck in SENDING from a prior interrupted worker as UNKNOWN.
     * Per safety rules, UNKNOWN recipients are NEVER automatically resent.
     */
    suspend fun markInterruptedSendingAsUnknown(campaignId: String): Int = db.withTransaction {
        val stuck = recipientDao.getInFlightSending(campaignId)
        val now = System.currentTimeMillis()
        for (rec in stuck) {
            recipientDao.updateFailure(
                id = rec.id,
                status = RecipientStatus.UNKNOWN,
                errorCode = null,
                errorMessage = "Worker interrupted before sent confirmation; status uncertain",
                updatedAt = now
            )
            logDao.insert(
                DeliveryLogEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    recipientId = rec.id,
                    phone = rec.normalizedPhone.ifBlank { rec.rawPhone },
                    recipientName = rec.name,
                    status = RecipientStatus.UNKNOWN,
                    partIndex = null,
                    totalParts = rec.partCount,
                    errorCode = null,
                    message = "Submission interrupted before carrier acknowledgment; will not auto-resend",
                    timestamp = now
                )
            )
        }
        recalculateCampaignCounts(campaignId)
        stuck.size
    }

    suspend fun getNextPendingBatch(campaignId: String, limit: Int): List<Recipient> =
        recipientDao.getByStatusLimit(campaignId, RecipientStatus.PENDING, limit).map { it.toDomain() }

    suspend fun markRecipientSending(recipientId: String) {
        recipientDao.updateStatus(recipientId, RecipientStatus.SENDING)
    }

    suspend fun handlePartSentResult(
        campaignId: String,
        recipientId: String,
        partIndex: Int,
        totalParts: Int,
        success: Boolean,
        errorCode: Int?,
        errorMessage: String?
    ) = db.withTransaction {
        val now = System.currentTimeMillis()
        partDao.updatePartStatus(
            recipientId = recipientId,
            partIndex = partIndex,
            status = if (success) PartStatus.SENT else PartStatus.FAILED,
            errorCode = errorCode,
            errorMessage = errorMessage,
            updatedAt = now
        )

        val rec = recipientDao.getById(recipientId) ?: return@withTransaction
        val parts = partDao.getForRecipient(recipientId)
        val sentParts = parts.count { it.status == PartStatus.SENT || it.status == PartStatus.DELIVERED }
        val failedParts = parts.count { it.status == PartStatus.FAILED }

        val newStatus = when {
            failedParts > 0 && sentParts + failedParts == totalParts -> RecipientStatus.FAILED
            failedParts > 0 && sentParts == 0 -> RecipientStatus.FAILED
            sentParts == totalParts -> RecipientStatus.SENT
            else -> rec.status
        }

        recipientDao.update(
            rec.copy(
                status = newStatus,
                partsSent = sentParts,
                errorCode = errorCode ?: rec.errorCode,
                errorMessage = errorMessage ?: rec.errorMessage,
                sentAt = if (newStatus == RecipientStatus.SENT) now else rec.sentAt,
                updatedAt = now
            )
        )

        logDao.insert(
            DeliveryLogEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                recipientId = recipientId,
                phone = rec.normalizedPhone.ifBlank { rec.rawPhone },
                recipientName = rec.name,
                status = if (success) RecipientStatus.SENT else RecipientStatus.FAILED,
                partIndex = partIndex,
                totalParts = totalParts,
                errorCode = errorCode,
                message = if (success) "Part ${partIndex + 1}/$totalParts accepted by carrier"
                else (errorMessage ?: "Send failed (code=$errorCode)"),
                timestamp = now
            )
        )

        recalculateCampaignCounts(campaignId)
    }

    suspend fun handlePartDeliveredResult(
        campaignId: String,
        recipientId: String,
        partIndex: Int,
        totalParts: Int,
        delivered: Boolean
    ) = db.withTransaction {
        val now = System.currentTimeMillis()
        partDao.updatePartStatus(
            recipientId = recipientId,
            partIndex = partIndex,
            status = if (delivered) PartStatus.DELIVERED else PartStatus.FAILED,
            errorCode = null,
            errorMessage = if (delivered) null else "Carrier delivery report failed",
            updatedAt = now
        )

        val rec = recipientDao.getById(recipientId) ?: return@withTransaction
        val parts = partDao.getForRecipient(recipientId)
        val deliveredParts = parts.count { it.status == PartStatus.DELIVERED }
        val newStatus = if (deliveredParts == totalParts) RecipientStatus.DELIVERED else rec.status

        recipientDao.update(
            rec.copy(
                status = newStatus,
                partsDelivered = deliveredParts,
                deliveredAt = if (newStatus == RecipientStatus.DELIVERED) now else rec.deliveredAt,
                updatedAt = now
            )
        )

        logDao.insert(
            DeliveryLogEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                recipientId = recipientId,
                phone = rec.normalizedPhone.ifBlank { rec.rawPhone },
                recipientName = rec.name,
                status = if (delivered) RecipientStatus.DELIVERED else RecipientStatus.FAILED,
                partIndex = partIndex,
                totalParts = totalParts,
                errorCode = null,
                message = if (delivered) "Part ${partIndex + 1}/$totalParts delivered to handset"
                else "Part ${partIndex + 1}/$totalParts delivery failed",
                timestamp = now
            )
        )

        recalculateCampaignCounts(campaignId)
    }

    suspend fun retryFailedRecipients(campaignId: String): Int = db.withTransaction {
        val resetCount = recipientDao.resetFailedToPending(campaignId)
        if (resetCount > 0) {
            campaignDao.updateStatus(campaignId, CampaignStatus.QUEUED)
            recalculateCampaignCounts(campaignId)
        }
        resetCount
    }

    suspend fun cancelCampaign(campaignId: String) = db.withTransaction {
        recipientDao.cancelPending(campaignId)
        campaignDao.updateStatus(campaignId, CampaignStatus.CANCELLED)
        recalculateCampaignCounts(campaignId)
    }

    suspend fun finalizeCampaignIfComplete(campaignId: String) = db.withTransaction {
        val c = campaignDao.getById(campaignId) ?: return@withTransaction
        val recipients = recipientDao.getForCampaign(campaignId)
        val pendingOrSending = recipients.count {
            it.status == RecipientStatus.PENDING || it.status == RecipientStatus.SENDING
        }
        if (pendingOrSending > 0) return@withTransaction

        val failedOrUnknown = recipients.count {
            it.status == RecipientStatus.FAILED || it.status == RecipientStatus.UNKNOWN
        }
        val sentOrDelivered = recipients.count {
            it.status == RecipientStatus.SENT || it.status == RecipientStatus.DELIVERED
        }

        val finalStatus = when {
            c.status == CampaignStatus.CANCELLING || c.status == CampaignStatus.CANCELLED -> CampaignStatus.CANCELLED
            sentOrDelivered == 0 && failedOrUnknown > 0 -> CampaignStatus.FAILED
            failedOrUnknown > 0 -> CampaignStatus.COMPLETED_WITH_ERRORS
            else -> CampaignStatus.COMPLETED
        }

        val now = System.currentTimeMillis()
        campaignDao.update(
            c.copy(
                status = finalStatus,
                completedAt = c.completedAt ?: now,
                updatedAt = now
            )
        )
        recalculateCampaignCounts(campaignId)
    }

    suspend fun recalculateCampaignCounts(campaignId: String) {
        val c = campaignDao.getById(campaignId) ?: return
        val recipients = recipientDao.getForCampaign(campaignId)
        val sent = recipients.count { it.status == RecipientStatus.SENT || it.status == RecipientStatus.DELIVERED }
        val delivered = recipients.count { it.status == RecipientStatus.DELIVERED }
        val failed = recipients.count { it.status == RecipientStatus.FAILED }
        val unknown = recipients.count { it.status == RecipientStatus.UNKNOWN }
        val cancelled = recipients.count { it.status == RecipientStatus.CANCELLED }
        val pending = recipients.count { it.status == RecipientStatus.PENDING || it.status == RecipientStatus.SENDING }

        campaignDao.update(
            c.copy(
                totalRecipients = recipients.size,
                sentCount = sent,
                deliveredCount = delivered,
                failedCount = failed,
                unknownCount = unknown,
                cancelledCount = cancelled,
                pendingCount = pending,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun exportTransferBundle(campaignId: String): CampaignTransferBundle? {
        val c = campaignDao.getById(campaignId) ?: return null
        val recs = recipientDao.getForCampaign(campaignId)
        return CampaignTransferBundle(
            clientRequestId = c.clientRequestId,
            campaignName = c.name,
            messageTemplate = c.messageTemplate,
            batchSize = c.batchSize,
            delayMs = c.delayMs,
            simSubscriptionId = c.simSubscriptionId,
            recipients = recs.map {
                TransferRecipient(
                    name = it.name,
                    phone = it.normalizedPhone.ifBlank { it.rawPhone },
                    group = it.groupName,
                    groups = it.groups,
                    customFields = it.customFields
                )
            }
        )
    }
}
