package com.paw.sms.sms

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.paw.sms.bridge.BridgeEventBus
import com.paw.sms.data.repository.CampaignRepository
import com.paw.sms.domain.model.CampaignStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CampaignController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val campaignRepository: CampaignRepository,
    private val bridgeEventBus: BridgeEventBus
) {
    private val workManager: WorkManager by lazy { WorkManager.getInstance(context) }

    suspend fun confirmAndStart(campaignId: String) {
        val campaign = campaignRepository.confirmAndQueueCampaign(campaignId) ?: return
        if (campaign.status == CampaignStatus.QUEUED) {
            enqueueWorker(campaignId)
        }
        bridgeEventBus.emitCampaignUpdate(campaignId, null)
    }

    suspend fun pause(campaignId: String) {
        campaignRepository.updateCampaignStatus(campaignId, CampaignStatus.PAUSED)
        bridgeEventBus.emitCampaignUpdate(campaignId, null)
    }

    suspend fun resume(campaignId: String) {
        val campaign = campaignRepository.getCampaign(campaignId) ?: return
        if (campaign.status == CampaignStatus.PAUSED || campaign.status == CampaignStatus.QUEUED) {
            campaignRepository.updateCampaignStatus(campaignId, CampaignStatus.QUEUED)
            enqueueWorker(campaignId)
            bridgeEventBus.emitCampaignUpdate(campaignId, null)
        }
    }

    suspend fun cancel(campaignId: String) {
        val campaign = campaignRepository.getCampaign(campaignId) ?: return
        if (campaign.status == CampaignStatus.RUNNING) {
            campaignRepository.updateCampaignStatus(campaignId, CampaignStatus.CANCELLING)
        } else {
            campaignRepository.cancelCampaign(campaignId)
            workManager.cancelUniqueWork(workName(campaignId))
        }
        bridgeEventBus.emitCampaignUpdate(campaignId, null)
    }

    suspend fun retryFailed(campaignId: String): Int {
        val count = campaignRepository.retryFailedRecipients(campaignId)
        if (count > 0) {
            enqueueWorker(campaignId)
            bridgeEventBus.emitCampaignUpdate(campaignId, null)
        }
        return count
    }

    private fun enqueueWorker(campaignId: String) {
        val input = Data.Builder()
            .putString(CampaignWorker.KEY_CAMPAIGN_ID, campaignId)
            .build()
        val request = OneTimeWorkRequestBuilder<CampaignWorker>()
            .setInputData(input)
            .addTag("paw_campaign_$campaignId")
            .build()
        workManager.enqueueUniqueWork(
            workName(campaignId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun workName(campaignId: String) = "paw_campaign_work_$campaignId"
}
