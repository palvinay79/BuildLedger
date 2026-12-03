package com.example.data.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.NoCredentialException
import com.example.R
import com.example.data.local.LocalUserDao
import com.example.data.local.LocalUserEntity
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.sync.CloudSyncEngine
import com.example.domain.calculator.MeasurementUnit
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import com.google.firebase.auth.userProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale

data class AuthSession(
    val uid: String,
    val fullName: String,
    val email: String,
    val countryIso: String = CountryCodeCatalog.defaultCountry.iso,
    val countryFlag: String = CountryCodeCatalog.defaultCountry.flag,
    val countryDialCode: String = CountryCodeCatalog.defaultCountry.dialCode,
    val phoneNumber: String = "",
    val isGoogleAccount: Boolean = false
) {
    val formattedPhone: String
        get() = if (phoneNumber.isBlank()) "" else "$countryFlag $countryDialCode $phoneNumber"

    val initials: String
        get() = fullName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercase() }
            .ifBlank { email.firstOrNull()?.uppercase() ?: "B" }
}

sealed interface AuthResult {
    data class Success(val session: AuthSession) : AuthResult
    data object Cancelled : AuthResult
    data class Error(val message: String) : AuthResult
}

class AuthRepository(
    private val appContext: Context,
    private val localUserDao: LocalUserDao,
    private val preferences: ThemePreferencesRepository,
    private val firestoreProfiles: UserProfileFirestoreRepository,
    private val syncEngine: CloudSyncEngine? = null
) {
    private val _session = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _isCheckingSession = MutableStateFlow(true)
    val isCheckingSession: StateFlow<Boolean> = _isCheckingSession.asStateFlow()

    suspend fun restoreSession() {
        _isCheckingSession.value = true
        try {
            val firebaseUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            if (firebaseUser != null) {
                val firebaseUid = firebaseUser.uid
                val isGoogle = firebaseUser.isGoogleProviderUser()
                val normalizedEmail = (firebaseUser.email ?: "").trim().lowercase(Locale.US)

                // Check if there is a legacy local user record for this email under an old/deterministic ID
                val existingLocalByEmail = if (normalizedEmail.isNotBlank()) {
                    localUserDao.getByEmail(normalizedEmail)
                } else {
                    null
                }
                if (existingLocalByEmail != null && existingLocalByEmail.id != firebaseUid) {
                    migrateLegacyLocalUserToFirebaseUid(existingLocalByEmail, firebaseUid)
                }

                // Also check if preferences tracked a previous legacy local user ID
                val activeLocalId = preferences.getActiveLocalUserId()
                if (!activeLocalId.isNullOrBlank() && activeLocalId != firebaseUid) {
                    val oldEntity = localUserDao.getById(activeLocalId)
                    if (oldEntity != null && (normalizedEmail.isBlank() || oldEntity.email.equals(normalizedEmail, ignoreCase = true))) {
                        migrateLegacyLocalUserToFirebaseUid(oldEntity, firebaseUid)
                    }
                }

                val cachedLocal = localUserDao.getById(firebaseUid)
                val currentCurrency = preferences.getPreferredCurrency()
                val currentUnit = preferences.preferredMeasurementUnit.first()

                val remoteProfile = if (isGoogle) {
                    firestoreProfiles.getUserProfile(firebaseUid)
                } else {
                    runCatching {
                        firestoreProfiles.ensureUserProfile(
                            uid = firebaseUid,
                            fullName = cachedLocal?.fullName?.ifBlank { firebaseUser.displayName ?: "Builder" }
                                ?: (firebaseUser.displayName ?: "Builder"),
                            email = normalizedEmail.ifBlank { cachedLocal?.email ?: "" },
                            preferredCurrency = currentCurrency,
                            preferredMeasurementUnit = currentUnit.name,
                            countryIso = cachedLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                            countryFlag = cachedLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                            countryDialCode = cachedLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                            phoneNumber = cachedLocal?.phoneNumber ?: ""
                        ).getOrNull()
                    }.getOrNull() ?: firestoreProfiles.getUserProfile(firebaseUid)
                }

                applyRemotePreferencesIfPresent(remoteProfile)

                val resolvedSession = AuthSession(
                    uid = firebaseUid,
                    fullName = remoteProfile?.fullName?.ifBlank {
                        cachedLocal?.fullName?.ifBlank { firebaseUser.displayName ?: "Builder" }
                            ?: (firebaseUser.displayName ?: "Builder")
                    } ?: cachedLocal?.fullName?.ifBlank { firebaseUser.displayName ?: "Builder" }
                        ?: (firebaseUser.displayName ?: "Builder"),
                    email = remoteProfile?.email?.ifBlank {
                        normalizedEmail.ifBlank { cachedLocal?.email ?: "" }
                    } ?: normalizedEmail.ifBlank { cachedLocal?.email ?: "" },
                    countryIso = remoteProfile?.countryIso?.ifBlank {
                        cachedLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso
                    } ?: cachedLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                    countryFlag = remoteProfile?.countryFlag?.ifBlank {
                        cachedLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag
                    } ?: cachedLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                    countryDialCode = remoteProfile?.countryDialCode?.ifBlank {
                        cachedLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode
                    } ?: cachedLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                    phoneNumber = remoteProfile?.phoneNumber?.ifBlank {
                        cachedLocal?.phoneNumber ?: ""
                    } ?: cachedLocal?.phoneNumber ?: "",
                    isGoogleAccount = isGoogle
                )

                if (!isGoogle) {
                    preferences.setActiveLocalUserId(firebaseUid)
                } else {
                    preferences.setActiveLocalUserId(null)
                }
                _session.value = resolvedSession
                syncEngine?.setAuthenticatedUser(firebaseUid, isGoogleAccount = isGoogle)
                return
            }

            // No active Firebase Auth session -> user must sign in with Firebase Auth
            _session.value = null
            syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Session restoration failed", e)
            _session.value = null
            syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
        } finally {
            _isCheckingSession.value = false
        }
    }

    suspend fun attemptSilentGoogleSignIn(context: Context) {
        if (_session.value != null) return
        val activity = context.findActivity() ?: return
        val webClientId = resolveWebClientId() ?: return
        try {
            val credentialManager = CredentialManager.create(activity)
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(true)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(option)
                .build()
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                completeFirebaseGoogleAuth(googleCred.idToken)
            }
        } catch (e: NoCredentialException) {
            Log.i("Auth", "No returning Google credential for silent sign-in")
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Silent Google sign-in cancelled", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Silent Google sign-in skipped: ${e.message}")
        }
    }

    suspend fun signInWithGoogle(context: Context): AuthResult {
        val activity = context.findActivity()
            ?: return AuthResult.Error("Unable to open Google Sign-In from this screen. Please try again.")
        val webClientId = resolveWebClientId()
            ?: return AuthResult.Error("Google Sign-In web client ID is missing in this build.")
        return try {
            val credentialManager = CredentialManager.create(activity)
            val googleOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleOption)
                .build()
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val session = completeFirebaseGoogleAuth(googleCred.idToken)
                AuthResult.Success(session)
            } else {
                AuthResult.Error("Unsupported credential returned by Google Sign-In.")
            }
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled (credential flow cancelled or dismissed)", e)
            AuthResult.Cancelled
        } catch (e: NoCredentialException) {
            Log.w("Auth", "No Google account available on device", e)
            AuthResult.Error("No Google account found on this device. Add a Google account in device Settings or register with email below.")
        } catch (e: GetCredentialProviderConfigurationException) {
            Log.w("Auth", "Google Play Services credential provider unavailable", e)
            AuthResult.Error("Google Play Services is required for Google Sign-In on this device. You can also register with email below.")
        } catch (e: GetCredentialException) {
            Log.w("Auth", "Credential Manager error: ${e.type} / ${e.errorMessage}", e)
            AuthResult.Error(e.errorMessage?.toString() ?: "Google Sign-In failed (${e.type}). Please try again.")
        } catch (e: FirebaseAuthException) {
            Log.w("Auth", "Firebase Auth error (${e.errorCode}): ${e.message}", e)
            AuthResult.Error(e.localizedMessage ?: "Firebase authentication failed (${e.errorCode}).")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Firebase Google Sign-In error", e)
            AuthResult.Error(e.message ?: "Unable to sign in with Google right now.")
        }
    }

    private suspend fun completeFirebaseGoogleAuth(idToken: String): AuthSession {
        val firebaseCred = GoogleAuthProvider.getCredential(idToken, null)
        val authResult = Firebase.auth.signInWithCredential(firebaseCred).await()
        val user = Firebase.auth.currentUser ?: authResult.user
            ?: error("Firebase authentication succeeded without a user.")
        val firebaseUid = user.uid
        preferences.setActiveLocalUserId(null)

        val currentCurrency = preferences.getPreferredCurrency()
        val currentUnit = preferences.preferredMeasurementUnit.first()
        val profile = firestoreProfiles.ensureProfileOnGoogleSignIn(
            uid = firebaseUid,
            fullName = user.displayName ?: "Builder",
            email = user.email ?: "",
            preferredCurrency = currentCurrency,
            preferredMeasurementUnit = currentUnit.name
        ).onFailure { err ->
            Log.w("Auth", "Could not sync user profile document during sign-in: ${err.message}", err)
        }.getOrNull()

        applyRemotePreferencesIfPresent(profile)

        val session = AuthSession(
            uid = firebaseUid,
            fullName = profile?.fullName?.ifBlank { user.displayName ?: "Builder" }
                ?: (user.displayName ?: "Builder"),
            email = profile?.email?.ifBlank { user.email ?: "" }
                ?: (user.email ?: ""),
            countryIso = profile?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
            countryFlag = profile?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
            countryDialCode = profile?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
            phoneNumber = profile?.phoneNumber ?: "",
            isGoogleAccount = true
        )
        _session.value = session
        syncEngine?.setAuthenticatedUser(firebaseUid, isGoogleAccount = true)
        return session
    }

    suspend fun registerLocalAccount(
        fullName: String,
        email: String,
        country: CountryCodeOption,
        phoneNumber: String,
        password: String
    ): AuthResult {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase(Locale.US)
        val cleanPhone = phoneNumber.filter { it.isDigit() || it == '-' || it == ' ' }.trim()
        val digitsOnly = cleanPhone.filter { it.isDigit() }

        if (cleanName.length < 2) return AuthResult.Error("Please enter your full name.")
        if (!EMAIL_REGEX.matches(cleanEmail)) return AuthResult.Error("Please enter a valid email address.")
        if (digitsOnly.length < 6 || digitsOnly.length > 15) {
            return AuthResult.Error("Please enter a valid mobile number (6–15 digits).")
        }
        if (password.length < 6) {
            return AuthResult.Error("Password must be at least 6 characters.")
        }

        return try {
            val previousLocal = localUserDao.getByEmail(cleanEmail)

            // 1. Register user in Firebase Authentication using createUserWithEmailAndPassword
            val authResult = Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
            val firebaseUser = Firebase.auth.currentUser ?: authResult.user
                ?: return AuthResult.Error("Firebase Authentication did not return a user.")

            runCatching {
                val profileUpdates = userProfileChangeRequest {
                    displayName = cleanName.take(100)
                }
                firebaseUser.updateProfile(profileUpdates).await()
            }

            // 2. Obtain actual Firebase UID from Firebase.auth.currentUser.uid
            val firebaseUid = Firebase.auth.currentUser?.uid ?: firebaseUser.uid

            // 3. Preserve and migrate any legacy local records associated with a previous deterministic/local UID
            if (previousLocal != null && previousLocal.id != firebaseUid) {
                migrateLegacyLocalUserToFirebaseUid(previousLocal, firebaseUid)
            }

            val (hash, salt) = PasswordHasher.hashPassword(password)
            val entity = LocalUserEntity(
                id = firebaseUid,
                fullName = cleanName.take(100),
                email = cleanEmail.take(254),
                countryIso = country.iso,
                countryFlag = country.flag,
                countryDialCode = country.dialCode,
                phoneNumber = cleanPhone.take(24),
                passwordHash = hash,
                passwordSalt = salt
            )
            localUserDao.upsertUser(entity)
            preferences.setActiveLocalUserId(firebaseUid)

            val currentCurrency = preferences.getPreferredCurrency()
            val currentUnit = preferences.preferredMeasurementUnit.first()
            firestoreProfiles.ensureUserProfile(
                uid = firebaseUid,
                fullName = entity.fullName,
                email = entity.email,
                preferredCurrency = currentCurrency,
                preferredMeasurementUnit = currentUnit.name,
                countryIso = entity.countryIso,
                countryFlag = entity.countryFlag,
                countryDialCode = entity.countryDialCode,
                phoneNumber = entity.phoneNumber
            ).onFailure { err ->
                Log.w("Auth", "Could not create user profile document during registration: ${err.message}", err)
            }

            val session = AuthSession(
                uid = firebaseUid,
                fullName = entity.fullName,
                email = entity.email,
                countryIso = entity.countryIso,
                countryFlag = entity.countryFlag,
                countryDialCode = entity.countryDialCode,
                phoneNumber = entity.phoneNumber,
                isGoogleAccount = false
            )
            _session.value = session
            syncEngine?.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
            AuthResult.Success(session)
        } catch (e: FirebaseAuthUserCollisionException) {
            AuthResult.Error("An account with this email already exists. Please sign in instead.")
        } catch (e: FirebaseAuthException) {
            Log.w("Auth", "Firebase Email/Password registration error (${e.errorCode}): ${e.message}", e)
            AuthResult.Error(e.localizedMessage ?: "Registration failed (${e.errorCode}). Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Firebase Email/Password registration failed", e)
            AuthResult.Error(e.message ?: "Registration failed. Please try again.")
        }
    }

    suspend fun loginLocalAccount(email: String, password: String): AuthResult {
        val cleanEmail = email.trim().lowercase(Locale.US)
        if (!EMAIL_REGEX.matches(cleanEmail)) {
            return AuthResult.Error("Please enter a valid email address.")
        }
        if (password.isEmpty()) {
            return AuthResult.Error("Please enter your password.")
        }

        return try {
            val previousLocal = localUserDao.getByEmail(cleanEmail)

            // 1. Sign in via Firebase Authentication signInWithEmailAndPassword
            val authResult = try {
                Firebase.auth.signInWithEmailAndPassword(cleanEmail, password).await()
            } catch (signInError: Exception) {
                // Seamless upgrade path: if a legacy local-only account existed on this device
                // (created before Firebase Email/Password auth was wired) and the password matches
                // their local hash, provision their Firebase Auth account automatically so their
                // local data migrates to their real Firebase.auth.currentUser.uid.
                val canUpgradeLegacyLocal = (signInError is FirebaseAuthInvalidUserException ||
                    signInError is FirebaseAuthInvalidCredentialsException) &&
                    previousLocal != null &&
                    PasswordHasher.verifyPassword(password, previousLocal.passwordHash, previousLocal.passwordSalt)

                if (canUpgradeLegacyLocal) {
                    Firebase.auth.createUserWithEmailAndPassword(cleanEmail, password).await()
                } else {
                    throw signInError
                }
            }

            val firebaseUser = Firebase.auth.currentUser ?: authResult.user
                ?: return AuthResult.Error("Firebase Authentication did not return a user.")

            // 2. Obtain actual Firebase UID from Firebase.auth.currentUser.uid
            val firebaseUid = Firebase.auth.currentUser?.uid ?: firebaseUser.uid

            // 3. Migrate any existing local records associated with a previous deterministic/local UID
            if (previousLocal != null && previousLocal.id != firebaseUid) {
                migrateLegacyLocalUserToFirebaseUid(previousLocal, firebaseUid)
            }

            val currentCurrency = preferences.getPreferredCurrency()
            val currentUnit = preferences.preferredMeasurementUnit.first()
            val fallbackName = previousLocal?.fullName?.ifBlank {
                firebaseUser.displayName ?: "Builder"
            } ?: (firebaseUser.displayName ?: "Builder")

            val remoteProfile = firestoreProfiles.ensureUserProfile(
                uid = firebaseUid,
                fullName = fallbackName,
                email = cleanEmail,
                preferredCurrency = currentCurrency,
                preferredMeasurementUnit = currentUnit.name,
                countryIso = previousLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                countryFlag = previousLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                countryDialCode = previousLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                phoneNumber = previousLocal?.phoneNumber ?: ""
            ).getOrNull() ?: firestoreProfiles.getUserProfile(firebaseUid)

            applyRemotePreferencesIfPresent(remoteProfile)

            val (hash, salt) = PasswordHasher.hashPassword(password)
            val resolvedEntity = LocalUserEntity(
                id = firebaseUid,
                fullName = remoteProfile?.fullName?.ifBlank { fallbackName } ?: fallbackName,
                email = cleanEmail,
                countryIso = remoteProfile?.countryIso?.ifBlank {
                    previousLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso
                } ?: previousLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                countryFlag = remoteProfile?.countryFlag?.ifBlank {
                    previousLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag
                } ?: previousLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                countryDialCode = remoteProfile?.countryDialCode?.ifBlank {
                    previousLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode
                } ?: previousLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                phoneNumber = remoteProfile?.phoneNumber?.ifBlank {
                    previousLocal?.phoneNumber ?: ""
                } ?: previousLocal?.phoneNumber ?: "",
                passwordHash = hash,
                passwordSalt = salt
            )
            localUserDao.upsertUser(resolvedEntity)
            preferences.setActiveLocalUserId(firebaseUid)
            if (remoteProfile != null) {
                preferences.markInitialSetupCompleted(firebaseUid)
            }

            val session = AuthSession(
                uid = firebaseUid,
                fullName = resolvedEntity.fullName,
                email = resolvedEntity.email,
                countryIso = resolvedEntity.countryIso,
                countryFlag = resolvedEntity.countryFlag,
                countryDialCode = resolvedEntity.countryDialCode,
                phoneNumber = resolvedEntity.phoneNumber,
                isGoogleAccount = false
            )
            _session.value = session
            syncEngine?.setAuthenticatedUser(firebaseUid, isGoogleAccount = false)
            AuthResult.Success(session)
        } catch (e: FirebaseAuthInvalidUserException) {
            AuthResult.Error("Invalid email or password.")
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            AuthResult.Error("Invalid email or password.")
        } catch (e: FirebaseAuthException) {
            Log.w("Auth", "Firebase Email/Password login error (${e.errorCode}): ${e.message}", e)
            AuthResult.Error(e.localizedMessage ?: "Login failed (${e.errorCode}). Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Firebase Email/Password login failed", e)
            AuthResult.Error(e.message ?: "Login failed. Please try again.")
        }
    }

    /**
     * Safely migrates a pre-existing local user record (e.g., from a legacy deterministic `usr_...`
     * or random UUID) to the user's actual `Firebase.auth.currentUser.uid`, notifying the
     * [CloudSyncEngine] so all locally stored projects, expenses, materials, workers, categories,
     * reminders, and notifications are preserved and uploaded under `/users/{firebaseUid}`.
     */
    private suspend fun migrateLegacyLocalUserToFirebaseUid(
        legacyUser: LocalUserEntity,
        firebaseUid: String
    ) {
        if (legacyUser.id == firebaseUid) return
        syncEngine?.recordLegacyUidForMigration(
            legacyUid = legacyUser.id,
            targetFirebaseUid = firebaseUid
        )
        localUserDao.deleteById(legacyUser.id)
        localUserDao.upsertUser(
            legacyUser.copy(
                id = firebaseUid,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun updateProfile(
        fullName: String,
        country: CountryCodeOption,
        phoneNumber: String
    ): Result<AuthSession> {
        val current = _session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: current.uid
        val cleanName = fullName.trim().ifBlank { current.fullName }.take(100)
        val cleanPhone = phoneNumber.filter { it.isDigit() || it == '-' || it == ' ' }.trim().take(24)
        val preferredCurrency = preferences.getPreferredCurrency()

        return try {
            if (!current.isGoogleAccount) {
                val existing = localUserDao.getById(activeUid) ?: localUserDao.getByEmail(current.email)
                if (existing != null) {
                    localUserDao.upsertUser(
                        existing.copy(
                            id = activeUid,
                            fullName = cleanName,
                            countryIso = country.iso,
                            countryFlag = country.flag,
                            countryDialCode = country.dialCode,
                            phoneNumber = cleanPhone,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
            val cloudResult = firestoreProfiles.updateProfile(
                uid = activeUid,
                fullName = cleanName,
                country = country,
                phoneNumber = cleanPhone,
                preferredCurrency = preferredCurrency
            )
            cloudResult.getOrThrow()

            val updated = current.copy(
                uid = activeUid,
                fullName = cleanName,
                countryIso = country.iso,
                countryFlag = country.flag,
                countryDialCode = country.dialCode,
                phoneNumber = cleanPhone
            )
            _session.value = updated
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncPreferredCurrency(currencyCode: String) {
        preferences.setPreferredCurrency(currencyCode)
        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: _session.value?.uid
        if (!activeUid.isNullOrBlank()) {
            runCatching {
                firestoreProfiles.updatePreferredCurrency(activeUid, currencyCode)
            }
        }
    }

    suspend fun syncPreferredMeasurementUnit(unit: MeasurementUnit) {
        preferences.setPreferredMeasurementUnit(unit)
        val activeUid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull() ?: _session.value?.uid
        if (!activeUid.isNullOrBlank()) {
            runCatching {
                firestoreProfiles.updatePreferredMeasurementUnit(activeUid, unit.name)
            }
        }
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            runCatching { Firebase.auth.signOut() }
            runCatching {
                val activityOrApp = context.findActivity() ?: appContext
                CredentialManager.create(activityOrApp)
                    .clearCredentialState(ClearCredentialStateRequest())
            }
            runCatching { preferences.setActiveLocalUserId(null) }
            syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
            _session.value = null
        }
    }

    private suspend fun applyRemotePreferencesIfPresent(remoteProfile: UserProfileDocument?) {
        if (remoteProfile == null) return
        if (remoteProfile.preferredCurrency.isNotBlank()) {
            preferences.setPreferredCurrency(remoteProfile.preferredCurrency)
        }
        if (remoteProfile.preferredMeasurementUnit.isNotBlank()) {
            val unit = MeasurementUnit.entries.firstOrNull {
                it.name.equals(remoteProfile.preferredMeasurementUnit, ignoreCase = true)
            } ?: MeasurementUnit.FEET
            preferences.setPreferredMeasurementUnit(unit)
        }
    }

    private fun FirebaseUser.isGoogleProviderUser(): Boolean {
        return providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
    }

    private fun resolveWebClientId(): String? {
        return runCatching {
            appContext.getString(R.string.default_web_client_id).takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun Context.findActivity(): Activity? {
        var ctx: Context? = this
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    companion object {
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
