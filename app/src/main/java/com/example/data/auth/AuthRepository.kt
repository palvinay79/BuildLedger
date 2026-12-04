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
import kotlinx.coroutines.withTimeoutOrNull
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
    data class VerificationRequired(
        val uid: String,
        val email: String,
        val message: String
    ) : AuthResult
    data object Cancelled : AuthResult
    data class Error(val message: String) : AuthResult
}

data class FirebaseUserSnapshot(
    val uid: String,
    val email: String,
    val displayName: String?,
    val isEmailVerified: Boolean,
    val isGoogleProvider: Boolean
)

interface FirebaseAuthClient {
    fun currentUser(): FirebaseUserSnapshot?
    suspend fun createUserWithEmailAndPassword(email: String, password: String): FirebaseUserSnapshot
    suspend fun signInWithEmailAndPassword(email: String, password: String): FirebaseUserSnapshot
    suspend fun updateDisplayName(displayName: String)
    suspend fun sendEmailVerification()
    suspend fun reloadCurrentUser(): FirebaseUserSnapshot?
    suspend fun sendPasswordResetEmail(email: String)
    suspend fun signOut()
}

class DefaultFirebaseAuthClient : FirebaseAuthClient {
    override fun currentUser(): FirebaseUserSnapshot? {
        val user = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return null
        return user.toSnapshot()
    }

    override suspend fun createUserWithEmailAndPassword(
        email: String,
        password: String
    ): FirebaseUserSnapshot {
        val authResult = Firebase.auth.createUserWithEmailAndPassword(email, password).await()
        val user = Firebase.auth.currentUser ?: authResult.user
            ?: error("Firebase Authentication did not return a user.")
        return user.toSnapshot()
    }

    override suspend fun signInWithEmailAndPassword(
        email: String,
        password: String
    ): FirebaseUserSnapshot {
        val authResult = Firebase.auth.signInWithEmailAndPassword(email, password).await()
        val user = Firebase.auth.currentUser ?: authResult.user
            ?: error("Firebase Authentication did not return a user.")
        return user.toSnapshot()
    }

    override suspend fun updateDisplayName(displayName: String) {
        val user = Firebase.auth.currentUser ?: return
        val profileUpdates = userProfileChangeRequest {
            this.displayName = displayName
        }
        user.updateProfile(profileUpdates).await()
    }

    override suspend fun sendEmailVerification() {
        val user = Firebase.auth.currentUser
            ?: throw IllegalStateException("No active Firebase user found to verify.")
        user.sendEmailVerification().await()
    }

    override suspend fun reloadCurrentUser(): FirebaseUserSnapshot? {
        val user = Firebase.auth.currentUser ?: return null
        user.reload().await()
        return (Firebase.auth.currentUser ?: user).toSnapshot()
    }

    override suspend fun sendPasswordResetEmail(email: String) {
        com.google.firebase.auth.FirebaseAuth.getInstance().sendPasswordResetEmail(email).await()
    }

    override suspend fun signOut() {
        Firebase.auth.signOut()
    }

    private fun FirebaseUser.toSnapshot(): FirebaseUserSnapshot {
        val isGoogle = providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID }
        return FirebaseUserSnapshot(
            uid = uid,
            email = email ?: "",
            displayName = displayName,
            isEmailVerified = isEmailVerified,
            isGoogleProvider = isGoogle
        )
    }
}

