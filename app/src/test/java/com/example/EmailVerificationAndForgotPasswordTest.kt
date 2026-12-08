package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.auth.AuthRepository
import com.example.data.auth.AuthResult
import com.example.data.auth.CountryCodeCatalog
import com.example.data.auth.CountryCodeOption
import com.example.data.auth.FirebaseAuthClient
import com.example.data.auth.FirebaseUserSnapshot
import com.example.data.auth.PasswordHasher
import com.example.data.auth.UserProfileDocument
import com.example.data.auth.UserProfileFirestoreRepository
import com.example.data.local.BuildLedgerDatabase
import com.example.data.local.LocalUserEntity
import com.example.data.local.ProjectEntity
import com.example.data.local.SyncStatus
import com.example.data.repository.NotificationSettingsRepository
import com.example.data.repository.OfflineFirstConstructionRepository
import com.example.data.repository.ThemePreferencesRepository
import com.example.data.sync.FirestoreCloudSyncEngine
import com.example.ui.auth.AuthMode
import com.example.ui.auth.AuthScreenDestination
import com.example.ui.auth.AuthViewModel
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * In-memory [FirebaseAuthClient] for testing registration, email verification (`sendEmailVerification`),
 * `reloadCurrentUser()` (`isEmailVerified`), resend rate limiting, forgot password (`sendPasswordResetEmail`),
 * password reset completion, login with the new password, Google Sign-In preservation, and legacy account upgrade.
 */
class FakeFirebaseAuthClient : FirebaseAuthClient {
    data class RegisteredAccount(
        val uid: String,
        val email: String,
        var password: String,
        var displayName: String? = null,
        var isEmailVerified: Boolean = false,
        val isGoogleProvider: Boolean = false
    )

    private val accountsByEmail = mutableMapOf<String, RegisteredAccount>()
    private var activeAccount: RegisteredAccount? = null
    private var uidCounter = 1000

    var verificationEmailsSentCount = 0
    val verificationEmailsSentTo = mutableListOf<String>()
    val passwordResetEmailsSentTo = mutableListOf<String>()
    var simulateTooManyRequestsOnNextSend = false

    fun seedGoogleUser(uid: String, email: String, displayName: String) {
        val clean = email.trim().lowercase()
        val acct = RegisteredAccount(
            uid = uid,
            email = clean,
            password = "",
            displayName = displayName,
            isEmailVerified = true,
            isGoogleProvider = true
        )
        accountsByEmail[clean] = acct
        activeAccount = acct
    }

    fun seedExistingEmailUser(
        uid: String,
        email: String,
        password: String,
        displayName: String,
        isEmailVerified: Boolean
    ) {
        val clean = email.trim().lowercase()
        val acct = RegisteredAccount(
            uid = uid,
            email = clean,
            password = password,
            displayName = displayName,
            isEmailVerified = isEmailVerified,
            isGoogleProvider = false
        )
        accountsByEmail[clean] = acct
    }

    fun markEmailVerifiedInCloud(email: String) {
        val clean = email.trim().lowercase()
        accountsByEmail[clean]?.isEmailVerified = true
    }

    fun completePasswordResetLinkInCloud(email: String, newPassword: String) {
        val clean = email.trim().lowercase()
        val acct = accountsByEmail[clean] ?: error("No account found for $clean")
        acct.password = newPassword
    }

    override fun currentUser(): FirebaseUserSnapshot? {
        val current = activeAccount ?: return null
        return FirebaseUserSnapshot(
            uid = current.uid,
            email = current.email,
            displayName = current.displayName,
            isEmailVerified = current.isEmailVerified,
            isGoogleProvider = current.isGoogleProvider
        )
    }

