package com.paw.sms

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class PawApplication : Application(), Configuration.Provider {

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val bridgeChannel = NotificationChannel(
                CHANNEL_BRIDGE,
                getString(R.string.bridge_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            val campaignChannel = NotificationChannel(
                CHANNEL_CAMPAIGN,
                getString(R.string.campaign_notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(bridgeChannel)
            nm.createNotificationChannel(campaignChannel)
        }
    }

    companion object {
        const val CHANNEL_BRIDGE = "paw_bridge_channel"
        const val CHANNEL_CAMPAIGN = "paw_campaign_channel"
    }
}
