package com.paw.sms.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paw.sms.bridge.BridgeService
import com.paw.sms.bridge.LocalBridgeServer
import com.paw.sms.bridge.NetworkAddressHelper
import com.paw.sms.data.repository.CampaignRepository
import com.paw.sms.data.repository.RecipientRepository
import com.paw.sms.data.repository.TemplateRepository
import com.paw.sms.data.security.TokenStorage
import com.paw.sms.domain.model.Campaign
import com.paw.sms.domain.model.CampaignTransferBundle
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.SimInfo
import com.paw.sms.domain.model.Template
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.UUID
import javax.inject.Inject

data class DeviceContact(val name: String, val phone: String)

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
    val showOnboarding: Boolean = false,
    val statusMessage: String? = null
)

@HiltViewModel
class MainViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val campaignRepository: CampaignRepository,
    private val recipientRepository: RecipientRepository,
    private val templateRepository: TemplateRepository,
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

    val templates: StateFlow<List<Template>> = templateRepository.observeTemplates()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val groups: StateFlow<List<String>> = combine(
        recipientRepository.observeGroups(),
        addressBook
    ) { savedGroups, recs ->
        val recGroups = recs.flatMap { it.effectiveGroups() }
        (listOf("Default") + savedGroups + recGroups).distinct().sorted()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), listOf("Default"))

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
                defaultRegion = tokenStorage.getDefaultRegion(),
                showOnboarding = !tokenStorage.isOnboardingCompleted()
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

    suspend fun loadDeviceContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) return@withContext emptyList()

        val result = LinkedHashMap<String, DeviceContact>()
        val cursor = context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER
            ),
            null,
            null,
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
        )
        cursor?.use { c ->
            val nameIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val name = if (nameIdx >= 0) c.getString(nameIdx).orEmpty().trim() else ""
                val raw = if (numIdx >= 0) c.getString(numIdx).orEmpty().trim() else ""
                if (raw.isNotBlank()) {
                    val key = raw.replace(Regex("""[\s\-()]"""), "")
                    if (!result.containsKey(key)) {
                        result[key] = DeviceContact(name = name, phone = raw)
                    }
                }
            }
        }
        result.values.toList()
    }

    fun addRecipientsBatch(contacts: List<DeviceContact>, groups: List<String>) {
        if (contacts.isEmpty()) return
        viewModelScope.launch {
            val region = tokenStorage.getDefaultRegion()
            for (c in contacts) {
                recipientRepository.addRecipient(
                    name = c.name,
                    rawPhone = c.phone,
                    groups = groups,
                    customFields = emptyMap(),
                    defaultRegion = region
                )
            }
            _uiState.update { it.copy(statusMessage = "Added/merged ${contacts.size} contacts") }
        }
    }

    fun addRecipient(
        name: String,
        phone: String,
        groups: List<String>,
        customFields: Map<String, String> = emptyMap()
    ) {
        viewModelScope.launch {
            val (_, isNew) = recipientRepository.addRecipient(
                name = name,
                rawPhone = phone,
                groups = groups,
                customFields = customFields,
                defaultRegion = tokenStorage.getDefaultRegion()
            )
            _uiState.update {
                it.copy(statusMessage = if (isNew) "Recipient saved" else "Updated existing number & merged groups")
            }
        }
    }

    fun updateRecipient(
        id: String,
        name: String,
        groups: List<String>,
        customFields: Map<String, String>
    ) {
        viewModelScope.launch {
            recipientRepository.updateRecipient(id, name, groups, customFields)
            _uiState.update { it.copy(statusMessage = "Recipient updated") }
        }
    }

    fun deleteRecipient(id: String) {
        viewModelScope.launch {
            recipientRepository.deleteRecipient(id)
        }
    }

    fun createGroup(name: String) {
        viewModelScope.launch {
            recipientRepository.createGroup(name)
            _uiState.update { it.copy(statusMessage = "Group '$name' created") }
        }
    }

    fun deleteGroup(name: String) {
        viewModelScope.launch {
            recipientRepository.deleteGroup(name)
            _uiState.update { it.copy(statusMessage = "Group '$name' deleted (contacts kept)") }
        }
    }

    fun assignRecipientsToGroup(recipientIds: Set<String>, groupName: String, add: Boolean) {
        viewModelScope.launch {
            recipientRepository.assignRecipientsToGroup(recipientIds, groupName, add)
            _uiState.update {
                it.copy(statusMessage = if (add) "Added ${recipientIds.size} to $groupName" else "Removed from $groupName")
            }
        }
    }

    fun saveTemplate(name: String, body: String) {
        viewModelScope.launch {
            templateRepository.saveTemplate(name, body)
            _uiState.update { it.copy(statusMessage = "Template saved") }
        }
    }

    fun deleteTemplate(id: String) {
        viewModelScope.launch {
            templateRepository.deleteTemplate(id)
        }
    }

    fun importCsvOrTxt(content: String, isCsv: Boolean) {
        viewModelScope.launch {
            val rows = if (isCsv) CsvParser.parseCsv(content) else CsvParser.parseTxtOrBulk(content)
            val count = recipientRepository.importParsedRows(rows, tokenStorage.getDefaultRegion())
            _uiState.update { it.copy(statusMessage = "Imported/merged $count recipients") }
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

    fun createQuickCampaign(
        name: String,
        message: String,
        recipients: List<Recipient>,
        batchSize: Int = 10,
        delayMs: Long = 2000L
    ) {
        viewModelScope.launch {
            val sims = simManagerHelper.getActiveSims()
            val selectedSim = sims.firstOrNull { it.subscriptionId == _uiState.value.selectedSimId } ?: sims.firstOrNull()
            val (campaign, _) = campaignRepository.createOrGetCampaign(
                clientRequestId = UUID.randomUUID().toString(),
                name = name,
                messageTemplate = message,
                recipients = recipients.map {
                    TransferRecipient(
                        name = it.name,
                        phone = it.normalizedPhone.ifBlank { it.rawPhone },
                        group = it.effectiveGroups().firstOrNull() ?: "Default",
                        groups = it.effectiveGroups(),
                        customFields = it.customFields
                    )
                },
                simSubscriptionId = selectedSim?.subscriptionId ?: -1,
                simDisplayName = selectedSim?.displayName ?: "Default SIM",
                batchSize = batchSize,
                delayMs = delayMs,
                defaultRegion = tokenStorage.getDefaultRegion(),
                sourceOrigin = "android",
                confirmedByUser = false
            )
            _uiState.update { it.copy(statusMessage = "Created '${campaign.name}'. Confirm to start sending.") }
        }
    }

    suspend fun getCampaignRecipients(campaignId: String): List<Recipient> =
        campaignRepository.getCampaignRecipients(campaignId)

    suspend fun buildCampaignCsvReport(campaignId: String): String {
        val recs = campaignRepository.getCampaignRecipients(campaignId)
        val sb = StringBuilder("\uFEFFName,Phone,Status,PartsSent,PartsDelivered,Error\n")
        for (r in recs) {
            val safeName = "\"${r.name.replace("\"", "\"\"")}\""
            val safeErr = "\"${(r.errorMessage ?: "").replace("\"", "\"\"")}\""
            sb.append("$safeName,${r.normalizedPhone},${r.status},${r.partsSent}/${r.partCount},${r.partsDelivered}/${r.partCount},$safeErr\n")
        }
        return sb.toString()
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

    fun completeOnboarding() {
        tokenStorage.setOnboardingCompleted(true)
        _uiState.update { it.copy(showOnboarding = false) }
    }

    fun replayOnboarding() {
        _uiState.update { it.copy(showOnboarding = true) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }
}
