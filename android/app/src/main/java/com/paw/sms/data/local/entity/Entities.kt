package com.paw.sms.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.DeliveryLog
import com.paw.sms.domain.model.MessagePart
import com.paw.sms.domain.model.PartStatus
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.RecipientStatus
import com.paw.sms.domain.model.Template

@Entity(
    tableName = "campaigns",
    indices = [
        Index(value = ["clientRequestId"], unique = true),
        Index(value = ["status"])
    ]
)
data class CampaignEntity(
    @PrimaryKey val id: String,
    val clientRequestId: String,
    val name: String,
    val messageTemplate: String,
    val status: CampaignStatus,
    val simSubscriptionId: Int,
    val simDisplayName: String,
    val batchSize: Int,
    val delayMs: Long,
    val totalRecipients: Int,
    val sentCount: Int,
    val deliveredCount: Int,
    val failedCount: Int,
    val unknownCount: Int,
    val cancelledCount: Int,
    val pendingCount: Int,
    val sourceOrigin: String,
    val confirmedByUser: Boolean,
    val lastError: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val startedAt: Long?,
    val completedAt: Long?
) {
    fun toDomain() = Campaign(
        id = id,
        clientRequestId = clientRequestId,
        name = name,
        messageTemplate = messageTemplate,
        status = status,
        simSubscriptionId = simSubscriptionId,
        simDisplayName = simDisplayName,
        batchSize = batchSize,
        delayMs = delayMs,
        totalRecipients = totalRecipients,
        sentCount = sentCount,
        deliveredCount = deliveredCount,
        failedCount = failedCount,
        unknownCount = unknownCount,
        cancelledCount = cancelledCount,
        pendingCount = pendingCount,
        sourceOrigin = sourceOrigin,
        confirmedByUser = confirmedByUser,
        lastError = lastError,
        createdAt = createdAt,
        updatedAt = updatedAt,
        startedAt = startedAt,
        completedAt = completedAt
    )

    companion object {
        fun fromDomain(c: Campaign) = CampaignEntity(
            id = c.id,
            clientRequestId = c.clientRequestId,
            name = c.name,
            messageTemplate = c.messageTemplate,
            status = c.status,
            simSubscriptionId = c.simSubscriptionId,
            simDisplayName = c.simDisplayName,
            batchSize = c.batchSize,
            delayMs = c.delayMs,
            totalRecipients = c.totalRecipients,
            sentCount = c.sentCount,
            deliveredCount = c.deliveredCount,
            failedCount = c.failedCount,
            unknownCount = c.unknownCount,
            cancelledCount = c.cancelledCount,
            pendingCount = c.pendingCount,
            sourceOrigin = c.sourceOrigin,
            confirmedByUser = c.confirmedByUser,
            lastError = c.lastError,
            createdAt = c.createdAt,
            updatedAt = c.updatedAt,
            startedAt = c.startedAt,
            completedAt = c.completedAt
        )
    }
}

