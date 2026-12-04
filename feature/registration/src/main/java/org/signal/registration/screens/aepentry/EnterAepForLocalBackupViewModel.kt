/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.registration.screens.aepentry

import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.signal.core.models.AccountEntropyPool
import org.signal.core.ui.compose.EventDrivenViewModel
import org.signal.core.ui.navigation.ResultEventBus
import org.signal.core.util.logging.Log
import org.signal.network.api.RegistrationApiV2.RegisterAccountError
import org.signal.registration.RegistrationFlowEvent
import org.signal.registration.RegistrationFlowState
import org.signal.registration.RegistrationRepository
import org.signal.registration.screens.util.navigateBack

/**
 * Recovery key entry for a local V2 backup restore.
 *
 * When [isPreRegistration] is true (pre-registration manual restore), submitting the key first verifies it can
 * decrypt the selected backup, then attempts recovery-password registration with it -- the restore itself only ever
 * runs against a registered account. If the server rejects the recovery password, the key is valid but the backup
 * belongs to a different account: the user is warned and can choose to restore it anyway, which defers the import
 * until after they verify their number over SMS.
 *
 * When [isPreRegistration] is false (already registered), the key is simply handed back to the restore screen.
 */
class EnterAepForLocalBackupViewModel(
  private val isPreRegistration: Boolean,
  private val backupUri: String?,
  private val repository: RegistrationRepository,
  private val parentState: StateFlow<RegistrationFlowState>,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit,
  private val resultBus: ResultEventBus,
  private val resultKey: String,
  isPasswordManagerAvailable: Boolean = false
) : EventDrivenViewModel<EnterAepEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(EnterAepForLocalBackupViewModel::class)
  }

  private val _state = MutableStateFlow(EnterAepState(isPasswordManagerAvailable = isPasswordManagerAvailable))
  val state: StateFlow<EnterAepState> = _state.asStateFlow()

  private val recoveryPasswordRegistrar = AepRecoveryPasswordRegistrar(
    repository = repository,
    parentEventEmitter = parentEventEmitter,
    tag = TAG
  )

  private val registrationOutcomeStrategy = object : AepRecoveryPasswordRegistrar.OutcomeStrategy {
    override fun onRegistered(inputState: EnterAepState, aep: AccountEntropyPool) {
      resultBus.sendResult(resultKey, EnterAepForLocalBackupResult.RestoreReady(inputState.recoveryKey.normalized))
      parentEventEmitter.navigateBack()
    }

    override fun onRecoveryPasswordIncorrect(
      inputState: EnterAepState,
      error: RegisterAccountError.RegistrationRecoveryPasswordIncorrect,
      stateEmitter: (EnterAepState) -> Unit
    ) {
      Log.w(TAG, "[Submit] RRP incorrect, but the key decrypts the backup. The backup belongs to a different account. Message: ${error.message}")
      stateEmitter(inputState.copy(isRegistering = false, showDifferentAccountDialog = true))
    }
  }

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: EnterAepEvents) {
    applyEvent(_state.value, event) { _state.value = it }
  }

  @VisibleForTesting
  suspend fun applyEvent(inputState: EnterAepState, event: EnterAepEvents, stateEmitter: (EnterAepState) -> Unit) {
    when (event) {
      is EnterAepEvents.BackupKeyChanged -> {
        stateEmitter(EnterAepScreenEventHandler.applyEvent(inputState, event))
      }
      is EnterAepEvents.Submit -> {
        applySubmit(inputState, stateEmitter)
      }
      is EnterAepEvents.Cancel -> {
        parentEventEmitter.navigateBack()
      }
      is EnterAepEvents.DismissError -> {
        stateEmitter(EnterAepScreenEventHandler.applyEvent(inputState, event))
      }
      is EnterAepEvents.ConfirmDifferentAccountRestore -> {
        applyConfirmDifferentAccountRestore(inputState, stateEmitter)
      }
      is EnterAepEvents.DismissDifferentAccountDialog -> {
        stateEmitter(inputState.copy(showDifferentAccountDialog = false))
      }
      is EnterAepEvents.TryAnotherWay,
      is EnterAepEvents.RecoveryKeyHelp,
      is EnterAepEvents.ConfirmVerifyWithSms,
      is EnterAepEvents.DismissVerifyWithSmsDialog -> {
        error("Verify-with-SMS handling only exists for pre-registration remote backup restores.")
      }
    }
  }

  private suspend fun applySubmit(inputState: EnterAepState, stateEmitter: (EnterAepState) -> Unit) {
    check(inputState.recoveryKey.isValid) { "AEP is not valid, should not have gotten here." }

    if (!isPreRegistration) {
      resultBus.sendResult(resultKey, EnterAepForLocalBackupResult.RestoreReady(inputState.recoveryKey.normalized))
      parentEventEmitter.navigateBack()
      return
    }

    val aep = AccountEntropyPool(inputState.recoveryKey.normalized)

    stateEmitter(inputState.copy(isRegistering = true))

    // Confirm the key actually decrypts the backup before going to the server, so a recovery-password rejection can
    // only mean the backup belongs to a different account rather than a mistyped key.
    if (!repository.verifyLocalBackupKey(checkNotNull(backupUri).toUri(), aep)) {
      Log.w(TAG, "[Submit] Entered key cannot decrypt the selected backup.")
      stateEmitter(inputState.copy(isRegistering = false, recoveryKey = inputState.recoveryKey.copy(error = AepValidationError.Incorrect)))
      return
    }

    parentEventEmitter(RegistrationFlowEvent.UserSuppliedAepSubmitted(aep))

    Log.i(TAG, "[Submit] Attempting registration with RRP derived from user-supplied AEP.")

    val e164 = checkNotNull(parentState.value.sessionE164) { "No e164 present in the flow state, should not have gotten here." }
    recoveryPasswordRegistrar.register(
      e164 = e164,
      inputState = inputState,
      aep = aep,
      stateEmitter = stateEmitter,
      outcomeStrategy = registrationOutcomeStrategy
    )
  }

  /**
   * The user chose to restore the different-account backup anyway. Force the session/SMS path (the recovery password
   * won't work), then hand control back so the flow verifies the number over SMS. The restore is resumed once
   * registration completes, keyed off the still-set [RegistrationFlowState.pendingRestoreOption] and the entered
   * [RegistrationFlowState.unverifiedRestoredAep].
   */
  private fun applyConfirmDifferentAccountRestore(inputState: EnterAepState, stateEmitter: (EnterAepState) -> Unit) {
    Log.i(TAG, "[ConfirmDifferentAccountRestore] Deferring the restore until after SMS verification.")

    stateEmitter(inputState.copy(showDifferentAccountDialog = false))

    parentEventEmitter(RegistrationFlowEvent.RecoveryPasswordInvalid)
    resultBus.sendResult(resultKey, EnterAepForLocalBackupResult.RegistrationDeferredToSms)
    parentEventEmitter.navigateBack()
  }
}

/** Result sent back to the local backup restore screen from [EnterAepForLocalBackupViewModel]. */
sealed interface EnterAepForLocalBackupResult {
  /** The account is registered (either it already was, or RRP registration just succeeded) and the backup can be restored with [key]. */
  data class RestoreReady(val key: String) : EnterAepForLocalBackupResult

  /** The backup belongs to a different account and the user chose to restore it anyway. Registration must happen over SMS first. */
  data object RegistrationDeferredToSms : EnterAepForLocalBackupResult
}
