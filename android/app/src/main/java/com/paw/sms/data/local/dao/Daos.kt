package com.paw.sms.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.paw.sms.data.local.entity.CampaignEntity
import com.paw.sms.data.local.entity.DeliveryLogEntity
import com.paw.sms.data.local.entity.GroupEntity
import com.paw.sms.data.local.entity.MessagePartEntity
import com.paw.sms.data.local.entity.RecipientEntity
import com.paw.sms.data.local.entity.TemplateEntity
import com.paw.sms.domain.model.CampaignStatus
import com.paw.sms.domain.model.PartStatus
import com.paw.sms.domain.model.RecipientStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface CampaignDao {
    @Query("SELECT * FROM campaigns ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<CampaignEntity>>

    @Query("SELECT * FROM campaigns WHERE id = :id")
    fun observeById(id: String): Flow<CampaignEntity?>

    @Query("SELECT * FROM campaigns WHERE id = :id")
    suspend fun getById(id: String): CampaignEntity?

    @Query("SELECT * FROM campaigns WHERE clientRequestId = :clientRequestId LIMIT 1")
    suspend fun getByClientRequestId(clientRequestId: String): CampaignEntity?

    @Query("SELECT * FROM campaigns WHERE status IN (:statuses) ORDER BY createdAt ASC")
    suspend fun getByStatuses(statuses: List<CampaignStatus>): List<CampaignEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(campaign: CampaignEntity)

    @Update
    suspend fun update(campaign: CampaignEntity)

    @Query("UPDATE campaigns SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: CampaignStatus, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE campaigns SET status = :status, lastError = :error, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatusWithError(
        id: String,
        status: CampaignStatus,
        error: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM campaigns WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface RecipientDao {
    @Query("SELECT * FROM recipients WHERE campaignId IS NULL ORDER BY updatedAt DESC")
    fun observeAddressBook(): Flow<List<RecipientEntity>>

    @Query("SELECT * FROM recipients WHERE campaignId IS NULL")
    suspend fun getAllAddressBook(): List<RecipientEntity>

    @Query("SELECT * FROM recipients WHERE campaignId IS NULL AND normalizedPhone = :normalizedPhone LIMIT 1")
    suspend fun getAddressBookByPhone(normalizedPhone: String): RecipientEntity?

    @Query("SELECT * FROM recipients WHERE campaignId = :campaignId ORDER BY id ASC")
    fun observeForCampaign(campaignId: String): Flow<List<RecipientEntity>>

    @Query("SELECT * FROM recipients WHERE campaignId = :campaignId ORDER BY id ASC")
    suspend fun getForCampaign(campaignId: String): List<RecipientEntity>

    @Query("SELECT * FROM recipients WHERE id = :id")
    suspend fun getById(id: String): RecipientEntity?

    @Query("SELECT * FROM recipients WHERE campaignId = :campaignId AND status = :status LIMIT :limit")
    suspend fun getByStatusLimit(campaignId: String, status: RecipientStatus, limit: Int): List<RecipientEntity>

    @Query("SELECT * FROM recipients WHERE campaignId = :campaignId AND status = 'SENDING'")
    suspend fun getInFlightSending(campaignId: String): List<RecipientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(recipients: List<RecipientEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(recipient: RecipientEntity)

    @Update
    suspend fun update(recipient: RecipientEntity)

    @Query("UPDATE recipients SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: String, status: RecipientStatus, updatedAt: Long = System.currentTimeMillis())

    @Query(
        "UPDATE recipients SET status = :status, errorCode = :errorCode, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun updateFailure(
        id: String,
        status: RecipientStatus,
        errorCode: Int?,
        errorMessage: String?,
        updatedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE recipients SET status = 'PENDING', errorCode = NULL, errorMessage = NULL, retryCount = retryCount + 1, updatedAt = :updatedAt WHERE campaignId = :campaignId AND status = 'FAILED'")
    suspend fun resetFailedToPending(campaignId: String, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("UPDATE recipients SET status = 'CANCELLED', updatedAt = :updatedAt WHERE campaignId = :campaignId AND status = 'PENDING'")
    suspend fun cancelPending(campaignId: String, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("DELETE FROM recipients WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM recipients WHERE campaignId IS NULL AND normalizedPhone = :normalizedPhone")
    suspend fun deleteAddressBookByPhone(normalizedPhone: String)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM groups ORDER BY name ASC")
    fun observeAll(): Flow<List<GroupEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(group: GroupEntity)

    @Query("DELETE FROM groups WHERE name = :name")
    suspend fun deleteByName(name: String)
}

@Dao
interface MessagePartDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(parts: List<MessagePartEntity>)

    @Query("SELECT * FROM message_parts WHERE recipientId = :recipientId ORDER BY partIndex ASC")
    suspend fun getForRecipient(recipientId: String): List<MessagePartEntity>

    @Query("UPDATE message_parts SET status = :status, errorCode = :errorCode, errorMessage = :errorMessage, updatedAt = :updatedAt WHERE recipientId = :recipientId AND partIndex = :partIndex")
    suspend fun updatePartStatus(
        recipientId: String,
        partIndex: Int,
        status: PartStatus,
        errorCode: Int? = null,
        errorMessage: String? = null,
        updatedAt: Long = System.currentTimeMillis()
    )
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM templates ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<TemplateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(template: TemplateEntity)

    @Query("DELETE FROM templates WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface DeliveryLogDao {
    @Query("SELECT * FROM delivery_logs WHERE campaignId = :campaignId ORDER BY timestamp DESC LIMIT :limit")
    fun observeForCampaign(campaignId: String, limit: Int = 500): Flow<List<DeliveryLogEntity>>

    @Query("SELECT * FROM delivery_logs WHERE campaignId = :campaignId ORDER BY timestamp DESC")
    suspend fun getForCampaign(campaignId: String): List<DeliveryLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: DeliveryLogEntity)
}
