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
import com.example.domain.calculator.MeasurementUnit
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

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
    private val firestoreProfiles: UserProfileFirestoreRepository
) {
    private val _session = MutableStateFlow<AuthSession?>(null)
    val session: StateFlow<AuthSession?> = _session.asStateFlow()

    private val _isCheckingSession = MutableStateFlow(true)
    val isCheckingSession: StateFlow<Boolean> = _isCheckingSession.asStateFlow()

    suspend fun restoreSession() {
        _isCheckingSession.value = true
        try {
            val firebaseUser = Firebase.auth.currentUser
            if (firebaseUser != null) {
                val remoteProfile = firestoreProfiles.getUserProfile(firebaseUser.uid)
                if (remoteProfile != null && remoteProfile.preferredCurrency.isNotBlank()) {
                    preferences.setPreferredCurrency(remoteProfile.preferredCurrency)
                }
                if (remoteProfile != null && remoteProfile.preferredMeasurementUnit.isNotBlank()) {
                    val unit = MeasurementUnit.entries.firstOrNull {
                        it.name.equals(remoteProfile.preferredMeasurementUnit, ignoreCase = true)
                    } ?: MeasurementUnit.FEET
                    preferences.setPreferredMeasurementUnit(unit)
                }
                _session.value = AuthSession(
                    uid = firebaseUser.uid,
                    fullName = remoteProfile?.fullName?.ifBlank { firebaseUser.displayName ?: "Builder" }
                        ?: (firebaseUser.displayName ?: "Builder"),
                    email = remoteProfile?.email?.ifBlank { firebaseUser.email ?: "" }
                        ?: (firebaseUser.email ?: ""),
                    countryIso = remoteProfile?.countryIso ?: CountryCodeCatalog.defaultCountry.iso,
                    countryFlag = remoteProfile?.countryFlag ?: CountryCodeCatalog.defaultCountry.flag,
                    countryDialCode = remoteProfile?.countryDialCode ?: CountryCodeCatalog.defaultCountry.dialCode,
                    phoneNumber = remoteProfile?.phoneNumber ?: "",
                    isGoogleAccount = true
                )
                return
            }

            val localId = preferences.getActiveLocalUserId()
            if (!localId.isNullOrBlank()) {
                val localUser = localUserDao.getById(localId)
                if (localUser != null) {
                    _session.value = localUser.toSession()
                    return
                } else {
                    preferences.setActiveLocalUserId(null)
                }
            }
            _session.value = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Auth", "Session restoration failed", e)
            _session.value = null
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
        val user = authResult.user ?: error("Firebase authentication succeeded without a user.")
        preferences.setActiveLocalUserId(null)

        val currentCurrency = preferences.getPreferredCurrency()
        val currentUnit = preferences.preferredMeasurementUnit.first()
        val profile = firestoreProfiles.ensureProfileOnGoogleSignIn(
            uid = user.uid,
            fullName = user.displayName ?: "Builder",
            email = user.email ?: "",
            preferredCurrency = currentCurrency,
            preferredMeasurementUnit = currentUnit.name
        ).onFailure { err ->
            Log.w("Auth", "Could not sync user profile document during sign-in: ${err.message}", err)
        }.getOrNull()

        if (profile != null && profile.preferredCurrency.isNotBlank()) {
            preferences.setPreferredCurrency(profile.preferredCurrency)
        }
        if (profile != null && profile.preferredMeasurementUnit.isNotBlank()) {
            val unit = MeasurementUnit.entries.firstOrNull {
                it.name.equals(profile.preferredMeasurementUnit, ignoreCase = true)
            } ?: MeasurementUnit.FEET
            preferences.setPreferredMeasurementUnit(unit)
        }

        val session = AuthSession(
            uid = user.uid,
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
        val cleanEmail = email.trim().lowercase()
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
            val existing = localUserDao.getByEmail(cleanEmail)
            if (existing != null) {
                return AuthResult.Error("An account with this email already exists. Please sign in instead.")
            }
            val (hash, salt) = PasswordHasher.hashPassword(password)
            val entity = LocalUserEntity(
                fullName = cleanName.take(100),
                email = cleanEmail.take(254),
                countryIso = country.iso,
                countryFlag = country.flag,
                countryDialCode = country.dialCode,
                phoneNumber = cleanPhone.take(24),
                passwordHash = hash,
                passwordSalt = salt
            )
            localUserDao.insertUser(entity)
            Firebase.auth.signOut()
            preferences.setActiveLocalUserId(entity.id)
            val session = entity.toSession()
            _session.value = session
            AuthResult.Success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Registration failed. Please try again.")
        }
    }

    suspend fun loginLocalAccount(email: String, password: String): AuthResult {
        val cleanEmail = email.trim().lowercase()
        if (!EMAIL_REGEX.matches(cleanEmail)) {
            return AuthResult.Error("Please enter a valid email address.")
        }
        if (password.isEmpty()) {
            return AuthResult.Error("Please enter your password.")
        }

        return try {
            val user = localUserDao.getByEmail(cleanEmail)
                ?: return AuthResult.Error("Invalid email or password.")
            if (!PasswordHasher.verifyPassword(password, user.passwordHash, user.passwordSalt)) {
                return AuthResult.Error("Invalid email or password.")
            }
            Firebase.auth.signOut()
            preferences.setActiveLocalUserId(user.id)
            val session = user.toSession()
            _session.value = session
            AuthResult.Success(session)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AuthResult.Error(e.message ?: "Login failed. Please try again.")
        }
    }

    suspend fun updateProfile(
        fullName: String,
        country: CountryCodeOption,
        phoneNumber: String
    ): Result<AuthSession> {
        val current = _session.value ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = fullName.trim().ifBlank { current.fullName }.take(100)
        val cleanPhone = phoneNumber.filter { it.isDigit() || it == '-' || it == ' ' }.trim().take(24)
        val preferredCurrency = preferences.getPreferredCurrency()

        return try {
            if (current.isGoogleAccount) {
                firestoreProfiles.updateProfile(
                    uid = current.uid,
                    fullName = cleanName,
                    country = country,
                    phoneNumber = cleanPhone,
                    preferredCurrency = preferredCurrency
                ).getOrThrow()
            } else {
                val existing = localUserDao.getById(current.uid)
                    ?: return Result.failure(IllegalStateException("Local account not found"))
                localUserDao.updateUser(
                    existing.copy(
                        fullName = cleanName,
                        countryIso = country.iso,
                        countryFlag = country.flag,
                        countryDialCode = country.dialCode,
                        phoneNumber = cleanPhone,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            val updated = current.copy(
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
        val current = _session.value
        if (current != null && current.isGoogleAccount) {
            firestoreProfiles.updatePreferredCurrency(current.uid, currencyCode)
        }
    }

    suspend fun syncPreferredMeasurementUnit(unit: MeasurementUnit) {
        preferences.setPreferredMeasurementUnit(unit)
        val current = _session.value
        if (current != null && current.isGoogleAccount) {
            firestoreProfiles.updatePreferredMeasurementUnit(current.uid, unit.name)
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
            _session.value = null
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

    private fun LocalUserEntity.toSession(): AuthSession = AuthSession(
        uid = id,
        fullName = fullName,
        email = email,
        countryIso = countryIso,
        countryFlag = countryFlag,
        countryDialCode = countryDialCode,
        phoneNumber = phoneNumber,
        isGoogleAccount = false
    )

    companion object {
        private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    }
}
