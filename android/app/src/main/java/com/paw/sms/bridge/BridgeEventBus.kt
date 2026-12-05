package com.paw.sms.bridge

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import javax.inject.Inject
import javax.inject.Singleton

data class BridgeUpdateSignal(
    val campaignId: String,
    val recipientId: String? = null
)

@Singleton
class BridgeEventBus @Inject constructor() {
    private val _events = MutableSharedFlow<BridgeUpdateSignal>(extraBufferCapacity = 64)
    val events: SharedFlow<BridgeUpdateSignal> = _events.asSharedFlow()

    fun emitCampaignUpdate(campaignId: String, recipientId: String? = null) {
        _events.tryEmit(BridgeUpdateSignal(campaignId, recipientId))
    }
}
