package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NotificationDao {
    @Query(
        """
        SELECT * FROM notifications
        WHERE userId = :userId AND isDeleted = 0
        ORDER BY createdAtMillis DESC, id DESC
        """
    )
    fun observeNotifications(userId: String): Flow<List<AppNotificationEntity>>

    @Query(
        """
        SELECT COUNT(*) FROM notifications
        WHERE userId = :userId AND isRead = 0 AND isDeleted = 0
        """
    )
    fun observeUnreadCount(userId: String): Flow<Int>

    @Query("SELECT * FROM notifications WHERE userId = :userId ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getAllForUserOnce(userId: String): List<AppNotificationEntity>

    @Query("SELECT * FROM notifications WHERE userId = :userId AND isDeleted = 0 ORDER BY createdAtMillis DESC, id DESC")
    suspend fun getVisibleForUserOnce(userId: String): List<AppNotificationEntity>

    @Query("SELECT * FROM notifications WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): AppNotificationEntity?

    @Query("SELECT * FROM notifications WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): AppNotificationEntity?

    @Query("SELECT * FROM notifications WHERE userId = :userId AND dedupKey = :dedupKey LIMIT 1")
    suspend fun getByDedupKey(userId: String, dedupKey: String): AppNotificationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(notification: AppNotificationEntity): Long

    @Update
    suspend fun update(notification: AppNotificationEntity)

    @Query("UPDATE notifications SET isRead = 1, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun markAsRead(id: Long, userId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE notifications SET isRead = 1, updatedAt = :updatedAt WHERE syncId = :syncId AND userId = :userId")
    suspend fun markAsReadBySyncId(syncId: String, userId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE notifications SET isRead = 1, updatedAt = :updatedAt WHERE userId = :userId AND isRead = 0 AND isDeleted = 0")
    suspend fun markAllAsRead(userId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE notifications SET isDeleted = 1, updatedAt = :updatedAt WHERE id = :id AND userId = :userId")
    suspend fun softDelete(id: Long, userId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("UPDATE notifications SET isDeleted = 1, updatedAt = :updatedAt WHERE userId = :userId AND isDeleted = 0")
    suspend fun clearAllForUser(userId: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM notifications WHERE userId = :userId")
    suspend fun hardDeleteAllForUser(userId: String)

    @Query("UPDATE notifications SET userId = :newUserId WHERE userId = '' OR userId = 'local' OR userId LIKE 'usr_%' OR (:oldUserId != '' AND userId = :oldUserId)")
    suspend fun claimUnassignedNotifications(newUserId: String, oldUserId: String = "")
}

@Dao
interface ReminderDao {
    @Query(
        """
        SELECT * FROM reminders
        WHERE userId = :userId AND status != 'CANCELLED'
        ORDER BY
            CASE WHEN status = 'ACTIVE' THEN 0 ELSE 1 END ASC,
            COALESCE(snoozedUntilMillis, scheduledAtMillis) ASC
        """
    )
    fun observeReminders(userId: String): Flow<List<ReminderEntity>>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<ReminderEntity?>

    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE syncId = :syncId LIMIT 1")
    suspend fun getBySyncId(syncId: String): ReminderEntity?

    @Query("SELECT * FROM reminders WHERE userId = :userId ORDER BY updatedAt DESC")
    suspend fun getAllForUserOnce(userId: String): List<ReminderEntity>

    @Query(
        """
        SELECT * FROM reminders
        WHERE userId = :userId AND status = 'ACTIVE' AND isEnabled = 1
        ORDER BY COALESCE(snoozedUntilMillis, scheduledAtMillis) ASC
        """
    )
    suspend fun getActiveEnabledForUserOnce(userId: String): List<ReminderEntity>

    @Query(
        """
        SELECT * FROM reminders
        WHERE status = 'ACTIVE' AND isEnabled = 1
        ORDER BY COALESCE(snoozedUntilMillis, scheduledAtMillis) ASC
        """
    )
    suspend fun getAllActiveEnabledOnce(): List<ReminderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Update
    suspend fun update(reminder: ReminderEntity)

    @Query("DELETE FROM reminders WHERE id = :id AND userId = :userId")
    suspend fun deleteById(id: Long, userId: String)

    @Query("DELETE FROM reminders WHERE syncId = :syncId AND userId = :userId")
    suspend fun deleteBySyncId(syncId: String, userId: String)

    @Query("DELETE FROM reminders WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)

    @Query("UPDATE reminders SET userId = :newUserId WHERE userId = '' OR userId = 'local' OR userId LIKE 'usr_%' OR (:oldUserId != '' AND userId = :oldUserId)")
    suspend fun claimUnassignedReminders(newUserId: String, oldUserId: String = "")
}

@Dao
interface AlertConditionStateDao {
    @Query("SELECT * FROM alert_condition_states WHERE conditionKey = :conditionKey LIMIT 1")
    suspend fun getByKey(conditionKey: String): AlertConditionStateEntity?

    @Query("SELECT * FROM alert_condition_states WHERE userId = :userId")
    suspend fun getAllForUser(userId: String): List<AlertConditionStateEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: AlertConditionStateEntity)

    @Query("DELETE FROM alert_condition_states WHERE userId = :userId")
    suspend fun deleteAllForUser(userId: String)
}
