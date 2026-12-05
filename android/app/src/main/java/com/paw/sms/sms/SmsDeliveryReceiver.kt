package com.paw.sms.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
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

class SmsDeliveryReceiver : BroadcastReceiver() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ReceiverEntryPoint {
        fun campaignRepository(): CampaignRepository
        fun bridgeEventBus(): BridgeEventBus
    }

    override fun onReceive(context: Context, intent: Intent) {
        val campaignId = intent.getStringExtra(SmsSentReceiver.EXTRA_CAMPAIGN_ID) ?: return
        val recipientId = intent.getStringExtra(SmsSentReceiver.EXTRA_RECIPIENT_ID) ?: return
        val partIndex = intent.getIntExtra(SmsSentReceiver.EXTRA_PART_INDEX, 0)
        val totalParts = intent.getIntExtra(SmsSentReceiver.EXTRA_TOTAL_PARTS, 1)

        val delivered = resultCode == Activity.RESULT_OK
        val pendingResult = goAsync()
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            ReceiverEntryPoint::class.java
        )

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                entryPoint.campaignRepository().handlePartDeliveredResult(
                    campaignId = campaignId,
                    recipientId = recipientId,
                    partIndex = partIndex,
                    totalParts = totalParts,
                    delivered = delivered
                )
                entryPoint.bridgeEventBus().emitCampaignUpdate(campaignId, recipientId)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
