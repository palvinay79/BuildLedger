package com.example.data.sync

import com.example.data.local.ProjectEntity
import java.util.Locale

/**
 * Pure conflict-resolution and migration deduplication helpers.
 */
object SyncConflictAndMigrationHelper {

    fun shouldPushOverRemote(localUpdatedAt: Long, remoteUpdatedAt: Long?): Boolean {
        if (remoteUpdatedAt == null) return true
        return localUpdatedAt >= remoteUpdatedAt
    }

    fun shouldApplyRemoteUpdate(localUpdatedAt: Long?, remoteUpdatedAt: Long): Boolean {
        if (localUpdatedAt == null) return true
        return remoteUpdatedAt >= localUpdatedAt
    }

    fun projectSignature(name: String, startDateMillis: Long, estimatedBudget: Double): String {
        val cleanName = name.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
        val budgetCents = kotlin.math.round(estimatedBudget.coerceAtLeast(0.0) * 100.0).toLong()
        return "$cleanName|$startDateMillis|$budgetCents"
    }

    fun isDuplicateOrExistingProject(
        local: ProjectEntity,
        existingCloudSyncIds: Set<String>,
        existingCloudSignatures: Set<String>
    ): Boolean {
        val normalizedId = FirestoreCloudSyncEngine.sanitizeId(local.syncId)
        if (normalizedId in existingCloudSyncIds) return true
        val sig = projectSignature(local.name, local.startDateMillis, local.estimatedBudget)
        return sig in existingCloudSignatures
    }

    fun isDuplicateOrExistingCategory(
        localSyncId: String,
        localName: String,
        existingCloudSyncIds: Set<String>,
        existingCloudNamesLower: Set<String>
    ): Boolean {
        val normalizedId = FirestoreCloudSyncEngine.sanitizeId(localSyncId)
        if (normalizedId in existingCloudSyncIds) return true
        return localName.trim().lowercase(Locale.US) in existingCloudNamesLower
    }
}
