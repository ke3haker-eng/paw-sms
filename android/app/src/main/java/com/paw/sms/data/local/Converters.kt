package com.paw.sms.data.local

import androidx.room.TypeConverter
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.PartStatus
import com.paw.sms.domain.model.RecipientStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class Converters {

    private val json = Json { ignoreUnknownKeys = true }

    @TypeConverter
    fun fromCampaignStatus(status: CampaignStatus): String = status.name

    @TypeConverter
    fun toCampaignStatus(value: String): CampaignStatus =
        runCatching { CampaignStatus.valueOf(value) }.getOrDefault(CampaignStatus.DRAFT)

    @TypeConverter
    fun fromRecipientStatus(status: RecipientStatus): String = status.name

    @TypeConverter
    fun toRecipientStatus(value: String): RecipientStatus =
        runCatching { RecipientStatus.valueOf(value) }.getOrDefault(RecipientStatus.PENDING)

    @TypeConverter
    fun fromPartStatus(status: PartStatus): String = status.name

    @TypeConverter
    fun toPartStatus(value: String): PartStatus =
        runCatching { PartStatus.valueOf(value) }.getOrDefault(PartStatus.PENDING)

    @TypeConverter
    fun fromStringMap(map: Map<String, String>): String = json.encodeToString(map)

    @TypeConverter
    fun toStringMap(value: String): Map<String, String> =
        if (value.isBlank()) emptyMap()
        else runCatching { json.decodeFromString<Map<String, String>>(value) }.getOrDefault(emptyMap())

    @TypeConverter
    fun fromStringList(list: List<String>): String = json.encodeToString(list)

    @TypeConverter
    fun toStringList(value: String): List<String> =
        if (value.isBlank()) emptyList()
        else runCatching { json.decodeFromString<List<String>>(value) }.getOrDefault(emptyList())
}
