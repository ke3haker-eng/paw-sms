package com.paw.sms.sms

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.paw.sms.PawApplication
import com.paw.sms.R
import com.paw.sms.bridge.BridgeEventBus
import com.paw.sms.data.repository.CampaignRepository
import com.paw.sms.domain.model.CampaignStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.delay
import kotlin.math.abs

@HiltWorker
class CampaignWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted workerParams: WorkerParameters,
    private val campaignRepository: CampaignRepository,
    private val smsSender: SmsSender,
    private val simManagerHelper: SimManagerHelper,
    private val rateLimitMonitor: RateLimitMonitor,
    private val bridgeEventBus: BridgeEventBus
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val campaignId = inputData.getString(KEY_CAMPAIGN_ID) ?: return Result.failure()
        val campaign = campaignRepository.getCampaign(campaignId) ?: return Result.failure()

        if (!campaign.confirmedByUser) {
            campaignRepository.updateCampaignStatus(campaignId, CampaignStatus.READY)
            return Result.success()
        }

        if (campaign.status.isTerminal || campaign.status == CampaignStatus.PAUSED) {
            return Result.success()
        }

        trySetForeground(campaign.name, 0, campaign.totalRecipients)

        // Safety: mark any prior SENDING recipients from an interrupted run as UNKNOWN
        campaignRepository.markInterruptedSendingAsUnknown(campaignId)
        campaignRepository.markStartedIfNeeded(campaignId)
        bridgeEventBus.emitCampaignUpdate(campaignId, null)

        while (!isStopped) {
            val current = campaignRepository.getCampaign(campaignId) ?: break

            when (current.status) {
                CampaignStatus.PAUSED -> {
                    bridgeEventBus.emitCampaignUpdate(campaignId, null)
                    return Result.success()
                }
                CampaignStatus.CANCELLING, CampaignStatus.CANCELLED -> {
                    campaignRepository.cancelCampaign(campaignId)
                    bridgeEventBus.emitCampaignUpdate(campaignId, null)
                    return Result.success()
                }
                else -> Unit
            }

            if (!simManagerHelper.hasSendSmsPermission()) {
                campaignRepository.updateCampaignStatus(
                    campaignId,
                    CampaignStatus.PAUSED,
                    "SEND_SMS permission is missing"
                )
                bridgeEventBus.emitCampaignUpdate(campaignId, null)
                return Result.success()
            }

            if (!simManagerHelper.isSubscriptionActive(current.simSubscriptionId)) {
                campaignRepository.updateCampaignStatus(
                    campaignId,
                    CampaignStatus.PAUSED,
                    "Selected SIM is unavailable or removed"
                )
                bridgeEventBus.emitCampaignUpdate(campaignId, null)
                return Result.success()
            }

            val batch = campaignRepository.getNextPendingBatch(campaignId, current.batchSize)
            if (batch.isEmpty()) {
                campaignRepository.finalizeCampaignIfComplete(campaignId)
                bridgeEventBus.emitCampaignUpdate(campaignId, null)
                return Result.success()
            }

            for (recipient in batch) {
                if (isStopped) break

                val latest = campaignRepository.getCampaign(campaignId) ?: break
                if (latest.status == CampaignStatus.PAUSED) {
                    bridgeEventBus.emitCampaignUpdate(campaignId, null)
                    return Result.success()
                }
                if (latest.status == CampaignStatus.CANCELLING || latest.status == CampaignStatus.CANCELLED) {
                    campaignRepository.cancelCampaign(campaignId)
                    bridgeEventBus.emitCampaignUpdate(campaignId, null)
                    return Result.success()
                }

                if (rateLimitMonitor.wasRecentlyRateLimited()) {
                    delay(15_000L)
                }

                campaignRepository.markRecipientSending(recipient.id)
                val sendResult = smsSender.sendSms(
                    campaignId = campaignId,
                    recipient = recipient,
                    subscriptionId = latest.simSubscriptionId
                )

                if (sendResult.isFailure) {
                    val err = sendResult.exceptionOrNull()?.message ?: "Immediate send exception"
                    campaignRepository.handlePartSentResult(
                        campaignId = campaignId,
                        recipientId = recipient.id,
                        partIndex = 0,
                        totalParts = recipient.partCount,
                        success = false,
                        errorCode = -1,
                        errorMessage = err
                    )
                }

                val updated = campaignRepository.getCampaign(campaignId)
                if (updated != null) {
                    val processed = updated.totalRecipients - updated.pendingCount
                    trySetForeground(updated.name, processed, updated.totalRecipients)
                }
                bridgeEventBus.emitCampaignUpdate(campaignId, recipient.id)
            }

            // Wait once after each batch instead of after every single SMS
            val afterBatch = campaignRepository.getCampaign(campaignId)
            if (afterBatch != null && afterBatch.pendingCount > 0 && afterBatch.delayMs > 0L) {
                delay(afterBatch.delayMs)
            }
        }

        campaignRepository.finalizeCampaignIfComplete(campaignId)
        bridgeEventBus.emitCampaignUpdate(campaignId, null)
        return Result.success()
    }

    private suspend fun trySetForeground(name: String, processed: Int, total: Int) {
        try {
            setForeground(createForegroundInfo(name, processed, total))
        } catch (_: Exception) {
            // Do not crash worker if Android 14/15 blocks foreground promotion
        }
    }

    private fun createForegroundInfo(name: String, processed: Int, total: Int): ForegroundInfo {
        val notification: Notification = NotificationCompat.Builder(applicationContext, PawApplication.CHANNEL_CAMPAIGN)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(applicationContext.getString(R.string.campaign_notification_title))
            .setContentText(applicationContext.getString(R.string.campaign_notification_text, name, processed, total))
            .setOngoing(true)
            .setProgress(total.coerceAtLeast(1), processed, total == 0)
            .build()

        val notifId = 2000 + (abs(name.hashCode()) % 1000)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notifId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    companion object {
        const val KEY_CAMPAIGN_ID = "campaign_id"
    }
}
