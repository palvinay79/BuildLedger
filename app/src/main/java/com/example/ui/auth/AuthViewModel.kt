package com.example.ui.auth

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.auth.AuthRepository
import com.example.data.auth.AuthResult
import com.example.data.auth.AuthSession
import com.example.data.auth.CountryCodeCatalog
import com.example.data.auth.CountryCodeOption
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    LOGIN,
    REGISTER
}

enum class AuthScreenDestination {
    CREDENTIALS,
    VERIFY_EMAIL,
    FORGOT_PASSWORD
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val destination: AuthScreenDestination = AuthScreenDestination.CREDENTIALS,
    val fullName: String = "",
    val email: String = "",
    val selectedCountry: CountryCodeOption = CountryCodeCatalog.defaultCountry,
    val phoneNumber: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val verificationEmail: String = "",
    val verificationInfoMessage: String? = null,
    val isResendingVerification: Boolean = false,
    val resendCooldownSeconds: Int = 0,
    val forgotPasswordEmail: String = "",
    val forgotPasswordSuccessMessage: String? = null,
    val isSendingPasswordReset: Boolean = false,
    val resetCooldownSeconds: Int = 0,
    val isLoading: Boolean = false,
    val isGoogleLoading: Boolean = false,
    val errorMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository,
    private val cooldownTickMillis: Long = 1000L
) : ViewModel() {

    val session: StateFlow<AuthSession?> = authRepository.session
    val isCheckingSession: StateFlow<Boolean> = authRepository.isCheckingSession

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var silentSignInJob: Job? = null
    private var resendCooldownJob: Job? = null
    private var resetCooldownJob: Job? = null

    init {
        viewModelScope.launch {
            authRepository.pendingVerificationEmail.collect { pendingEmail ->
                if (!pendingEmail.isNullOrBlank()) {
                    _uiState.update { current ->
                        current.copy(
                            destination = AuthScreenDestination.VERIFY_EMAIL,
                            verificationEmail = pendingEmail,
                            verificationInfoMessage = current.verificationInfoMessage
                                ?: "Please verify your email address ($pendingEmail) to continue."
                        )
                    }
                }
            }
        }
    }

    fun setMode(mode: AuthMode) {
        _uiState.update {
            it.copy(
                mode = mode,
                destination = AuthScreenDestination.CREDENTIALS,
                errorMessage = null,
                forgotPasswordSuccessMessage = null
            )
        }
    }

    fun updateFullName(value: String) {
        _uiState.update { it.copy(fullName = value, errorMessage = null) }
    }

    fun updateEmail(value: String) {
        _uiState.update { it.copy(email = value, errorMessage = null) }
    }

    fun selectCountry(country: CountryCodeOption) {
        _uiState.update { it.copy(selectedCountry = country, errorMessage = null) }
    }

    fun updatePhoneNumber(value: String) {
        _uiState.update { it.copy(phoneNumber = value, errorMessage = null) }
    }

    fun updatePassword(value: String) {
        _uiState.update { it.copy(password = value, errorMessage = null) }
    }

    fun updateConfirmPassword(value: String) {
        _uiState.update { it.copy(confirmPassword = value, errorMessage = null) }
    }

    fun openForgotPassword() {
        _uiState.update {
            it.copy(
                destination = AuthScreenDestination.FORGOT_PASSWORD,
                forgotPasswordEmail = it.email.trim(),
                forgotPasswordSuccessMessage = null,
                errorMessage = null
            )
        }
    }

    fun updateForgotPasswordEmail(value: String) {
        _uiState.update {
            it.copy(
                forgotPasswordEmail = value,
                errorMessage = null
            )
        }
    }

    fun submitForgotPassword() {
        val current = _uiState.value
        if (current.isSendingPasswordReset || current.isLoading || current.resetCooldownSeconds > 0) return
        val targetEmail = current.forgotPasswordEmail.trim()

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSendingPasswordReset = true,
                    errorMessage = null,
                    forgotPasswordSuccessMessage = null
                )
            }
            val result = authRepository.sendPasswordResetEmail(targetEmail)
            result.fold(
                onSuccess = { msg ->
                    _uiState.update {
                        it.copy(
                            isSendingPasswordReset = false,
                            forgotPasswordSuccessMessage = msg,
                            errorMessage = null
                        )
                    }
                    startResetCooldown(AuthRepository.PASSWORD_RESET_COOLDOWN_SECONDS.toInt())
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isSendingPasswordReset = false,
                            errorMessage = err.message ?: "Unable to send password reset email. Please try again."
                        )
                    }
                }
            )
        }
    }

    fun resendVerificationEmail() {
        val current = _uiState.value
        if (current.isResendingVerification || current.isLoading || current.resendCooldownSeconds > 0) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isResendingVerification = true,
                    errorMessage = null
                )
            }
            val result = authRepository.resendVerificationEmail()
            result.fold(
                onSuccess = { msg ->
                    _uiState.update {
                        it.copy(
                            isResendingVerification = false,
                            verificationInfoMessage = msg,
                            errorMessage = null
                        )
                    }
                    startResendCooldown(AuthRepository.VERIFICATION_RESEND_COOLDOWN_SECONDS.toInt())
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isResendingVerification = false,
                            errorMessage = err.message ?: "Could not resend verification email."
                        )
                    }
                }
            )
        }
    }

    fun checkEmailVerifiedAndContinue() {
        val current = _uiState.value
        if (current.isLoading || current.isResendingVerification) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            when (val result = authRepository.checkEmailVerificationAndContinue()) {
                is AuthResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        destination = AuthScreenDestination.CREDENTIALS,
                        verificationInfoMessage = null,
                        errorMessage = null
                    )
                }
                is AuthResult.VerificationRequired -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        destination = AuthScreenDestination.VERIFY_EMAIL,
                        verificationEmail = result.email,
                        errorMessage = result.message
                    )
                }
                AuthResult.Cancelled -> _uiState.update {
                    it.copy(isLoading = false)
                }
                is AuthResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = result.message)
                }
            }
        }
    }

    fun backToLogin() {
        resendCooldownJob?.cancel()
        resendCooldownJob = null
        resetCooldownJob?.cancel()
        resetCooldownJob = null
        viewModelScope.launch {
            if (_uiState.value.destination == AuthScreenDestination.VERIFY_EMAIL) {
                authRepository.cancelPendingEmailVerification()
            }
            _uiState.update {
                it.copy(
                    mode = AuthMode.LOGIN,
                    destination = AuthScreenDestination.CREDENTIALS,
                    password = "",
                    confirmPassword = "",
                    isLoading = false,
                    isResendingVerification = false,
                    isSendingPasswordReset = false,
                    resendCooldownSeconds = 0,
                    resetCooldownSeconds = 0,
                    verificationInfoMessage = null,
                    forgotPasswordSuccessMessage = null,
                    errorMessage = null
                )
            }
        }
    }

    private fun startResendCooldown(seconds: Int) {
        resendCooldownJob?.cancel()
        if (cooldownTickMillis <= 0L) {
            _uiState.update { it.copy(resendCooldownSeconds = 0) }
            return
        }
        resendCooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(resendCooldownSeconds = remaining) }
                delay(cooldownTickMillis)
            }
            _uiState.update { it.copy(resendCooldownSeconds = 0) }
        }
    }

    private fun startResetCooldown(seconds: Int) {
        resetCooldownJob?.cancel()
        if (cooldownTickMillis <= 0L) {
            _uiState.update { it.copy(resetCooldownSeconds = 0) }
            return
        }
        resetCooldownJob = viewModelScope.launch {
            for (remaining in seconds downTo 1) {
                _uiState.update { it.copy(resetCooldownSeconds = remaining) }
                delay(cooldownTickMillis)
            }
            _uiState.update { it.copy(resetCooldownSeconds = 0) }
        }
    }

    override fun onCleared() {
        silentSignInJob?.cancel()
        resendCooldownJob?.cancel()
        resetCooldownJob?.cancel()
        super.onCleared()
    }

    fun attemptSilentSignIn(activityContext: Context) {
        if (_uiState.value.destination != AuthScreenDestination.CREDENTIALS) return
        if (silentSignInJob?.isActive == true) return
        silentSignInJob = viewModelScope.launch {
            authRepository.attemptSilentGoogleSignIn(activityContext)
        }
    }

    fun signInWithGoogle(activityContext: Context) {
        if (_uiState.value.isGoogleLoading || _uiState.value.isLoading) return
        silentSignInJob?.cancel()
        silentSignInJob = null
        viewModelScope.launch {
            _uiState.update { it.copy(isGoogleLoading = true, errorMessage = null) }
            when (val result = authRepository.signInWithGoogle(activityContext)) {
                is AuthResult.Success -> _uiState.update {
                    it.copy(
                        isGoogleLoading = false,
                        destination = AuthScreenDestination.CREDENTIALS,
                        errorMessage = null
                    )
                }
                is AuthResult.VerificationRequired -> _uiState.update {
                    it.copy(
                        isGoogleLoading = false,
                        destination = AuthScreenDestination.VERIFY_EMAIL,
                        verificationEmail = result.email,
                        verificationInfoMessage = result.message,
                        errorMessage = null
                    )
                }
                AuthResult.Cancelled -> _uiState.update {
                    it.copy(
                        isGoogleLoading = false,
                        errorMessage = "Sign-in was cancelled. Please select a Google account or sign in with email."
                    )
                }
                is AuthResult.Error -> _uiState.update {
                    it.copy(isGoogleLoading = false, errorMessage = result.message)
                }
            }
        }
    }

    fun submitCredentials() {
        val current = _uiState.value
        if (current.isLoading || current.isGoogleLoading) return
        silentSignInJob?.cancel()
        silentSignInJob = null

        if (current.mode == AuthMode.REGISTER && current.password != current.confirmPassword) {
            _uiState.update { it.copy(errorMessage = "Passwords do not match.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val result = when (current.mode) {
                AuthMode.LOGIN -> authRepository.loginLocalAccount(
                    email = current.email,
                    password = current.password
                )
                AuthMode.REGISTER -> authRepository.registerLocalAccount(
                    fullName = current.fullName,
                    email = current.email,
                    country = current.selectedCountry,
                    phoneNumber = current.phoneNumber,
                    password = current.password
                )
            }
            when (result) {
                is AuthResult.Success -> _uiState.update {
                    it.copy(
                        isLoading = false,
                        destination = AuthScreenDestination.CREDENTIALS,
                        password = "",
                        confirmPassword = "",
                        errorMessage = null
                    )
                }
                is AuthResult.VerificationRequired -> {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            destination = AuthScreenDestination.VERIFY_EMAIL,
                            verificationEmail = result.email,
                            verificationInfoMessage = result.message,
                            password = "",
                            confirmPassword = "",
                            errorMessage = null
                        )
                    }
                    if (current.mode == AuthMode.REGISTER) {
                        startResendCooldown(AuthRepository.VERIFICATION_RESEND_COOLDOWN_SECONDS.toInt())
                    }
                }
                AuthResult.Cancelled -> _uiState.update {
                    it.copy(isLoading = false)
                }
                is AuthResult.Error -> _uiState.update {
                    it.copy(isLoading = false, errorMessage = result.message)
                }
            }
        }
    }

    companion object {
        fun factory(authRepository: AuthRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AuthViewModel(authRepository) as T
                }
            }
    }
}
