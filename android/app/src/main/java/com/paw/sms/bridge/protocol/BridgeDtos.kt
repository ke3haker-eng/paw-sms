package com.paw.sms.bridge.protocol

import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.DeliveryLog
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.SimInfo
import com.paw.sms.domain.model.TransferRecipient
import kotlinx.serialization.Serializable

@Serializable
data class HealthResponse(
    val ok: Boolean = true,
    val app: String = "PAW-SMS",
    val version: String = "1.4.0",
    val deviceName: String,
    val paired: Boolean,
    val bridgeUrl: String
)

@Serializable
data class PairRequest(
    val pin: String,
    val clientName: String = "PAW Web Dashboard"
)

@Serializable
data class PairResponse(
    val token: String,
    val deviceName: String,
    val sims: List<SimInfo>
)

@Serializable
data class DeviceStatusResponse(
    val deviceName: String,
    val paired: Boolean,
    val pairedClientName: String?,
    val requireDeviceConfirmation: Boolean,
    val sendSmsPermission: Boolean,
    val readPhoneStatePermission: Boolean,
    val sims: List<SimInfo>,
    val activeCampaign: Campaign?,
    val bridgeUrl: String
)

@Serializable
data class CreateCampaignRequest(
    val clientRequestId: String,
    val name: String,
    val messageTemplate: String,
    val simSubscriptionId: Int = -1,
    val batchSize: Int = 10,
    val delayMs: Long = 2000L,
    val recipients: List<TransferRecipient>
)

@Serializable
data class CreateCampaignResponse(
    val campaign: Campaign,
    val created: Boolean,
    val awaitingDeviceConfirmation: Boolean
)

@Serializable
data class CampaignDetailResponse(
    val campaign: Campaign,
    val recipients: List<Recipient>
)

@Serializable
data class CampaignLogsResponse(
    val campaignId: String,
    val logs: List<DeliveryLog>
)

@Serializable
data class ActionResponse(
    val ok: Boolean,
    val message: String,
    val campaign: Campaign? = null
)

@Serializable
data class ErrorResponse(
    val ok: Boolean = false,
    val error: String,
    val code: String
)

@Serializable
data class WsEvent(
    val type: String,
    val campaignId: String? = null,
    val recipientId: String? = null,
    val campaign: Campaign? = null,
    val timestamp: Long = System.currentTimeMillis()
)
