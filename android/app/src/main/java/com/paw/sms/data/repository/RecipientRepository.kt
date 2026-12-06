package com.paw.sms.data.repository

import com.paw.sms.data.local.dao.GroupDao
import com.paw.sms.data.local.dao.RecipientDao
import com.paw.sms.data.local.dao.TemplateDao
import com.paw.sms.data.local.entity.GroupEntity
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
    private val recipientDao: RecipientDao,
    private val groupDao: GroupDao
) {
    fun observeAddressBook(): Flow<List<Recipient>> =
        recipientDao.observeAddressBook().map { list -> list.map { it.toDomain() } }

    fun observeGroups(): Flow<List<String>> =
        groupDao.observeAll().map { list -> list.map { it.name } }

    suspend fun createGroup(name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) {
            groupDao.insert(GroupEntity(clean))
        }
    }

    suspend fun deleteGroup(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        groupDao.deleteByName(clean)
        val all = recipientDao.getAllAddressBook()
        val now = System.currentTimeMillis()
        for (entity in all) {
            val currentGroups = entity.toDomain().effectiveGroups()
            if (clean in currentGroups) {
                val updated = currentGroups.filter { it != clean }.ifEmpty { listOf("Default") }
                recipientDao.update(
                    entity.copy(
                        groups = updated,
                        groupName = updated.first(),
                        updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun renameGroup(oldName: String, newName: String) {
        val oldClean = oldName.trim()
        val newClean = newName.trim()
        if (oldClean.isEmpty() || newClean.isEmpty() || oldClean == newClean) return
        groupDao.deleteByName(oldClean)
        groupDao.insert(GroupEntity(newClean))
        val all = recipientDao.getAllAddressBook()
        val now = System.currentTimeMillis()
        for (entity in all) {
            val currentGroups = entity.toDomain().effectiveGroups()
            if (oldClean in currentGroups) {
                val updated = currentGroups.map { if (it == oldClean) newClean else it }.distinct()
                recipientDao.update(
                    entity.copy(
                        groups = updated,
                        groupName = updated.first(),
                        updatedAt = now
                    )
                )
            }
        }
    }

    suspend fun assignRecipientsToGroup(recipientIds: Set<String>, groupName: String, add: Boolean) {
        val clean = groupName.trim()
        if (clean.isEmpty() || recipientIds.isEmpty()) return
        if (add) groupDao.insert(GroupEntity(clean))
        val now = System.currentTimeMillis()
        for (id in recipientIds) {
            val entity = recipientDao.getById(id) ?: continue
            val current = entity.toDomain().effectiveGroups()
            val updated = if (add) {
                (current + clean).distinct()
            } else {
                current.filter { it != clean }.ifEmpty { listOf("Default") }
            }
            recipientDao.update(
                entity.copy(
                    groups = updated,
                    groupName = updated.first(),
                    updatedAt = now
                )
            )
        }
    }

    /**
     * Adds a recipient or merges groups & custom fields if the normalized phone already exists
     * in the address book, preventing duplicate phone records.
     */
    suspend fun addRecipient(
        name: String,
        rawPhone: String,
        groups: List<String> = listOf("Default"),
        customFields: Map<String, String> = emptyMap(),
        defaultRegion: String = "PS"
    ): Pair<Recipient, Boolean> {
        val norm = PhoneNormalizer.normalize(rawPhone, defaultRegion)
        val cleanGroups = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("Default") }
        cleanGroups.forEach { groupDao.insert(GroupEntity(it)) }

        val existing = if (norm.normalized.isNotBlank()) {
            recipientDao.getAddressBookByPhone(norm.normalized)
        } else null

        val now = System.currentTimeMillis()
        if (existing != null) {
            val mergedGroups = (existing.toDomain().effectiveGroups() + cleanGroups).distinct()
            val mergedCustom = existing.customFields + customFields.filterValues { it.isNotBlank() }
            val mergedEntity = existing.copy(
                name = name.trim().ifBlank { existing.name },
                groups = mergedGroups,
                groupName = mergedGroups.first(),
                customFields = mergedCustom,
                updatedAt = now
            )
            recipientDao.update(mergedEntity)
            return mergedEntity.toDomain() to false
        }

        val entity = RecipientEntity(
            id = UUID.randomUUID().toString(),
            campaignId = null,
            name = name.trim(),
            rawPhone = rawPhone.trim(),
            normalizedPhone = norm.normalized,
            isValid = norm.isValid,
            validationWarning = norm.warning,
            groupName = cleanGroups.first(),
            groups = cleanGroups,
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
            updatedAt = now
        )
        recipientDao.insert(entity)
        return entity.toDomain() to true
    }

    suspend fun updateRecipient(
        id: String,
        name: String,
        groups: List<String>,
        customFields: Map<String, String>
    ) {
        val existing = recipientDao.getById(id) ?: return
        val cleanGroups = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct().ifEmpty { listOf("Default") }
        cleanGroups.forEach { groupDao.insert(GroupEntity(it)) }
        recipientDao.update(
            existing.copy(
                name = name.trim(),
                groups = cleanGroups,
                groupName = cleanGroups.first(),
                customFields = customFields,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun importParsedRows(
        rows: List<ParsedRecipientRow>,
        defaultRegion: String = "PS"
    ): Int {
        var addedOrMerged = 0
        for (row in rows) {
            val rowGroups = row.group.split(';', '|')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .ifEmpty { listOf("Default") }
            addRecipient(
                name = row.name,
                rawPhone = row.phone,
                groups = rowGroups,
                customFields = row.customFields,
                defaultRegion = defaultRegion
            )
            addedOrMerged++
        }
        return addedOrMerged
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
