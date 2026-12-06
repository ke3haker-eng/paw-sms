package com.paw.sms.di

import android.content.Context
import androidx.room.Room
import com.paw.sms.data.local.PawDatabase
import com.paw.sms.data.local.dao.CampaignDao
import com.paw.sms.data.local.dao.DeliveryLogDao
import com.paw.sms.data.local.dao.GroupDao
import com.paw.sms.data.local.dao.MessagePartDao
import com.paw.sms.data.local.dao.RecipientDao
import com.paw.sms.data.local.dao.TemplateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModules {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PawDatabase =
        Room.databaseBuilder(context, PawDatabase::class.java, "paw_database.db")
            .fallbackToDestructiveMigration()
            .build()

    @Provides
    fun provideCampaignDao(db: PawDatabase): CampaignDao = db.campaignDao()

    @Provides
    fun provideRecipientDao(db: PawDatabase): RecipientDao = db.recipientDao()

    @Provides
    fun provideGroupDao(db: PawDatabase): GroupDao = db.groupDao()

    @Provides
    fun provideMessagePartDao(db: PawDatabase): MessagePartDao = db.messagePartDao()

    @Provides
    fun provideTemplateDao(db: PawDatabase): TemplateDao = db.templateDao()

    @Provides
    fun provideDeliveryLogDao(db: PawDatabase): DeliveryLogDao = db.deliveryLogDao()
}
