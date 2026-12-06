package com.paw.sms.data.repository

import com.paw.sms.data.local.dao.RecipientDao
import com.paw.sms.data.local.dao.TemplateDao
import com.paw.sms.data.local.entity.RecipientEntity
import com.paw.sms.data.local.entity.TemplateEntity
import com.paw.sms.domain.model.Recipient
import com.paw.sms.domain.model.RecipientStatus
import com.paw.sms.domain.model.Template
import com.paw.sms.domain.util.ParsedRecipientRow
import com.paw.sms.domain.util.PhoneNormalizer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RecipientRepository @Inject constructor(
    private val recipientDao: RecipientDao
) {
    fun observeAddressBook(): Flow<List<Recipient>> =
        recipientDao.observeAddressBook().map { list -> list.map { it.toDomain() } }

    suspend fun addRecipient(
        name: String,
        rawPhone: String,
        group: String = "Default",
        customFields: Map<String, String> = emptyMap(),
        defaultRegion: String = "PS"
    ): Recipient {
        val norm = PhoneNormalizer.normalize(rawPhone, defaultRegion)
        val entity = RecipientEntity(
            id = UUID.randomUUID().toString(),
            campaignId = null,
            name = name.trim(),
            rawPhone = rawPhone.trim(),
            normalizedPhone = norm.normalized,
            isValid = norm.isValid,
            validationWarning = norm.warning,
            groupName = group.ifBlank { "Default" },
            customFields = customFields,
            status = RecipientStatus.PENDING,
            renderedMessage = "",
            partCount = 1,
            partsSent = 0,
            partsDelivered = 0,
            errorCode = null,
            errorMessage = null,
            retryCount = 0,
            sentAt = null,
            deliveredAt = null,
            updatedAt = System.currentTimeMillis()
        )
        recipientDao.insert(entity)
        return entity.toDomain()
    }

    suspend fun importParsedRows(
        rows: List<ParsedRecipientRow>,
        defaultRegion: String = "PS"
    ): Int {
        val now = System.currentTimeMillis()
        val entities = rows.map { row ->
            val norm = PhoneNormalizer.normalize(row.phone, defaultRegion)
            RecipientEntity(
                id = UUID.randomUUID().toString(),
                campaignId = null,
                name = row.name.trim(),
                rawPhone = row.phone.trim(),
                normalizedPhone = norm.normalized,
                isValid = norm.isValid,
                validationWarning = norm.warning,
                groupName = row.group.ifBlank { "Default" },
                customFields = row.customFields,
                status = RecipientStatus.PENDING,
                renderedMessage = "",
                partCount = 1,
                partsSent = 0,
                partsDelivered = 0,
                errorCode = null,
                errorMessage = null,
                retryCount = 0,
                sentAt = null,
                deliveredAt = null,
                updatedAt = now
            )
        }
        if (entities.isNotEmpty()) {
            recipientDao.insertAll(entities)
        }
        return entities.size
    }

    suspend fun deleteRecipient(id: String) {
        recipientDao.deleteById(id)
    }
}

@Singleton
class TemplateRepository @Inject constructor(
    private val templateDao: TemplateDao
) {
    fun observeTemplates(): Flow<List<Template>> =
        templateDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun saveTemplate(name: String, body: String, category: String = "General") {
        val now = System.currentTimeMillis()
        templateDao.insert(
            TemplateEntity(
                id = UUID.randomUUID().toString(),
                name = name.trim(),
                body = body,
                category = category.ifBlank { "General" },
                createdAt = now,
                updatedAt = now
            )
        )
    }

    suspend fun deleteTemplate(id: String) {
        templateDao.deleteById(id)
    }
}