@Entity(
    tableName = "recipients",
    indices = [
        Index(value = ["campaignId"]),
        Index(value = ["normalizedPhone"]),
        Index(value = ["groupName"]),
        Index(value = ["status"])
    ]
)
data class RecipientEntity(
    @PrimaryKey val id: String,
    val campaignId: String?,
    val name: String,
    val rawPhone: String,
    val normalizedPhone: String,
    val isValid: Boolean,
    val validationWarning: String?,
    val groupName: String,
    val groups: List<String> = emptyList(),
    val customFields: Map<String, String>,
    val status: RecipientStatus,
    val renderedMessage: String,
    val partCount: Int,
    val partsSent: Int,
    val partsDelivered: Int,
    val errorCode: Int?,
    val errorMessage: String?,
    val retryCount: Int,
    val sentAt: Long?,
    val deliveredAt: Long?,
    val updatedAt: Long
) {
    fun toDomain() = Recipient(
        id = id,
        campaignId = campaignId,
        name = name,
        rawPhone = rawPhone,
        normalizedPhone = normalizedPhone,
        isValid = isValid,
        validationWarning = validationWarning,
        groupName = groupName,
        groups = if (groups.isNotEmpty()) groups else listOf(groupName.ifBlank { "Default" }),
        customFields = customFields,
        status = status,
        renderedMessage = renderedMessage,
        partCount = partCount,
        partsSent = partsSent,
        partsDelivered = partsDelivered,
        errorCode = errorCode,
        errorMessage = errorMessage,
        retryCount = retryCount,
        sentAt = sentAt,
        deliveredAt = deliveredAt,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(r: Recipient): RecipientEntity {
            val effGroups = r.effectiveGroups()
            return RecipientEntity(
                id = r.id,
                campaignId = r.campaignId,
                name = r.name,
                rawPhone = r.rawPhone,
                normalizedPhone = r.normalizedPhone,
                isValid = r.isValid,
                validationWarning = r.validationWarning,
                groupName = effGroups.firstOrNull() ?: "Default",
                groups = effGroups,
                customFields = r.customFields,
                status = r.status,
                renderedMessage = r.renderedMessage,
                partCount = r.partCount,
                partsSent = r.partsSent,
                partsDelivered = r.partsDelivered,
                errorCode = r.errorCode,
                errorMessage = r.errorMessage,
                retryCount = r.retryCount,
                sentAt = r.sentAt,
                deliveredAt = r.deliveredAt,
                updatedAt = r.updatedAt
            )
        }
    }
}

@Entity(tableName = "groups")
data class GroupEntity(
    @PrimaryKey val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "message_parts",
    foreignKeys = [
        ForeignKey(
            entity = RecipientEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipientId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["campaignId"]),
        Index(value = ["recipientId"])
    ]
)
data class MessagePartEntity(
    @PrimaryKey val id: String,
    val campaignId: String,
    val recipientId: String,
    val partIndex: Int,
    val totalParts: Int,
    val status: PartStatus,
    val errorCode: Int?,
    val errorMessage: String?,
    val updatedAt: Long
) {
    fun toDomain() = MessagePart(
        id = id,
        campaignId = campaignId,
        recipientId = recipientId,
        partIndex = partIndex,
        totalParts = totalParts,
        status = status,
        errorCode = errorCode,
        errorMessage = errorMessage,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(p: MessagePart) = MessagePartEntity(
            id = p.id,
            campaignId = p.campaignId,
            recipientId = p.recipientId,
            partIndex = p.partIndex,
            totalParts = p.totalParts,
            status = p.status,
            errorCode = p.errorCode,
            errorMessage = p.errorMessage,
            updatedAt = p.updatedAt
        )
    }
}

@Entity(tableName = "templates")
data class TemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val body: String,
    val category: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain() = Template(id, name, body, category, createdAt, updatedAt)

    companion object {
        fun fromDomain(t: Template) = TemplateEntity(
            t.id, t.name, t.body, t.category, t.createdAt, t.updatedAt
        )
    }
}

@Entity(
    tableName = "delivery_logs",
    indices = [Index(value = ["campaignId"]), Index(value = ["timestamp"])]
)
data class DeliveryLogEntity(
    @PrimaryKey val id: String,
    val campaignId: String,
    val recipientId: String,
    val phone: String,
    val recipientName: String,
    val status: RecipientStatus,
    val partIndex: Int?,
    val totalParts: Int?,
    val errorCode: Int?,
    val message: String,
    val timestamp: Long
) {
    fun toDomain() = DeliveryLog(
        id = id,
        campaignId = campaignId,
        recipientId = recipientId,
        phone = phone,
        recipientName = recipientName,
        status = status,
        partIndex = partIndex,
        totalParts = totalParts,
        errorCode = errorCode,
        message = message,
        timestamp = timestamp
    )

    companion object {
        fun fromDomain(l: DeliveryLog) = DeliveryLogEntity(
            l.id, l.campaignId, l.recipientId, l.phone, l.recipientName,
            l.status, l.partIndex, l.totalParts, l.errorCode, l.message, l.timestamp
        )
    }
}
