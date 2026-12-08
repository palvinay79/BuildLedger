package com.example.data.auth

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

@Keep
@IgnoreExtraProperties
data class UserProfileDocument(
    val userId: String = "",
    val fullName: String = "",
    val email: String = "",
    val countryIso: String = "IN",
    val countryFlag: String = "\uD83C\uDDEE\uD83C\uDDF3",
    val countryDialCode: String = "+91",
    val phoneNumber: String = "",
    val preferredCurrency: String = "USD",
    val preferredMeasurementUnit: String = "FEET",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

open class UserProfileFirestoreRepository(context: Context? = null) {
    private val appContext: Context? = context?.applicationContext
    private val db: FirebaseFirestore by lazy {
        val ctx = requireNotNull(appContext) { "Context is required for default FirebaseFirestore instance" }
        FirebaseFirestore.getInstance(
            ctx.getString(R.string.firestore_database_id)
        )
    }

    fun observeUserProfile(uid: String): Flow<UserProfileDocument?> = callbackFlow {
        val docRef = db.collection("users").document(uid)
        val listener = docRef.addSnapshotListener { snapshot, error ->
            if (error != null) {
                handleFirestoreError(error, OperationType.GET, "users/$uid")
                close(error)
                return@addSnapshotListener
            }
            if (snapshot != null && snapshot.exists()) {
                val createdAt = snapshot.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val updatedAt = snapshot.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val parsed = snapshot.toObject(UserProfileDocument::class.java)?.copy(
                    createdAt = createdAt,
                    updatedAt = updatedAt
                )
                trySend(parsed)
            } else {
                trySend(null)
            }
        }
        awaitClose { listener.remove() }
    }

    open suspend fun getUserProfile(uid: String): UserProfileDocument? {
        return try {
            val snapshot = db.collection("users").document(uid).get().await()
            if (snapshot.exists()) {
                val createdAt = snapshot.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val updatedAt = snapshot.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                snapshot.toObject(UserProfileDocument::class.java)?.copy(
                    createdAt = createdAt,
                    updatedAt = updatedAt
                )
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "users/$uid")
            null
        }
    }

    open suspend fun ensureUserProfile(
        uid: String,
        fullName: String,
        email: String,
        preferredCurrency: String,
        preferredMeasurementUnit: String = "FEET",
        countryIso: String = CountryCodeCatalog.defaultCountry.iso,
        countryFlag: String = CountryCodeCatalog.defaultCountry.flag,
        countryDialCode: String = CountryCodeCatalog.defaultCountry.dialCode,
        phoneNumber: String = ""
    ): Result<UserProfileDocument> = ensureProfileOnGoogleSignIn(
        uid = uid,
        fullName = fullName,
        email = email,
        preferredCurrency = preferredCurrency,
        preferredMeasurementUnit = preferredMeasurementUnit,
        countryIso = countryIso,
        countryFlag = countryFlag,
        countryDialCode = countryDialCode,
        phoneNumber = phoneNumber
    )

    open suspend fun ensureProfileOnGoogleSignIn(
        uid: String,
        fullName: String,
        email: String,
        preferredCurrency: String,
        preferredMeasurementUnit: String = "FEET",
        countryIso: String = CountryCodeCatalog.defaultCountry.iso,
        countryFlag: String = CountryCodeCatalog.defaultCountry.flag,
        countryDialCode: String = CountryCodeCatalog.defaultCountry.dialCode,
        phoneNumber: String = ""
    ): Result<UserProfileDocument> {
        val docRef = db.collection("users").document(uid)
        val safeName = fullName.trim().ifBlank { "Builder" }.take(100)
        val safeEmail = email.trim().ifBlank { "$uid@users.buildledger" }.take(254)
        val safeCurrency = preferredCurrency.trim().uppercase().take(8).ifBlank { "USD" }
        val safeUnit = preferredMeasurementUnit.trim().uppercase().take(24).ifBlank { "FEET" }
        val defaultCountry = CountryCodeCatalog.defaultCountry
        val safeIso = countryIso.trim().take(4).ifBlank { defaultCountry.iso }
        val safeFlag = countryFlag.trim().take(16).ifBlank { defaultCountry.flag }
        val safeDial = countryDialCode.trim().take(8).ifBlank { defaultCountry.dialCode }
        val safePhone = phoneNumber.trim().take(24)

        return try {
            val existing = docRef.get().await()
            if (existing.exists()) {
                val existingDoc = existing.toObject(UserProfileDocument::class.java)
                val updates = mapOf(
                    "fullName" to (existingDoc?.fullName?.takeIf { it.isNotBlank() } ?: safeName),
                    "email" to safeEmail,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(updates).await()
                val refreshedSnap = docRef.get().await()
                val refreshed = refreshedSnap.toObject(UserProfileDocument::class.java)
                    ?: UserProfileDocument(
                        userId = uid,
                        fullName = safeName,
                        email = safeEmail,
                        countryIso = safeIso,
                        countryFlag = safeFlag,
                        countryDialCode = safeDial,
                        phoneNumber = safePhone,
                        preferredCurrency = safeCurrency,
                        preferredMeasurementUnit = safeUnit
                    )
                Result.success(refreshed)
            } else {
                val payload = mapOf(
                    "userId" to uid,
                    "fullName" to safeName,
                    "email" to safeEmail,
                    "countryIso" to safeIso,
                    "countryFlag" to safeFlag,
                    "countryDialCode" to safeDial,
                    "phoneNumber" to safePhone,
                    "preferredCurrency" to safeCurrency,
                    "preferredMeasurementUnit" to safeUnit,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
                Result.success(
                    UserProfileDocument(
                        userId = uid,
                        fullName = safeName,
                        email = safeEmail,
                        countryIso = safeIso,
                        countryFlag = safeFlag,
                        countryDialCode = safeDial,
                        phoneNumber = safePhone,
                        preferredCurrency = safeCurrency,
                        preferredMeasurementUnit = safeUnit
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfile(
        uid: String,
        fullName: String,
        country: CountryCodeOption,
        phoneNumber: String,
        preferredCurrency: String
    ): Result<Unit> {
        val docRef = db.collection("users").document(uid)
        val updates = mapOf(
            "fullName" to fullName.trim().ifBlank { "Builder" }.take(100),
            "countryIso" to country.iso.take(4),
            "countryFlag" to country.flag.take(16),
            "countryDialCode" to country.dialCode.take(8),
            "phoneNumber" to phoneNumber.trim().take(24),
            "preferredCurrency" to preferredCurrency.trim().uppercase().take(8).ifBlank { "USD" },
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePreferredCurrency(uid: String, currencyCode: String): Result<Unit> {
        val docRef = db.collection("users").document(uid)
        val clean = currencyCode.trim().uppercase().take(8).ifBlank { "USD" }
        return try {
            docRef.update(
                mapOf(
                    "preferredCurrency" to clean,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updatePreferredMeasurementUnit(uid: String, unitName: String): Result<Unit> {
        val docRef = db.collection("users").document(uid)
        val clean = unitName.trim().uppercase().take(24).ifBlank { "FEET" }
        return try {
            docRef.update(
                mapOf(
                    "preferredMeasurementUnit" to clean,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes all user-scoped Firestore subcollections under `/users/{uid}/...`
     * followed by the `/users/{uid}` profile document itself, in compliance with Google Play's
     * Account Deletion policy.
     */
    open suspend fun deleteAllUserCloudData(uid: String): Result<Unit> {
        if (uid.isBlank()) return Result.failure(IllegalArgumentException("Missing user ID"))
        val userDoc = db.collection("users").document(uid)
        return try {
            for (subcollection in USER_SUBCOLLECTIONS) {
                val snapshot = userDoc.collection(subcollection).get().await()
                val docs = snapshot.documents
                if (docs.isNotEmpty()) {
                    for (chunk in docs.chunked(DELETE_BATCH_LIMIT)) {
                        val batch = db.batch()
                        for (doc in chunk) {
                            batch.delete(doc.reference)
                        }
                        batch.commit().await()
                    }
                }
            }
            userDoc.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$uid")
            Result.failure(e)
        }
    }

    companion object {
        private const val DELETE_BATCH_LIMIT = 400
        private val USER_SUBCOLLECTIONS = listOf(
            "projects",
            "expenses",
            "materials",
            "material_transactions",
            "workers",
            "worker_attendance",
            "worker_payments",
            "custom_categories",
            "custom_currencies",
            "reminders",
            "notifications",
            "notification_settings"
        )
    }
}
