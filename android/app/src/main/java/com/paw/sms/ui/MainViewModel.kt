package com.paw.sms.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paw.sms.bridge.BridgeService
import com.paw.sms.bridge.LocalBridgeServer
import com.paw.sms.bridge.NetworkAddressHelper
import com.paw.sms.data.repository.CampaignRepository
import com.paw.sms.data.repository.RecipientRepository
import com.paw.sms.data.security.TokenStorage
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignTransferBundle
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.SimInfo
import com.paw.sms.domain.model.TransferRecipient
import com.paw.sms.domain.util.CsvParser
import com.paw.sms.sms.CampaignController
import com.paw.sms.sms.SimManagerHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

data class BridgeUiState(
    val isRunning: Boolean = false,
    val bridgeUrl: String = "",
    val pairingPin: String? = null,
    val isPaired: Boolean = false,
    val pairedClientName: String? = null,
    val isWifiConnected: Boolean = false,
    val sims: List<SimInfo> = emptyList(),
    val selectedSimId: Int = -1,
    val requireConfirmation: Boolean = true,
    val defaultRegion: String = "PS",
    val statusMessage: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val campaignRepository: CampaignRepository,
    private val recipientRepository: RecipientRepository,
    private val campaignController: CampaignController,
    private val simManagerHelper: SimManagerHelper,
    private val localBridgeServer: LocalBridgeServer,
    private val networkAddressHelper: NetworkAddressHelper,
    private val tokenStorage: TokenStorage,
    private val json: Json
) : ViewModel() {

    val campaigns: StateFlow<List<Campaign>> = campaignRepository.observeAllCampaigns()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val addressBook: StateFlow<List<Recipient>> = recipientRepository.observeAddressBook()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _uiState = MutableStateFlow(BridgeUiState())
    val uiState: StateFlow<BridgeUiState> = _uiState.asStateFlow()

    init {
        refreshStatus()
    }

    fun refreshStatus() {
        val sims = simManagerHelper.getActiveSims()
        _uiState.update { state ->
            state.copy(
                isRunning = localBridgeServer.isRunning,
                bridgeUrl = localBridgeServer.boundUrl.ifBlank {
                    "http://${networkAddressHelper.getLocalBindAddress().hostAddress}:${tokenStorage.getBridgePort()}"
                },
                pairingPin = tokenStorage.getActivePinIfValid(),
                isPaired = tokenStorage.isPaired(),
                pairedClientName = tokenStorage.getPairedClientName(),
                isWifiConnected = networkAddressHelper.isWifiConnected(),
                sims = sims,
                selectedSimId = if (state.selectedSimId != -1) state.selectedSimId else (sims.firstOrNull()?.subscriptionId ?: -1),
                requireConfirmation = tokenStorage.isDeviceConfirmationRequired(),
                defaultRegion = tokenStorage.getDefaultRegion()
            )
        }
    }

    fun startBridge() {
        BridgeService.start(context)
        localBridgeServer.start()
        refreshStatus()
    }

    fun stopBridge() {
        BridgeService.stop(context)
        localBridgeServer.stop()
        refreshStatus()
    }

    fun generatePin() {
        localBridgeServer.resetPairingRateLimit()
        val pin = tokenStorage.generatePairingPin()
        _uiState.update { it.copy(pairingPin = pin) }
    }

    fun revokePairing() {
        tokenStorage.revokePairing()
        refreshStatus()
    }

    fun selectSim(subscriptionId: Int) {
        _uiState.update { it.copy(selectedSimId = subscriptionId) }
    }

    fun setRequireConfirmation(required: Boolean) {
        tokenStorage.setDeviceConfirmationRequired(required)
        refreshStatus()
    }

    fun setDefaultRegion(region: String) {
        tokenStorage.setDefaultRegion(region)
        refreshStatus()
    }

    fun addRecipient(name: String, phone: String, group: String) {
        viewModelScope.launch {
            recipientRepository.addRecipient(name, phone, group, emptyMap(), tokenStorage.getDefaultRegion())
            _uiState.update { it.copy(statusMessage = "Recipient saved") }
        }
    }

    fun deleteRecipient(id: String) {
        viewModelScope.launch {
            recipientRepository.deleteRecipient(id)
        }
    }

    fun importCsvOrTxt(content: String, isCsv: Boolean) {
        viewModelScope.launch {
            val rows = if (isCsv) CsvParser.parseCsv(content) else CsvParser.parseTxtOrBulk(content)
            val count = recipientRepository.importParsedRows(rows, tokenStorage.getDefaultRegion())
            _uiState.update { it.copy(statusMessage = "Imported $count recipients") }
        }
    }

    fun importTransferBundle(rawJson: String) {
        viewModelScope.launch {
            val bundle = runCatching { json.decodeFromString<CampaignTransferBundle>(rawJson) }.getOrNull()
            if (bundle == null || bundle.recipients.isEmpty() || bundle.messageTemplate.isBlank()) {
                _uiState.update { it.copy(statusMessage = "Invalid .paw.json campaign bundle") }
                return@launch
            }
            val sims = simManagerHelper.getActiveSims()
            val selectedSim = sims.firstOrNull { it.subscriptionId == _uiState.value.selectedSimId } ?: sims.firstOrNull()
            val (campaign, created) = campaignRepository.createOrGetCampaign(
                clientRequestId = bundle.clientRequestId,
                name = bundle.campaignName,
                messageTemplate = bundle.messageTemplate,
                recipients = bundle.recipients,
                simSubscriptionId = selectedSim?.subscriptionId ?: -1,
                simDisplayName = selectedSim?.displayName ?: "Default SIM",
                batchSize = bundle.batchSize,
                delayMs = bundle.delayMs,
                defaultRegion = tokenStorage.getDefaultRegion(),
                sourceOrigin = "file-import",
                confirmedByUser = false
            )
            _uiState.update {
                it.copy(
                    statusMessage = if (created) "Imported campaign '${campaign.name}' (awaiting confirmation)"
                    else "Campaign '${campaign.name}' already exists"
                )
            }
        }
    }

    fun createQuickCampaign(name: String, message: String, recipients: List<Recipient>) {
        viewModelScope.launch {
            val sims = simManagerHelper.getActiveSims()
            val selectedSim = sims.firstOrNull { it.subscriptionId == _uiState.value.selectedSimId } ?: sims.firstOrNull()
            val (campaign, _) = campaignRepository.createOrGetCampaign(
                clientRequestId = UUID.randomUUID().toString(),
                name = name,
                messageTemplate = message,
                recipients = recipients.map {
                    TransferRecipient(it.name, it.normalizedPhone.ifBlank { it.rawPhone }, it.groupName, it.customFields)
                },
                simSubscriptionId = selectedSim?.subscriptionId ?: -1,
                simDisplayName = selectedSim?.displayName ?: "Default SIM",
                batchSize = 10,
                delayMs = 2000L,
                defaultRegion = tokenStorage.getDefaultRegion(),
                sourceOrigin = "android",
                confirmedByUser = false
            )
            _uiState.update { it.copy(statusMessage = "Created '${campaign.name}'. Confirm to start sending.") }
        }
    }

    fun confirmAndStartCampaign(campaignId: String) {
        viewModelScope.launch { campaignController.confirmAndStart(campaignId) }
    }

    fun pauseCampaign(campaignId: String) {
        viewModelScope.launch { campaignController.pause(campaignId) }
    }

    fun resumeCampaign(campaignId: String) {
        viewModelScope.launch { campaignController.resume(campaignId) }
    }

    fun cancelCampaign(campaignId: String) {
        viewModelScope.launch { campaignController.cancel(campaignId) }
    }

    fun retryFailed(campaignId: String) {
        viewModelScope.launch {
            val retried = campaignController.retryFailed(campaignId)
            _uiState.update { it.copy(statusMessage = "Retrying $retried failed recipients") }
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
