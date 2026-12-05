package com.paw.sms.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import com.paw.sms.bridge.BridgeEventBus
import com.paw.sms.data.repository.CampaignRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsSentReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun campaignRepository(): CampaignRepository
        fun bridgeEventBus(): BridgeEventBus
        fun rateLimitMonitor(): RateLimitMonitor
    }

    override fun onReceive(context: Context, intent: Intent) {
        val campaignId = intent.getStringExtra(EXTRA_CAMPAIGN_ID) ?: return
        val recipientId = intent.getStringExtra(EXTRA_RECIPIENT_ID) ?: return
        val partIndex = intent.getIntExtra(EXTRA_PART_INDEX, 0)
        val totalParts = intent.getIntExtra(EXTRA_TOTAL_PARTS, 1)

        val resultCode = resultCode
        val errorCode = intent.getIntExtra("errorCode", resultCode)
        val success = resultCode == Activity.RESULT_OK
        val errorMessage = if (success) null else mapResultCodeToMessage(resultCode, errorCode)

        val pendingResult = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        )

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                if (!success && resultCode == SmsManager.RESULT_ERROR_LIMIT_EXCEEDED) {
                    entryPoint.rateLimitMonitor().recordRateLimitHit()
                }
                entryPoint.campaignRepository().handlePartSentResult(
                    campaignId = campaignId,
                    recipientId = recipientId,
                    partIndex = partIndex,
                    totalParts = totalParts,
                    success = success,
                    errorCode = if (success) null else errorCode,
                    errorMessage = errorMessage
                )
                entryPoint.campaignRepository().finalizeCampaignIfComplete(campaignId)
                entryPoint.bridgeEventBus().emitCampaignUpdate(campaignId, recipientId)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        const val EXTRA_CAMPAIGN_ID = "extra_campaign_id"
        const val EXTRA_RECIPIENT_ID = "extra_recipient_id"
        const val EXTRA_PART_INDEX = "extra_part_index"
        const val EXTRA_TOTAL_PARTS = "extra_total_parts"

        fun mapResultCodeToMessage(resultCode: Int, errorCode: Int): String = when (resultCode) {
            SmsManager.RESULT_ERROR_GENERIC_FAILURE -> "Carrier generic failure (code=$errorCode)"
            SmsManager.RESULT_ERROR_RADIO_OFF -> "Cellular radio is turned off"
            SmsManager.RESULT_ERROR_NULL_PDU -> "Null PDU provided"
            SmsManager.RESULT_ERROR_NO_SERVICE -> "No cellular service"
            SmsManager.RESULT_ERROR_LIMIT_EXCEEDED -> "Carrier SMS rate limit exceeded"
            SmsManager.RESULT_ERROR_FDN_CHECK_FAILURE -> "Fixed dialing number check failed"
            SmsManager.RESULT_ERROR_SHORT_CODE_NOT_ALLOWED -> "Short code not allowed"
            SmsManager.RESULT_ERROR_SHORT_CODE_NEVER_ALLOWED -> "Short code blocked by user/carrier"
            else -> "SMS send failed (resultCode=$resultCode, errorCode=$errorCode)"
        }
    }
}