    override suspend fun createUserWithEmailAndPassword(
        email: String,
        password: String
    ): FirebaseUserSnapshot {
        val clean = email.trim().lowercase()
        if (accountsByEmail.containsKey(clean)) {
            throw IllegalStateException("EMAIL_EXISTS")
        }
        uidCounter += 1
        val newAccount = RegisteredAccount(
            uid = "firebase_uid_${uidCounter}",
            email = clean,
            password = password,
            displayName = null,
            isEmailVerified = false,
            isGoogleProvider = false
        )
        accountsByEmail[clean] = newAccount
        activeAccount = newAccount
        return currentUser()!!
    }

    override suspend fun signInWithEmailAndPassword(
        email: String,
        password: String
    ): FirebaseUserSnapshot {
        val clean = email.trim().lowercase()
        val acct = accountsByEmail[clean]
            ?: throw FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "There is no user record corresponding to this identifier.")
        if (acct.password != password) {
            throw FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "The password is invalid.")
        }
        activeAccount = acct
        return currentUser()!!
    }

    override suspend fun updateDisplayName(displayName: String) {
        activeAccount?.displayName = displayName
    }

    override suspend fun sendEmailVerification() {
        if (simulateTooManyRequestsOnNextSend) {
            simulateTooManyRequestsOnNextSend = false
            throw IllegalStateException("TOO_MANY_ATTEMPTS_TRY_LATER")
        }
        val acct = activeAccount ?: throw IllegalStateException("No active Firebase user")
        verificationEmailsSentCount += 1
        verificationEmailsSentTo.add(acct.email)
    }

    override suspend fun reloadCurrentUser(): FirebaseUserSnapshot? {
        val current = activeAccount ?: return null
        val fresh = accountsByEmail[current.email] ?: current
        activeAccount = fresh
        return currentUser()
    }

    override suspend fun sendPasswordResetEmail(email: String) {
        if (simulateTooManyRequestsOnNextSend) {
            simulateTooManyRequestsOnNextSend = false
            throw IllegalStateException("TOO_MANY_ATTEMPTS_TRY_LATER")
        }
        val clean = email.trim().lowercase()
        passwordResetEmailsSentTo.add(clean)
        if (!accountsByEmail.containsKey(clean)) {
            throw FirebaseAuthInvalidUserException("ERROR_USER_NOT_FOUND", "User not found")
        }
    }

    val deletedUids = mutableListOf<String>()

    override suspend fun reauthenticateWithPassword(email: String, password: String) {
        val clean = email.trim().lowercase()
        val acct = activeAccount ?: throw IllegalStateException("No active Firebase user")
        if (!acct.email.equals(clean, ignoreCase = true) || acct.password != password) {
            throw FirebaseAuthInvalidCredentialsException("ERROR_WRONG_PASSWORD", "The password is invalid.")
        }
    }

    override suspend fun deleteCurrentUser() {
        val acct = activeAccount ?: throw IllegalStateException("No active Firebase user")
        deletedUids.add(acct.uid)
        accountsByEmail.remove(acct.email)
        activeAccount = null
    }

    override suspend fun signOut() {
        activeAccount = null
    }
}

class FakeUserProfileFirestoreRepository : UserProfileFirestoreRepository(null) {
    private val profiles = mutableMapOf<String, UserProfileDocument>()

    override suspend fun getUserProfile(uid: String): UserProfileDocument? = profiles[uid]

    override suspend fun ensureUserProfile(
        uid: String,
        fullName: String,
        email: String,
        preferredCurrency: String,
        preferredMeasurementUnit: String,
        countryIso: String,
        countryFlag: String,
        countryDialCode: String,
        phoneNumber: String
    ): Result<UserProfileDocument> {
        val doc = UserProfileDocument(
            userId = uid,
            fullName = fullName,
            email = email,
            countryIso = countryIso,
            countryFlag = countryFlag,
            countryDialCode = countryDialCode,
            phoneNumber = phoneNumber,
            preferredCurrency = preferredCurrency,
            preferredMeasurementUnit = preferredMeasurementUnit
        )
        profiles[uid] = doc
        return Result.success(doc)
    }

