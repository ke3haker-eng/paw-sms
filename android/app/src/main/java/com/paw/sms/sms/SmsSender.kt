package com.paw.sms.sms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.paw.sms.domain.model.Recipient
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class RateLimitMonitor @Inject constructor() {
    private val lastRateLimitAt = AtomicLong(0L)

    fun recordRateLimitHit() {
        lastRateLimitAt.set(System.currentTimeMillis())
    }

    fun wasRecentlyRateLimited(windowMs: Long = 15_000L): Boolean =
        System.currentTimeMillis() - lastRateLimitAt.get() < windowMs
}

@Singleton
class SmsSender @Inject constructor(
    @ApplicationContext private val context: Context,
    private val simManagerHelper: SimManagerHelper
) {
    fun sendSms(
        campaignId: String,
        recipient: Recipient,
        subscriptionId: Int
    ): Result<Int> {
        if (!simManagerHelper.hasSendSmsPermission()) {
            return Result.failure(SecurityException("SEND_SMS permission not granted"))
        }
        val smsManager = simManagerHelper.resolveSmsManager(subscriptionId)
            ?: return Result.failure(IllegalStateException("SmsManager unavailable for SIM $subscriptionId"))

        val destination = recipient.normalizedPhone.ifBlank { recipient.rawPhone }
        val message = recipient.renderedMessage
        if (destination.isBlank() || message.isBlank()) {
            return Result.failure(IllegalArgumentException("Destination phone or message is empty"))
        }

        val parts = smsManager.divideMessage(message)
        if (parts.isNullOrEmpty()) {
            return Result.failure(IllegalStateException("divideMessage returned empty parts"))
        }

        val totalParts = parts.size
        val sentIntents = ArrayList<PendingIntent>(totalParts)
        val deliveryIntents = ArrayList<PendingIntent>(totalParts)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }

        for (i in 0 until totalParts) {
            val reqCode = abs("${recipient.id}_$i".hashCode())
            val sentIntent = Intent(context, SmsSentReceiver::class.java).apply {
                putExtra(SmsSentReceiver.EXTRA_CAMPAIGN_ID, campaignId)
                putExtra(SmsSentReceiver.EXTRA_RECIPIENT_ID, recipient.id)
                putExtra(SmsSentReceiver.EXTRA_PART_INDEX, i)
                putExtra(SmsSentReceiver.EXTRA_TOTAL_PARTS, totalParts)
            }
            val deliveryIntent = Intent(context, SmsDeliveryReceiver::class.java).apply {
                putExtra(SmsSentReceiver.EXTRA_CAMPAIGN_ID, campaignId)
                putExtra(SmsSentReceiver.EXTRA_RECIPIENT_ID, recipient.id)
                putExtra(SmsSentReceiver.EXTRA_PART_INDEX, i)
                putExtra(SmsSentReceiver.EXTRA_TOTAL_PARTS, totalParts)
            }
            sentIntents.add(PendingIntent.getBroadcast(context, reqCode, sentIntent, flags))
            deliveryIntents.add(PendingIntent.getBroadcast(context, reqCode + 1_000_000, deliveryIntent, flags))
        }

        return try {
            if (totalParts == 1) {
                smsManager.sendTextMessage(
                    destination,
                    null,
                    parts[0],
                    sentIntents[0],
                    deliveryIntents[0]
                )
            } else {
                smsManager.sendMultipartTextMessage(
                    destination,
                    null,
                    parts,
                    sentIntents,
                    deliveryIntents
                )
            }
            Result.success(totalParts)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
