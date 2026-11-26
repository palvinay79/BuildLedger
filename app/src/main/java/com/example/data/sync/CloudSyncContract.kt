package com.example.data.sync

/**
 * Sync contract designed so optional Firebase Firestore synchronization can be layered
 * on top of the offline-first Room database without refactoring ViewModels or UI.
 */
interface CloudSyncEngine {
    val isEnabled: Boolean
    suspend fun pushPendingChanges(): Result<Unit>
    suspend fun pullRemoteChanges(): Result<Unit>
}

class OfflineOnlySyncEngine : CloudSyncEngine {
    override val isEnabled: Boolean = false

    override suspend fun pushPendingChanges(): Result<Unit> = Result.success(Unit)

    override suspend fun pullRemoteChanges(): Result<Unit> = Result.success(Unit)
}
