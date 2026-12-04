/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.registration.screens.aepentry

import org.signal.core.models.AccountEntropyPool
import org.signal.core.util.logging.Log
import org.signal.libsignal.net.RequestResult
import org.signal.network.api.RegistrationApiV2.RegisterAccountError
import org.signal.registration.RegistrationFlowEvent
import org.signal.registration.RegistrationRepository
import org.signal.registration.RegistrationRoute
import org.signal.registration.screens.util.navigateTo

/**
 * Reusable delegate that executes recovery-password registration derived from a user-supplied
 * [AccountEntropyPool], including automatic registration-lock retry, PIN-entry fallback, and
 * standard error mapping. Callers customize success and incorrect-recovery-password outcomes via
 * [OutcomeStrategy].
 */
internal class AepRecoveryPasswordRegistrar(
  private val repository: RegistrationRepository,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit,
  private val tag: String
) {

  interface OutcomeStrategy {
    fun onRegistered(inputState: EnterAepState, aep: AccountEntropyPool)

    fun onRecoveryPasswordIncorrect(
      inputState: EnterAepState,
      error: RegisterAccountError.RegistrationRecoveryPasswordIncorrect,
      stateEmitter: (EnterAepState) -> Unit
    )
  }

  suspend fun register(
    e164: String,
    inputState: EnterAepState,
    aep: AccountEntropyPool,
    stateEmitter: (EnterAepState) -> Unit,
    outcomeStrategy: OutcomeStrategy,
    provideRegistrationLock: Boolean = false
  ) {
    val masterKey = aep.deriveMasterKey()
    val recoveryPassword = masterKey.deriveRegistrationRecoveryPassword()
    val registrationLock = masterKey.deriveRegistrationLock().takeIf { provideRegistrationLock }

    when (val result = repository.registerAccountWithRecoveryPassword(e164, recoveryPassword, registrationLock, existingAccountEntropyPool = aep)) {
      is RequestResult.Success -> {
        Log.i(tag, "[Submit] Successfully registered using RRP from user-supplied AEP.")
        val (response, keyMaterial, aci) = result.result

        stateEmitter(inputState.copy(isRegistering = false))
        parentEventEmitter(RegistrationFlowEvent.Registered(aci, keyMaterial.accountEntropyPool, response.storageCapable, phoneNumberless = response.e164 == null))
        outcomeStrategy.onRegistered(inputState, aep)
      }
      is RequestResult.NonSuccess -> {
        when (val error = result.error) {
          is RegisterAccountError.RegistrationRecoveryPasswordIncorrect -> {
            outcomeStrategy.onRecoveryPasswordIncorrect(inputState, error, stateEmitter)
          }
          is RegisterAccountError.InvalidRequest -> {
            Log.w(tag, "[Submit] Invalid request. Message: ${error.message}")
            stateEmitter(
              inputState.copy(
                isRegistering = false,
                registrationError = RegistrationError.UnknownError
              )
            )
          }
          is RegisterAccountError.RegistrationLock -> {
            if (provideRegistrationLock) {
              Log.w(tag, "[Submit] Still registration locked after providing the reglock token derived from the AEP. Falling back to PIN entry.")
              stateEmitter(inputState.copy(isRegistering = false))
              parentEventEmitter.navigateTo(
                RegistrationRoute.PinEntryForRegistrationLock(
                  timeRemaining = error.data.timeRemaining,
                  svrCredentials = error.data.svr2Credentials
                )
              )
            } else {
              Log.w(tag, "[Submit] Registration locked. Retrying with the reglock token derived from the AEP.")
              register(e164, inputState, aep, stateEmitter, outcomeStrategy, provideRegistrationLock = true)
            }
          }
          is RegisterAccountError.RateLimited -> {
            Log.w(tag, "[Submit] Rate limited (retryAfter: ${error.retryAfter}).")
            stateEmitter(inputState.copy(isRegistering = false, registrationError = RegistrationError.RateLimited))
          }
          is RegisterAccountError.SessionNotFoundOrNotVerified -> {
            error("[Submit] Session not found or not verified. This should not happen with RRP-based registration.")
          }
          is RegisterAccountError.DeviceTransferPossible -> {
            error("[Submit] Device transfer possible. This should not happen with RRP-based registration.")
          }
          is RegisterAccountError.InvalidReceiptCredentialPresentation,
          is RegisterAccountError.TwoFactorRequired,
          RegisterAccountError.PostQuantumRatchetRequired -> {
            Log.w(tag, "[Submit] Unexpected registration error: $error")
            stateEmitter(
              inputState.copy(
                isRegistering = false,
                registrationError = RegistrationError.UnknownError
              )
            )
          }
        }
      }
      is RequestResult.RetryableNetworkError -> {
        Log.w(tag, "[Submit] Network error.", result.networkError)
        stateEmitter(inputState.copy(isRegistering = false, registrationError = RegistrationError.NetworkError))
      }
      is RequestResult.ApplicationError -> {
        Log.w(tag, "[Submit] Application error.", result.cause)
        stateEmitter(inputState.copy(isRegistering = false, registrationError = RegistrationError.UnknownError))
      }
    }
  }
}
