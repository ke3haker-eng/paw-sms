package com.paw.sms.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CampaignStatus {
    DRAFT,
    READY,
    QUEUED,
    RUNNING,
    PAUSED,
    CANCELLING,
    CANCELLED,
    COMPLETED,
    COMPLETED_WITH_ERRORS,
    FAILED;

    val isTerminal: Boolean
        get() = this == CANCELLED || this == COMPLETED || this == COMPLETED_WITH_ERRORS || this == FAILED

    val isActive: Boolean
        get() = this == QUEUED || this == RUNNING || this == PAUSED || this == CANCELLING
}

@Serializable
enum class RecipientStatus {
    PENDING,
    SENDING,
    SENT,
    DELIVERED,
    FAILED,
    CANCELLED,
    UNKNOWN
}

@Serializable
enum class PartStatus {
    PENDING,
    SENT,
    DELIVERED,
    FAILED,
    UNKNOWN
}

@Serializable
data class Campaign(
    val id: String,
    val clientRequestId: String,
    val name: String,
    val messageTemplate: String,
    val status: CampaignStatus,
    val simSubscriptionId: Int = -1,
    val simDisplayName: String = "",
    val batchSize: Int = 10,
    val delayMs: Long = 2000L,
    val totalRecipients: Int = 0,
    val sentCount: Int = 0,
    val deliveredCount: Int = 0,
    val failedCount: Int = 0,
    val unknownCount: Int = 0,
    val cancelledCount: Int = 0,
    val pendingCount: Int = 0,
    val sourceOrigin: String = "android",
    val confirmedByUser: Boolean = false,
    val lastError: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val startedAt: Long? = null,
    val completedAt: Long? = null
)

@Serializable
data class Recipient(
    val id: String,
    val campaignId: String? = null,
    val name: String = "",
    val rawPhone: String,
    val normalizedPhone: String,
    val isValid: Boolean = true,
    val validationWarning: String? = null,
    val groupName: String = "Default",
    val groups: List<String> = emptyList(),
    val customFields: Map<String, String> = emptyMap(),
    val status: RecipientStatus = RecipientStatus.PENDING,
    val renderedMessage: String = "",
    val partCount: Int = 1,
    val partsSent: Int = 0,
    val partsDelivered: Int = 0,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val sentAt: Long? = null,
    val deliveredAt: Long? = null,
    val updatedAt: Long = System.currentTimeMillis()
) {
    fun effectiveGroups(): List<String> =
        if (groups.isNotEmpty()) groups else listOf(groupName.ifBlank { "Default" })
}

@Serializable
data class MessagePart(
    val id: String,
    val campaignId: String,
    val recipientId: String,
    val partIndex: Int,
    val totalParts: Int,
    val status: PartStatus = PartStatus.PENDING,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class SimInfo(
    val subscriptionId: Int,
    val slotIndex: Int,
    val displayName: String,
    val carrierName: String,
    val number: String = "",
    val countryIso: String = ""
)

@Serializable
data class Template(
    val id: String,
    val name: String,
    val body: String,
    val category: String = "General",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class DeliveryLog(
    val id: String,
    val campaignId: String,
    val recipientId: String,
    val phone: String,
    val recipientName: String,
    val status: RecipientStatus,
    val partIndex: Int? = null,
    val totalParts: Int? = null,
    val errorCode: Int? = null,
    val message: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Serializable
data class CampaignTransferBundle(
    val format: String = "paw-campaign-v1",
    val exportedAt: Long = System.currentTimeMillis(),
    val clientRequestId: String,
    val campaignName: String,
    val messageTemplate: String,
    val batchSize: Int = 10,
    val delayMs: Long = 2000L,
    val simSubscriptionId: Int = -1,
    val recipients: List<TransferRecipient>
)

@Serializable
data class TransferRecipient(
    val name: String = "",
    val phone: String,
    val group: String = "Default",
    val groups: List<String> = emptyList(),
    val customFields: Map<String, String> = emptyMap()
)