    override suspend fun ensureProfileOnGoogleSignIn(
        uid: String,
        fullName: String,
        email: String,
        preferredCurrency: String,
        preferredMeasurementUnit: String,
        countryIso: String,
        countryFlag: String,
        countryDialCode: String,
        phoneNumber: String
    ): Result<UserProfileDocument> = ensureUserProfile(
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

    val deletedCloudUids = mutableListOf<String>()
    var failNextCloudDelete = false

    override suspend fun deleteAllUserCloudData(uid: String): Result<Unit> {
        if (failNextCloudDelete) {
            failNextCloudDelete = false
            return Result.failure(IllegalStateException("Network unavailable"))
        }
        deletedCloudUids.add(uid)
        profiles.remove(uid)
        return Result.success(Unit)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EmailVerificationAndForgotPasswordTest {

    private lateinit var context: Context
    private lateinit var db1: BuildLedgerDatabase
    private lateinit var db2: BuildLedgerDatabase
    private lateinit var fakeCloud: FakeFirestoreRemoteUserStore
    private lateinit var syncEngine1: FirestoreCloudSyncEngine
    private lateinit var syncEngine2: FirestoreCloudSyncEngine
    private lateinit var fakeAuthClient: FakeFirebaseAuthClient
    private lateinit var fakeProfiles: FakeUserProfileFirestoreRepository
    private lateinit var themePrefs: ThemePreferencesRepository
    private lateinit var authRepository: AuthRepository
    private var currentClockMillis: Long = 1_710_000_000_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("buildledger_cloud_sync_meta", Context.MODE_PRIVATE)
            .edit().clear().commit()

        db1 = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db2 = Room.inMemoryDatabaseBuilder(context, BuildLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        fakeCloud = FakeFirestoreRemoteUserStore()
        val notifSettings = NotificationSettingsRepository(context)
        syncEngine1 = FirestoreCloudSyncEngine(context, db1, notifSettings, fakeCloud)
        syncEngine2 = FirestoreCloudSyncEngine(context, db2, notifSettings, fakeCloud)

        fakeAuthClient = FakeFirebaseAuthClient()
        fakeProfiles = FakeUserProfileFirestoreRepository()
        themePrefs = ThemePreferencesRepository(context)
        currentClockMillis = 1_710_000_000_000L

        authRepository = AuthRepository(
            appContext = context,
            localUserDao = db1.localUserDao(),
            preferences = themePrefs,
            firestoreProfiles = fakeProfiles,
            syncEngine = syncEngine1,
            firebaseAuthClient = fakeAuthClient,
            clockMillis = { currentClockMillis }
        )
    }

    @After
    fun tearDown() {
        db1.close()
        db2.close()
    }

    @Test
    fun `1_registration_sends_verification_email_restricts_unverified_user_and_grants_access_once_verified`() = runBlocking {
        // 1. Register a new Email/Password user
        val registerResult = authRepository.registerLocalAccount(
            fullName = "Vikram Patel",
            email = "vikram.patel@buildledger.com",
            country = CountryCodeCatalog.defaultCountry,
            phoneNumber = "9876543210",
            password = "InitialPass#123"
        )

        // Verify sendEmailVerification() was invoked and user is restricted in VerificationRequired state
        assertTrue("Expected VerificationRequired after registration, got $registerResult", registerResult is AuthResult.VerificationRequired)
        val verificationReq = registerResult as AuthResult.VerificationRequired
        assertEquals("vikram.patel@buildledger.com", verificationReq.email)
        assertTrue(verificationReq.uid.startsWith("firebase_uid_"))
        assertEquals(1, fakeAuthClient.verificationEmailsSentCount)
        assertEquals(listOf("vikram.patel@buildledger.com"), fakeAuthClient.verificationEmailsSentTo)

        // Unverified user must NOT have an active session yet
        assertNull("Unverified user must be restricted from app session", authRepository.session.value)
        assertEquals("vikram.patel@buildledger.com", authRepository.pendingVerificationEmail.value)

        // 2. User taps "I've Verified – Continue" BEFORE clicking the email link -> still restricted
        val prematureCheck = authRepository.checkEmailVerificationAndContinue()
        assertTrue(prematureCheck is AuthResult.VerificationRequired)
        assertNull(authRepository.session.value)

        // 3. Attempting to log in again while still unverified also restricts access with friendly message
        val unverifiedLogin = authRepository.loginLocalAccount(
            email = "vikram.patel@buildledger.com",
            password = "InitialPass#123"
        )
        assertTrue(unverifiedLogin is AuthResult.VerificationRequired)
        assertNull(authRepository.session.value)

        // 4. User clicks the verification link in their email inbox -> Firebase sets isEmailVerified = true
        fakeAuthClient.markEmailVerifiedInCloud("vikram.patel@buildledger.com")

        // 5. User taps "I've Verified – Continue" -> reloadCurrentUser() sees isEmailVerified == true and grants access
        val verifiedCheck = authRepository.checkEmailVerificationAndContinue()
        assertTrue("Expected AuthResult.Success once email is verified, got $verifiedCheck", verifiedCheck is AuthResult.Success)
        val session = (verifiedCheck as AuthResult.Success).session
        assertEquals(verificationReq.uid, session.uid)
        assertEquals("vikram.patel@buildledger.com", session.email)
        assertEquals("Vikram Patel", session.fullName)
        assertFalse(session.isGoogleAccount)
        assertNotNull(authRepository.session.value)
        assertNull(authRepository.pendingVerificationEmail.value)
    }

    @Test
    fun `2_resend_verification_email_enforces_cooldown_and_handles_firebase_rate_limit_errors`() = runBlocking {
        authRepository.registerLocalAccount(
            fullName = "Neha Kapoor",
            email = "neha.kapoor@buildledger.com",
            country = CountryCodeCatalog.defaultCountry,
            phoneNumber = "9812345678",
            password = "SecurePass#2026"
        )
        assertEquals(1, fakeAuthClient.verificationEmailsSentCount)

        // Immediate resend within 30s cooldown must be rejected with countdown message
        currentClockMillis += 10_000L // 10 seconds later
        val blockedResend = authRepository.resendVerificationEmail()
        assertTrue(blockedResend.isFailure)
        assertTrue(
            "Expected cooldown message, got: ${blockedResend.exceptionOrNull()?.message}",
            blockedResend.exceptionOrNull()?.message?.contains("Please wait") == true
        )
        assertEquals(1, fakeAuthClient.verificationEmailsSentCount)

        // Advance clock past 30s cooldown -> resend succeeds
        currentClockMillis += 25_000L // 35 seconds total
        val allowedResend = authRepository.resendVerificationEmail()
        assertTrue("Expected resend to succeed after cooldown: ${allowedResend.exceptionOrNull()?.message}", allowedResend.isSuccess)
        assertEquals(2, fakeAuthClient.verificationEmailsSentCount)

        // Advance clock again and simulate Firebase TOO_MANY_ATTEMPTS_TRY_LATER error
        currentClockMillis += 35_000L
        fakeAuthClient.simulateTooManyRequestsOnNextSend = true
        val rateLimitedResend = authRepository.resendVerificationEmail()
        assertTrue(rateLimitedResend.isFailure)
        assertTrue(
            "Expected friendly rate-limit message, got: ${rateLimitedResend.exceptionOrNull()?.message}",
            rateLimitedResend.exceptionOrNull()?.message?.contains("Too many requests") == true
        )
    }

    @Test
    fun `3_forgot_password_validates_email_prevents_repeated_submissions_resets_password_and_logs_in_with_new_password`() = runBlocking {
        // 1. Register and verify an account with OldPassword#111
        val reg = authRepository.registerLocalAccount(
            fullName = "Rohan Mehta",
            email = "rohan.mehta@buildledger.com",
            country = CountryCodeCatalog.defaultCountry,
            phoneNumber = "9898989898",
            password = "OldPassword#111"
        ) as AuthResult.VerificationRequired
        val originalUid = reg.uid
        fakeAuthClient.markEmailVerifiedInCloud("rohan.mehta@buildledger.com")
        assertTrue(authRepository.checkEmailVerificationAndContinue() is AuthResult.Success)

        // Sign out so user is on the Login screen
        authRepository.signOut(context)
        assertNull(authRepository.session.value)

        // 2. Validate blank and malformed email on Forgot Password
        val blankResult = authRepository.sendPasswordResetEmail("   ")
        assertTrue(blankResult.isFailure)
        assertEquals("Please enter your registered email address.", blankResult.exceptionOrNull()?.message)

        val invalidResult = authRepository.sendPasswordResetEmail("not-an-email")
        assertTrue(invalidResult.isFailure)
        assertEquals("Please enter a valid email address.", invalidResult.exceptionOrNull()?.message)

        // 3. Submit valid registered email -> sends reset link and returns exact required confirmation text
        val resetResult = authRepository.sendPasswordResetEmail("rohan.mehta@buildledger.com")
        assertTrue(resetResult.isSuccess)
        assertEquals(
            "If an account exists for this email, a password reset link will be sent. Please check your inbox and spam folder.",
            resetResult.getOrNull()
        )
        assertEquals(listOf("rohan.mehta@buildledger.com"), fakeAuthClient.passwordResetEmailsSentTo)

        // 4. Prevent repeated rapid submissions for the same email
        currentClockMillis += 5_000L
        val duplicateSubmit = authRepository.sendPasswordResetEmail("rohan.mehta@buildledger.com")
        assertTrue(duplicateSubmit.isFailure)
        assertTrue(
            duplicateSubmit.exceptionOrNull()?.message?.contains("Please wait") == true
        )
        assertEquals(1, fakeAuthClient.passwordResetEmailsSentTo.size)

        // 5. User completes password reset via Firebase link and sets NewPassword#222
        fakeAuthClient.completePasswordResetLinkInCloud("rohan.mehta@buildledger.com", "NewPassword#222")

        // Old password must no longer work
        val oldPassLogin = authRepository.loginLocalAccount("rohan.mehta@buildledger.com", "OldPassword#111")
        assertTrue(oldPassLogin is AuthResult.Error)

        // 6. Login with the NEW password succeeds and preserves the exact same Firebase UID
        val newPassLogin = authRepository.loginLocalAccount("rohan.mehta@buildledger.com", "NewPassword#222")
        assertTrue("Expected login with new password to succeed, got $newPassLogin", newPassLogin is AuthResult.Success)
        val loggedInSession = (newPassLogin as AuthResult.Success).session
        assertEquals("Firebase UID must not change after password reset", originalUid, loggedInSession.uid)
        assertEquals("rohan.mehta@buildledger.com", loggedInSession.email)
    }

    @Test
    fun `4_google_sign_in_existing_accounts_and_cross_device_firestore_sync_work_seamlessly`() = runBlocking {
        // 1. Verify Google Sign-In user is never blocked by Email Verification on session restoration
        fakeAuthClient.seedGoogleUser(
            uid = "google_uid_9001",
            email = "builder.google@gmail.com",
            displayName = "Google Builder"
        )
        authRepository.restoreSession()
        val googleSession = authRepository.session.value
        assertNotNull("Google Sign-In user must have immediate session access", googleSession)
        assertEquals("google_uid_9001", googleSession?.uid)
        assertTrue(googleSession?.isGoogleAccount == true)
        assertNull(authRepository.pendingVerificationEmail.value)

        // 2. Verify existing legacy local account upgrades seamlessly without losing data
        authRepository.signOut(context)
        val (legacyHash, legacySalt) = PasswordHasher.hashPassword("LegacyPass#777")
        db1.localUserDao().upsertUser(
            LocalUserEntity(
                id = "usr_legacy_deterministic_01",
                fullName = "Existing Legacy Builder",
                email = "legacy.builder@buildledger.com",
                countryIso = "IN",
                countryFlag = "🇮🇳",
                countryDialCode = "+91",
                phoneNumber = "9811112222",
                passwordHash = legacyHash,
                passwordSalt = legacySalt
            )
        )
        val legacyUpgradeLogin = authRepository.loginLocalAccount(
            email = "legacy.builder@buildledger.com",
            password = "LegacyPass#777"
        )
        assertTrue("Pre-existing local account must upgrade and sign in cleanly, got $legacyUpgradeLogin", legacyUpgradeLogin is AuthResult.Success)

        // 3. Verify verified Email/Password account syncs projects across devices via Firestore
        authRepository.signOut(context)
        fakeAuthClient.seedExistingEmailUser(
            uid = "verified_email_uid_555",
            email = "architect.sync@buildledger.com",
            password = "SyncPassword#999",
            displayName = "Architect Sync",
            isEmailVerified = true
        )
        val verifiedLogin = authRepository.loginLocalAccount(
            email = "architect.sync@buildledger.com",
            password = "SyncPassword#999"
        )
        assertTrue(verifiedLogin is AuthResult.Success)
        val uid = (verifiedLogin as AuthResult.Success).session.uid
        assertEquals("verified_email_uid_555", uid)

        val repo1 = OfflineFirstConstructionRepository(db1, syncEngine1)
        val repo2 = OfflineFirstConstructionRepository(db2, syncEngine2)

        repo1.saveProject(
            ProjectEntity(
                syncId = "proj_verified_sync_01",
                name = "Verified Cloud Skyline",
                projectType = "Commercial",
                address = "42 Skyline Blvd",
                clientName = "Skyline Developers",
                contactNumber = "+919900112233",
                startDateMillis = 1_710_000_000_000L,
                expectedCompletionDateMillis = 1_750_000_000_000L,
                estimatedBudget = 850_000.0,
                currencyCode = "INR"
            )
        )
        assertTrue(syncEngine1.syncAll().isSuccess)

        // Second device logs in with the same verified Firebase UID and pulls from Firestore
        syncEngine2.setAuthenticatedUser(uid, isGoogleAccount = false)
        assertTrue(syncEngine2.syncAll().isSuccess)

        val device2Projects = db2.projectDao().getAllProjectsOnce()
        assertEquals(1, device2Projects.size)
        assertEquals("proj_verified_sync_01", device2Projects.first().syncId)
        assertEquals("Verified Cloud Skyline", device2Projects.first().name)
        assertEquals(SyncStatus.SYNCED, device2Projects.first().syncStatus)
    }

    private fun waitUntil(timeoutMs: Long = 15_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            Thread.sleep(25)
        }
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `5_auth_viewmodel_drives_forgot_password_and_email_verification_state_transitions`() {
        val mainDispatcher = UnconfinedTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
        try {
            val viewModel = AuthViewModel(authRepository, cooldownTickMillis = 0L)

            // 1. Open Forgot Password from Login screen
            viewModel.updateEmail("builder.reset@buildledger.com")
            viewModel.openForgotPassword()
            assertEquals(AuthScreenDestination.FORGOT_PASSWORD, viewModel.uiState.value.destination)
            assertEquals("builder.reset@buildledger.com", viewModel.uiState.value.forgotPasswordEmail)

            // Submit Forgot Password and wait for coroutine completion
            viewModel.submitForgotPassword()
            waitUntil { viewModel.uiState.value.forgotPasswordSuccessMessage != null || viewModel.uiState.value.errorMessage != null }
            assertEquals(
                "Error was: ${viewModel.uiState.value.errorMessage}",
                "If an account exists for this email, a password reset link will be sent. Please check your inbox and spam folder.",
                viewModel.uiState.value.forgotPasswordSuccessMessage
            )

            // Tap Back to Login
            viewModel.backToLogin()
            waitUntil { viewModel.uiState.value.destination == AuthScreenDestination.CREDENTIALS }
            assertEquals(AuthScreenDestination.CREDENTIALS, viewModel.uiState.value.destination)

            // 2. Register a new account via ViewModel -> transitions to VERIFY_EMAIL
            viewModel.setMode(AuthMode.REGISTER)
            viewModel.updateFullName("Arjun Sharma")
            viewModel.updatePhoneNumber("9876543210")
            viewModel.updateEmail("arjun.sharma@buildledger.com")
            viewModel.updatePassword("BuilderPass#123")
            viewModel.updateConfirmPassword("BuilderPass#123")
            viewModel.submitCredentials()

            waitUntil {
                viewModel.uiState.value.destination == AuthScreenDestination.VERIFY_EMAIL ||
                    viewModel.uiState.value.errorMessage != null
            }
            assertEquals(
                "Expected VERIFY_EMAIL (error=${viewModel.uiState.value.errorMessage}, loading=${viewModel.uiState.value.isLoading})",
                AuthScreenDestination.VERIFY_EMAIL,
                viewModel.uiState.value.destination
            )
            assertEquals("arjun.sharma@buildledger.com", viewModel.uiState.value.verificationEmail)
            assertNull(authRepository.session.value)

            // 3. Mark verified in cloud and tap "I've Verified – Continue"
            fakeAuthClient.markEmailVerifiedInCloud("arjun.sharma@buildledger.com")
            viewModel.checkEmailVerifiedAndContinue()
            waitUntil { authRepository.session.value != null || viewModel.uiState.value.errorMessage != null }
            assertNotNull("Expected active session (error=${viewModel.uiState.value.errorMessage})", authRepository.session.value)
            assertEquals("arjun.sharma@buildledger.com", authRepository.session.value?.email)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun `6_live_firebase_identity_toolkit_send_verification_email_and_password_reset_endpoints_succeed`() {
        val googleServicesFile = listOf(
            File("app/google-services.json"),
            File("../app/google-services.json")
        ).firstOrNull { it.exists() }
        assertNotNull("app/google-services.json must exist", googleServicesFile)

        val rootJson = JSONObject(googleServicesFile!!.readText(Charsets.UTF_8))
        val projectId = rootJson.getJSONObject("project_info").getString("project_id")
        val clientObj = rootJson.getJSONArray("client").getJSONObject(0)
        val apiKey = clientObj.getJSONArray("api_key").getJSONObject(0).getString("current_key")
        assertEquals("gen-lang-client-0711632078", projectId)

        val uniqueSuffix = System.currentTimeMillis()
        val testEmail = "buildledger.verify.$uniqueSuffix@example.com"
        val testPassword = "VerifyPass#${uniqueSuffix.toString().takeLast(6)}"

        // 1. Register a live account in Firebase Auth
        val signUpUrl = "https://identitytoolkit.googleapis.com/v1/accounts:signUp?key=$apiKey"
        val signUpPayload = JSONObject().apply {
            put("email", testEmail)
            put("password", testPassword)
            put("returnSecureToken", true)
        }
        val (signUpCode, signUpBody) = postJson(signUpUrl, signUpPayload.toString())
        assertEquals("Live Firebase signUp failed: $signUpBody", 200, signUpCode)
        val signUpJson = JSONObject(signUpBody)
        val idToken = signUpJson.getString("idToken")
        val uid = signUpJson.getString("localId")
        assertTrue(uid.isNotBlank())

        // 2. Trigger live Firebase VERIFY_EMAIL (`sendOobCode` with requestType = VERIFY_EMAIL, used by sendEmailVerification())
        val sendOobUrl = "https://identitytoolkit.googleapis.com/v1/accounts:sendOobCode?key=$apiKey"
        val verifyPayload = JSONObject().apply {
            put("requestType", "VERIFY_EMAIL")
            put("idToken", idToken)
        }
        val (verifyCode, verifyBody) = postJson(sendOobUrl, verifyPayload.toString())
        assertEquals("Live Firebase sendEmailVerification (VERIFY_EMAIL) failed: $verifyBody", 200, verifyCode)
        val verifyJson = JSONObject(verifyBody)
        assertEquals(testEmail, verifyJson.optString("email"))
        println("LIVE_FIREBASE_AUTH_TEST: VERIFY_EMAIL dispatched for $testEmail (UID=$uid)")

        // 3. Check user's emailVerified flag via live `accounts:lookup` (used by FirebaseUser.reload())
        val lookupUrl = "https://identitytoolkit.googleapis.com/v1/accounts:lookup?key=$apiKey"
        val lookupPayload = JSONObject().apply {
            put("idToken", idToken)
        }
        val (lookupCode, lookupBody) = postJson(lookupUrl, lookupPayload.toString())
        assertEquals("Live Firebase accounts:lookup failed: $lookupBody", 200, lookupCode)
        val userObj = JSONObject(lookupBody).getJSONArray("users").getJSONObject(0)
        assertEquals(uid, userObj.getString("localId"))
        assertFalse("Newly registered live account should initially have emailVerified=false", userObj.optBoolean("emailVerified", false))
        println("LIVE_FIREBASE_AUTH_TEST: accounts:lookup confirmed emailVerified=${userObj.optBoolean("emailVerified", false)} for UID=$uid")

        // 4. Trigger live Firebase PASSWORD_RESET (`sendOobCode` with requestType = PASSWORD_RESET, used by FirebaseAuth.getInstance().sendPasswordResetEmail(email))
        val resetPayload = JSONObject().apply {
            put("requestType", "PASSWORD_RESET")
            put("email", testEmail)
        }
        val (resetCode, resetBody) = postJson(sendOobUrl, resetPayload.toString())
        assertEquals("Live Firebase sendPasswordResetEmail (PASSWORD_RESET) failed: $resetBody", 200, resetCode)
        val resetJson = JSONObject(resetBody)
        assertEquals(testEmail, resetJson.optString("email"))
        println("LIVE_FIREBASE_AUTH_TEST: PASSWORD_RESET dispatched for $testEmail")
    }

    private fun postJson(urlStr: String, jsonBody: String): Pair<Int, String> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        conn.outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        return code to text
    }

    @Test
    fun deleteAccountRejectsWrongPasswordWithoutDeletingCloudOrAuthData() = runBlocking {
        fakeAuthClient.seedExistingEmailUser(
            uid = "uid_del_wrong_pw",
            email = "builder.delete@example.com",
            password = "CorrectPassword123",
            displayName = "Builder Delete",
            isEmailVerified = true
        )
        val login = authRepository.loginLocalAccount("builder.delete@example.com", "CorrectPassword123")
        assertTrue(login is AuthResult.Success)

        val result = authRepository.deleteAccount("WrongPassword!")
        assertTrue(result.isFailure)
        assertTrue(fakeProfiles.deletedCloudUids.isEmpty())
        assertTrue(fakeAuthClient.deletedUids.isEmpty())
        assertNotNull(authRepository.session.value)
        assertNotNull(db1.localUserDao().getById("uid_del_wrong_pw"))
    }

    @Test
    fun deleteAccountErasesCloudDataAuthUserAndLocalSessionWhenPasswordMatches() = runBlocking {
        fakeAuthClient.seedExistingEmailUser(
            uid = "uid_del_ok",
            email = "builder.erase@example.com",
            password = "DeleteMe123!",
            displayName = "Builder Erase",
            isEmailVerified = true
        )
        val login = authRepository.loginLocalAccount("builder.erase@example.com", "DeleteMe123!")
        assertTrue(login is AuthResult.Success)
        assertNotNull(db1.localUserDao().getById("uid_del_ok"))

        val result = authRepository.deleteAccount("DeleteMe123!")
        assertTrue("Expected account deletion to succeed: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(listOf("uid_del_ok"), fakeProfiles.deletedCloudUids)
        assertEquals(listOf("uid_del_ok"), fakeAuthClient.deletedUids)
        assertEquals(null, authRepository.session.value)
        assertEquals(null, fakeAuthClient.currentUser())
        assertEquals(null, db1.localUserDao().getById("uid_del_ok"))
    }
}