class AuthRepository(
    private val appContext: Context,
    private val localUserDao: LocalUserDao,
    private val preferences: ThemePreferencesRepository,
    private val firestoreProfiles: UserProfileFirestoreRepository,
    private val syncEngine: CloudSyncEngine? = null,
    private val firebaseAuthClient: FirebaseAuthClient = DefaultFirebaseAuthClient(),
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private val _session = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _isCheckingSession = MutableStateFlow(true)
    val isCheckingSession: StateFlow<Boolean> = _isCheckingSession.asStateFlow()

    private val _pendingVerificationEmail = MutableStateFlow<String?>(null)
    val pendingVerificationEmail: StateFlow<String?> = _pendingVerificationEmail.asStateFlow()

    private var lastVerificationEmailSentAtMillis: Long = 0L
    private val recentPasswordResetRequests = mutableMapOf<String, Long>()

    suspend fun restoreSession() {
        _isCheckingSession.value = true
        try {
            val firebaseUser = runCatching { firebaseAuthClient.currentUser() }.getOrNull()
            if (firebaseUser != null) {
                val firebaseUid = firebaseUser.uid
                val isGoogle = firebaseUser.isGoogleProvider
                val normalizedEmail = firebaseUser.email.trim().lowercase(Locale.US)

                // Restrict unverified Email/Password users while never disrupting Google Sign-In users
                // or existing pre-verification legacy accounts unless they are in a pending verification state
                if (!isGoogle && !firebaseUser.isEmailVerified) {
                    val reloaded = runCatching { firebaseAuthClient.reloadCurrentUser() }.getOrNull() ?: firebaseUser
                    if (!reloaded.isEmailVerified) {
                        _session.value = null
                        _pendingVerificationEmail.value = normalizedEmail.ifBlank { reloaded.email }
                        syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
                        return
                    }
                }

                _pendingVerificationEmail.value = null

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
        _pendingVerificationEmail.value = null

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
            val firebaseUser = firebaseAuthClient.createUserWithEmailAndPassword(cleanEmail, password)

            runCatching {
                firebaseAuthClient.updateDisplayName(cleanName.take(100))
            }

            // 2. Obtain actual Firebase UID
            val firebaseUid = firebaseAuthClient.currentUser()?.uid ?: firebaseUser.uid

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

            // 4. Send verification email using Firebase Authentication's sendEmailVerification()
            var verificationEmailError: String? = null
            runCatching {
                firebaseAuthClient.sendEmailVerification()
                lastVerificationEmailSentAtMillis = clockMillis()
            }.onFailure { err ->
                Log.w("Auth", "Failed to send initial verification email: ${err.message}", err)
                verificationEmailError = mapFirebaseAuthErrorMessage(
                    err,
                    fallback = "Account created, but we could not send the verification email automatically. Please tap 'Resend Verification Email'."
                )
            }

            _pendingVerificationEmail.value = entity.email
            _session.value = null
            syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)

            AuthResult.VerificationRequired(
                uid = firebaseUid,
                email = entity.email,
                message = verificationEmailError
                    ?: "A verification email has been sent to ${entity.email}. Please verify your email before continuing."
            )
        } catch (e: FirebaseAuthUserCollisionException) {
            AuthResult.Error("An account with this email already exists. Please sign in instead.")
        } catch (e: FirebaseAuthException) {
            Log.w("Auth", "Firebase Email/Password registration error (${e.errorCode}): ${e.message}", e)
            AuthResult.Error(mapFirebaseAuthErrorMessage(e, "Registration failed (${e.errorCode}). Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Firebase Email/Password registration failed", e)
            AuthResult.Error(mapFirebaseAuthErrorMessage(e, "Registration failed. Please try again."))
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
            var upgradedLegacyAccount = false

            // 1. Sign in via Firebase Authentication signInWithEmailAndPassword
            val firebaseUser = try {
                firebaseAuthClient.signInWithEmailAndPassword(cleanEmail, password)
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
                    upgradedLegacyAccount = true
                    firebaseAuthClient.createUserWithEmailAndPassword(cleanEmail, password)
                } else {
                    throw signInError
                }
            }

            // 2. Obtain actual Firebase UID from Firebase.auth.currentUser.uid
            val firebaseUid = firebaseAuthClient.currentUser()?.uid ?: firebaseUser.uid

            // 3. Migrate any existing local records associated with a previous deterministic/local UID
            if (previousLocal != null && previousLocal.id != firebaseUid) {
                migrateLegacyLocalUserToFirebaseUid(previousLocal, firebaseUid)
            }

            // 4. Reload and enforce email verification for unverified Email/Password users
            // (Google Sign-In users and auto-upgraded pre-existing local accounts are never disrupted)
            val refreshedUser = runCatching { firebaseAuthClient.reloadCurrentUser() }.getOrNull() ?: firebaseUser
            if (!refreshedUser.isGoogleProvider && !refreshedUser.isEmailVerified && !upgradedLegacyAccount) {
                val (hash, salt) = PasswordHasher.hashPassword(password)
                val fallbackName = previousLocal?.fullName?.ifBlank {
                    refreshedUser.displayName ?: "Builder"
                } ?: (refreshedUser.displayName ?: "Builder")
                localUserDao.upsertUser(
                    LocalUserEntity(
                        id = firebaseUid,
                        fullName = fallbackName,
                        email = cleanEmail,
                        countryIso = previousLocal?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                        countryFlag = previousLocal?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                        countryDialCode = previousLocal?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                        phoneNumber = previousLocal?.phoneNumber ?: "",
                        passwordHash = hash,
                        passwordSalt = salt
                    )
                )
                preferences.setActiveLocalUserId(firebaseUid)
                _pendingVerificationEmail.value = cleanEmail
                _session.value = null
                syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
                return AuthResult.VerificationRequired(
                    uid = firebaseUid,
                    email = cleanEmail,
                    message = "Your email address ($cleanEmail) is not verified yet. Please check your inbox and verify your email, or tap 'Resend Verification Email'."
                )
            }

            _pendingVerificationEmail.value = null
            return completeVerifiedEmailLogin(
                firebaseUid = firebaseUid,
                cleanEmail = cleanEmail,
                displayName = refreshedUser.displayName,
                previousLocal = previousLocal,
                passwordForCache = password
            )
        } catch (e: FirebaseAuthInvalidUserException) {
            AuthResult.Error("Invalid email or password.")
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            AuthResult.Error("Invalid email or password.")
        } catch (e: FirebaseAuthException) {
            Log.w("Auth", "Firebase Email/Password login error (${e.errorCode}): ${e.message}", e)
            AuthResult.Error(mapFirebaseAuthErrorMessage(e, "Login failed (${e.errorCode}). Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Firebase Email/Password login failed", e)
            AuthResult.Error(mapFirebaseAuthErrorMessage(e, "Login failed. Please try again."))
        }
    }

    /**
     * Reloads the current Firebase user and checks `isEmailVerified`.
     * If verified, completes login and grants full access to the app and Firestore cloud sync.
     * If still unverified, keeps the user on the verification screen with a friendly message.
     */
    suspend fun checkEmailVerificationAndContinue(): AuthResult {
        return try {
            val reloadedUser = firebaseAuthClient.reloadCurrentUser()
                ?: firebaseAuthClient.currentUser()
                ?: return AuthResult.Error("Your verification session expired. Please sign in again with your email and password.")

            val firebaseUid = reloadedUser.uid
            val cleanEmail = reloadedUser.email.trim().lowercase(Locale.US)
                .ifBlank { _pendingVerificationEmail.value.orEmpty() }

            if (!reloadedUser.isEmailVerified && !reloadedUser.isGoogleProvider) {
                _pendingVerificationEmail.value = cleanEmail
                _session.value = null
                return AuthResult.VerificationRequired(
                    uid = firebaseUid,
                    email = cleanEmail,
                    message = "Your email ($cleanEmail) hasn't been verified yet. Please click the verification link in your email inbox (or spam folder) and then tap 'I've Verified – Continue'."
                )
            }

            _pendingVerificationEmail.value = null
            val cachedLocal = localUserDao.getById(firebaseUid)
                ?: (if (cleanEmail.isNotBlank()) localUserDao.getByEmail(cleanEmail) else null)

            completeVerifiedEmailLogin(
                firebaseUid = firebaseUid,
                cleanEmail = cleanEmail,
                displayName = reloadedUser.displayName,
                previousLocal = cachedLocal,
                passwordForCache = null
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Failed to reload Firebase user during verification check", e)
            AuthResult.Error(
                mapFirebaseAuthErrorMessage(
                    e,
                    "Unable to check verification status right now. Please check your internet connection and try again."
                )
            )
        }
    }

    /**
     * Resends the Firebase verification email to the currently registered/logged-in unverified user,
     * enforcing a cooldown limit and friendly handling of Firebase rate-limit errors.
     */
    suspend fun resendVerificationEmail(): Result<String> {
        val now = clockMillis()
        val elapsedSeconds = (now - lastVerificationEmailSentAtMillis) / 1000L
        if (lastVerificationEmailSentAtMillis > 0L && elapsedSeconds < VERIFICATION_RESEND_COOLDOWN_SECONDS) {
            val remaining = (VERIFICATION_RESEND_COOLDOWN_SECONDS - elapsedSeconds).coerceAtLeast(1L)
            return Result.failure(
                IllegalStateException("Please wait ${remaining}s before requesting another verification email.")
            )
        }

        return try {
            val currentUser = firebaseAuthClient.currentUser()
                ?: return Result.failure(
                    IllegalStateException("Session expired. Please return to login and sign in to resend the verification email.")
                )
            val targetEmail = currentUser.email.ifBlank { _pendingVerificationEmail.value.orEmpty() }
            firebaseAuthClient.sendEmailVerification()
            lastVerificationEmailSentAtMillis = now
            Result.success(
                "Verification email resent to $targetEmail. Please check your inbox and spam folder."
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Failed to resend verification email", e)
            Result.failure(
                IllegalStateException(
                    mapFirebaseAuthErrorMessage(
                        e,
                        "Could not resend verification email right now. Please wait a moment and try again."
                    )
                )
            )
        }
    }

    /**
     * Sends a password reset email using Firebase's native `FirebaseAuth.getInstance().sendPasswordResetEmail(email)`.
     * Validates the email address, prevents repeated rapid submissions for the same email, and returns a friendly
     * confirmation message without leaking account existence.
     */
    suspend fun sendPasswordResetEmail(email: String): Result<String> {
        val cleanEmail = email.trim().lowercase(Locale.US)
        if (cleanEmail.isBlank()) {
            return Result.failure(IllegalArgumentException("Please enter your registered email address."))
        }
        if (!EMAIL_REGEX.matches(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Please enter a valid email address."))
        }

        val now = clockMillis()
        val lastSentAt = recentPasswordResetRequests[cleanEmail] ?: 0L
        val elapsedSeconds = (now - lastSentAt) / 1000L
        if (lastSentAt > 0L && elapsedSeconds < PASSWORD_RESET_COOLDOWN_SECONDS) {
            val remaining = (PASSWORD_RESET_COOLDOWN_SECONDS - elapsedSeconds).coerceAtLeast(1L)
            return Result.failure(
                IllegalStateException("A reset link was just requested for this email. Please wait ${remaining}s before trying again.")
            )
        }

        return try {
            firebaseAuthClient.sendPasswordResetEmail(cleanEmail)
            recentPasswordResetRequests[cleanEmail] = now
            Result.success(PASSWORD_RESET_SUCCESS_MESSAGE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthInvalidUserException) {
            // Do not leak whether an account exists; show the standard privacy-preserving message
            recentPasswordResetRequests[cleanEmail] = now
            Result.success(PASSWORD_RESET_SUCCESS_MESSAGE)
        } catch (e: Exception) {
            Log.w("Auth", "sendPasswordResetEmail failed for $cleanEmail", e)
            Result.failure(
                IllegalStateException(
                    mapFirebaseAuthErrorMessage(
                        e,
                        "Unable to send password reset email right now. Please check your internet connection and try again."
                    )
                )
            )
        }
    }

    /**
     * Leaves the email verification screen and signs out the unverified Firebase session
     * so the user can return cleanly to the login screen without deleting any local or cloud data.
     */
    suspend fun cancelPendingEmailVerification() {
        withContext(NonCancellable) {
            _pendingVerificationEmail.value = null
            runCatching { firebaseAuthClient.signOut() }
            _session.value = null
            syncEngine?.setAuthenticatedUser(null, isGoogleAccount = false)
        }
    }

    private suspend fun completeVerifiedEmailLogin(
        firebaseUid: String,
        cleanEmail: String,
        displayName: String?,
        previousLocal: LocalUserEntity?,
        passwordForCache: String?
    ): AuthResult {
        val currentCurrency = preferences.getPreferredCurrency()
        val currentUnit = preferences.preferredMeasurementUnit.first()
        val fallbackName = previousLocal?.fullName?.ifBlank {
            displayName ?: "Builder"
        } ?: (displayName ?: "Builder")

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

        val (hash, salt) = if (passwordForCache != null) {
            PasswordHasher.hashPassword(passwordForCache)
        } else if (previousLocal != null) {
            previousLocal.passwordHash to previousLocal.passwordSalt
        } else {
            "" to ""
        }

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
        return AuthResult.Success(session)
    }

    private fun mapFirebaseAuthErrorMessage(error: Throwable, fallback: String): String {
        val raw = (error.message ?: "").uppercase(Locale.US)
        val code = (error as? FirebaseAuthException)?.errorCode?.uppercase(Locale.US).orEmpty()
        return when {
            code == "ERROR_INVALID_EMAIL" || raw.contains("INVALID_EMAIL") ->
                "Please enter a valid email address."
            code == "ERROR_EMAIL_ALREADY_IN_USE" || raw.contains("EMAIL_EXISTS") ->
                "An account with this email already exists. Please sign in instead."
            code == "ERROR_WEAK_PASSWORD" || raw.contains("WEAK_PASSWORD") ->
                "Password is too weak. Please use at least 6 characters."
            code == "ERROR_USER_DISABLED" || raw.contains("USER_DISABLED") ->
                "This account has been disabled. Please contact support."
            raw.contains("TOO_MANY_ATTEMPTS_TRY_LATER") ||
                raw.contains("TOO-MANY-REQUESTS") ||
                raw.contains("ERROR_TOO_MANY_REQUESTS") ||
                raw.contains("BLOCKED ALL REQUESTS") ->
                "Too many requests were sent recently. Please wait a few minutes before trying again."
            raw.contains("NETWORK_ERROR") ||
                raw.contains("UNABLE TO RESOLVE HOST") ||
                raw.contains("FAILED TO CONNECT") ->
                "Network connection unavailable. Please check your internet connection and try again."
            else -> error.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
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
        val activeUid = runCatching { firebaseAuthClient.currentUser()?.uid }.getOrNull() ?: current.uid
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
        val activeUid = runCatching { firebaseAuthClient.currentUser()?.uid }.getOrNull() ?: _session.value?.uid
        if (!activeUid.isNullOrBlank()) {
            runCatching {
                firestoreProfiles.updatePreferredCurrency(activeUid, currencyCode)
            }
        }
    }

    suspend fun syncPreferredMeasurementUnit(unit: MeasurementUnit) {
        preferences.setPreferredMeasurementUnit(unit)
        val activeUid = runCatching { firebaseAuthClient.currentUser()?.uid }.getOrNull() ?: _session.value?.uid
        if (!activeUid.isNullOrBlank()) {
            runCatching {
                firestoreProfiles.updatePreferredMeasurementUnit(activeUid, unit.name)
            }
        }
    }

    suspend fun signOut(context: Context) {
        withContext(NonCancellable) {
            _pendingVerificationEmail.value = null
            runCatching { firebaseAuthClient.signOut() }
            runCatching {
                val activity = context.findActivity()
                if (activity != null) {
                    withTimeoutOrNull(1500L) {
                        CredentialManager.create(activity)
                            .clearCredentialState(ClearCredentialStateRequest())
                    }
                }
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
        const val VERIFICATION_RESEND_COOLDOWN_SECONDS = 30L
        const val PASSWORD_RESET_COOLDOWN_SECONDS = 30L
        const val PASSWORD_RESET_SUCCESS_MESSAGE =
            "If an account exists for this email, a password reset link will be sent. Please check your inbox and spam folder."
    }
}
