package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class AdConsentUiState(
    val canRequestAds: Boolean = false,
    val isPrivacyOptionsRequired: Boolean = false,
    val isSdkInitialized: Boolean = false,
    val isConsentCheckCompleted: Boolean = false,
    val lastError: String? = null
)

data class ConsentCheckResult(
    val canRequestAds: Boolean,
    val isPrivacyOptionsRequired: Boolean,
    val errorMessage: String? = null
)

interface AdsConsentGateway {
    fun currentCanRequestAds(): Boolean
    fun currentPrivacyOptionsRequired(): Boolean
    fun gatherConsent(activity: Activity, onComplete: (ConsentCheckResult) -> Unit)
    fun showPrivacyOptionsForm(activity: Activity, onDismissed: (ConsentCheckResult) -> Unit)
    fun initializeMobileAds(onInitialized: () -> Unit)
}

private class GoogleUmpConsentGateway(
    private val appContext: Context
) : AdsConsentGateway {

    private fun consentInfoOrNull(): ConsentInformation? = runCatching {
        UserMessagingPlatform.getConsentInformation(appContext)
    }.onFailure { err ->
        Log.w(TAG, "UMP ConsentInformation unavailable: ${err.message}")
    }.getOrNull()

    override fun currentCanRequestAds(): Boolean =
        runCatching { consentInfoOrNull()?.canRequestAds() == true }.getOrDefault(false)

    override fun currentPrivacyOptionsRequired(): Boolean = runCatching {
        consentInfoOrNull()?.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }.getOrDefault(false)

    override fun gatherConsent(activity: Activity, onComplete: (ConsentCheckResult) -> Unit) {
        val consentInfo = consentInfoOrNull()
        if (consentInfo == null) {
            onComplete(
                ConsentCheckResult(
                    canRequestAds = false,
                    isPrivacyOptionsRequired = false,
                    errorMessage = "Consent service unavailable"
                )
            )
            return
        }

        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false)
            .build()

        runCatching {
            consentInfo.requestConsentInfoUpdate(
                activity,
                params,
                {
                    runCatching {
                        UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                            if (formError != null) {
                                Log.w(TAG, "UMP consent form error (${formError.errorCode}): ${formError.message}")
                            }
                            onComplete(
                                ConsentCheckResult(
                                    canRequestAds = consentInfo.canRequestAds(),
                                    isPrivacyOptionsRequired = consentInfo.privacyOptionsRequirementStatus ==
                                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
                                    errorMessage = formError?.message
                                )
                            )
                        }
                    }.onFailure { err ->
                        Log.w(TAG, "UMP loadAndShowConsentFormIfRequired failed: ${err.message}")
                        onComplete(
                            ConsentCheckResult(
                                canRequestAds = consentInfo.canRequestAds(),
                                isPrivacyOptionsRequired = consentInfo.privacyOptionsRequirementStatus ==
                                    ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
                                errorMessage = err.message
                            )
                        )
                    }
                },
                { requestError ->
                    Log.w(TAG, "UMP requestConsentInfoUpdate failed (${requestError.errorCode}): ${requestError.message}")
                    onComplete(
                        ConsentCheckResult(
                            canRequestAds = consentInfo.canRequestAds(),
                            isPrivacyOptionsRequired = consentInfo.privacyOptionsRequirementStatus ==
                                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
                            errorMessage = requestError.message
                        )
                    )
                }
            )
        }.onFailure { err ->
            Log.w(TAG, "UMP consent update threw exception: ${err.message}")
            onComplete(
                ConsentCheckResult(
                    canRequestAds = false,
                    isPrivacyOptionsRequired = false,
                    errorMessage = err.message
                )
            )
        }
    }

    override fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (ConsentCheckResult) -> Unit
    ) {
        val consentInfo = consentInfoOrNull()
        if (consentInfo == null) {
            onDismissed(
                ConsentCheckResult(
                    canRequestAds = false,
                    isPrivacyOptionsRequired = false,
                    errorMessage = "Privacy options are currently unavailable"
                )
            )
            return
        }

        runCatching {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                onDismissed(
                    ConsentCheckResult(
                        canRequestAds = consentInfo.canRequestAds(),
                        isPrivacyOptionsRequired = consentInfo.privacyOptionsRequirementStatus ==
                            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
                        errorMessage = formError?.message
                    )
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "UMP showPrivacyOptionsForm failed: ${err.message}")
            onDismissed(
                ConsentCheckResult(
                    canRequestAds = consentInfo.canRequestAds(),
                    isPrivacyOptionsRequired = consentInfo.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
                    errorMessage = err.message
                )
            )
        }
    }

    override fun initializeMobileAds(onInitialized: () -> Unit) {
        runCatching {
            MobileAds.initialize(appContext) {
                onInitialized()
            }
        }.onFailure { err ->
            Log.w(TAG, "MobileAds.initialize failed: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "AdsConsentManager"
    }
}

/**
 * Coordinates Google User Messaging Platform (UMP) consent gathering and asynchronous,
 * single-shot Mobile Ads SDK initialization so ads never block app launch or Firebase sync.
 */
class AdsConsentManager(
    appContext: Context,
    private val gateway: AdsConsentGateway = GoogleUmpConsentGateway(appContext.applicationContext),
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val isMobileAdsInitStarted = AtomicBoolean(false)
    private val isConsentGatherStarted = AtomicBoolean(false)

    private val _state = MutableStateFlow(
        AdConsentUiState(
            canRequestAds = gateway.currentCanRequestAds(),
            isPrivacyOptionsRequired = gateway.currentPrivacyOptionsRequired()
        )
    )
    val state: StateFlow<AdConsentUiState> = _state.asStateFlow()

    /**
     * Runs Google UMP consent check and initializes Mobile Ads SDK off the main thread once
     * consent allows ad requests. Safe to call on activity startup; guarded against duplicate calls.
     */
    fun gatherConsentAndInitialize(activity: Activity) {
        if (gateway.currentCanRequestAds()) {
            initializeSdkOnceAsync()
        }

        if (!isConsentGatherStarted.compareAndSet(false, true)) {
            return
        }

        gateway.gatherConsent(activity) { result ->
            _state.update { current ->
                current.copy(
                    canRequestAds = result.canRequestAds,
                    isPrivacyOptionsRequired = result.isPrivacyOptionsRequired,
                    isConsentCheckCompleted = true,
                    lastError = result.errorMessage
                )
            }
            if (result.canRequestAds) {
                initializeSdkOnceAsync()
            }
        }
    }

    /**
     * Opens the UMP privacy options form so users in regulated regions (EEA, UK, CH, US states)
     * can review or update their ad consent preferences at any time from Settings.
     */
    fun showPrivacyOptionsForm(
        activity: Activity,
        onCompleted: (errorMessage: String?) -> Unit = {}
    ) {
        gateway.showPrivacyOptionsForm(activity) { result ->
            _state.update { current ->
                current.copy(
                    canRequestAds = result.canRequestAds,
                    isPrivacyOptionsRequired = result.isPrivacyOptionsRequired,
                    isConsentCheckCompleted = true,
                    lastError = result.errorMessage
                )
            }
            if (result.canRequestAds) {
                initializeSdkOnceAsync()
            }
            onCompleted(result.errorMessage)
        }
    }

    private fun initializeSdkOnceAsync() {
        if (!isMobileAdsInitStarted.compareAndSet(false, true)) {
            return
        }
        scope.launch {
            gateway.initializeMobileAds {
                _state.update { it.copy(isSdkInitialized = true) }
            }
        }
    }
}
