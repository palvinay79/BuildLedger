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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AuthMode {
    LOGIN,
    REGISTER
}

data class AuthUiState(
    val mode: AuthMode = AuthMode.LOGIN,
    val fullName: String = "",
    val email: String = "",
    val selectedCountry: CountryCodeOption = CountryCodeCatalog.defaultCountry,
    val phoneNumber: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val isLoading: Boolean = false,
    val isGoogleLoading: Boolean = false,
    val errorMessage: String? = null
)

class AuthViewModel(
    private val authRepository: AuthRepository
) : ViewModel() {

    val session: StateFlow<AuthSession?> = authRepository.session
    val isCheckingSession: StateFlow<Boolean> = authRepository.isCheckingSession

    private val _uiState = MutableStateFlow(AuthUiState())
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private var silentSignInJob: Job? = null

    fun setMode(mode: AuthMode) {
        _uiState.update { it.copy(mode = mode, errorMessage = null) }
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

    fun attemptSilentSignIn(activityContext: Context) {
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
                    it.copy(isGoogleLoading = false, errorMessage = null)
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
                        password = "",
                        confirmPassword = "",
                        errorMessage = null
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
