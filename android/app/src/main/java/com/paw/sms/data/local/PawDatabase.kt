package com.paw.sms.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.paw.sms.data.local.dao.CampaignDao
import com.paw.sms.data.local.dao.DeliveryLogDao
import com.paw.sms.data.local.dao.GroupDao
import com.paw.sms.data.local.dao.MessagePartDao
import com.paw.sms.data.local.dao.RecipientDao
import com.paw.sms.data.local.dao.TemplateDao
import com.paw.sms.data.local.entity.CampaignEntity
import com.paw.sms.data.local.entity.DeliveryLogEntity
import com.paw.sms.data.local.entity.GroupEntity
import com.paw.sms.data.local.entity.MessagePartEntity
import com.paw.sms.data.local.entity.RecipientEntity
import com.paw.sms.data.local.entity.TemplateEntity

@Database(
    entities = [
        CampaignEntity::class,
        RecipientEntity::class,
        GroupEntity::class,
        MessagePartEntity::class,
        TemplateEntity::class,
        DeliveryLogEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class PawDatabase : RoomDatabase() {
    abstract fun campaignDao(): CampaignDao
    abstract fun recipientDao(): RecipientDao
    abstract fun groupDao(): GroupDao
    abstract fun messagePartDao(): MessagePartDao
    abstract fun templateDao(): TemplateDao
    abstract fun deliveryLogDao(): DeliveryLogDao
}
