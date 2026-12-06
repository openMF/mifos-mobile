/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.feature.passcode.verifyPasscode

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.mifos.mobile.core.datastore.UserPreferencesRepository
import org.mifos.mobile.core.datastore.model.PasscodeLockout
import org.mifos.mobile.core.ui.utils.AuthResult
import org.mifos.mobile.core.ui.utils.BaseViewModel
import org.mifos.mobile.core.ui.utils.ResultNavigator
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * ViewModel responsible for verifying the user's passcode.
 *
 * Features:
 * - Collects stored passcode from [UserPreferencesRepository]
 * - Handles user input (digits, backspace, and continue)
 * - Validates input and emits success event using [ResultNavigator]
 * - Blocks passcode entry after repeated wrong entries, as defined by [PasscodeLockout]
 *
 * @property userPreferencesRepository Repository for retrieving stored passcode
 * @property navigator Result navigator used to emit [AuthResult] upon success
 * @property clock Time source used to apply and count down passcode lockouts
 */
internal class VerifyPasscodeViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val navigator: ResultNavigator,
    private val clock: Clock,
) : BaseViewModel<VerifyPasscodeState, VerifyPasscodeEvent, VerifyPasscodeAction>(
    initialState = VerifyPasscodeState(),
) {

    /** Latest lockout state, updated as soon as a wrong passcode is entered. */
    private val passcodeLockout = MutableStateFlow(PasscodeLockout.NONE)

    /** Saves the latest lockout state, once all earlier ones are saved. */
    private var lockoutSaveJob: Job? = null

    init {
        // Collect the stored passcode from preferences and update the state
        viewModelScope.launch {
            userPreferencesRepository.passcode.collect { passcode ->
                mutableStateFlow.update {
                    it.copy(storedPasscode = passcode)
                }
            }
        }

        // Collect the persisted lockout, e.g. one applied before the screen was opened
        viewModelScope.launch {
            userPreferencesRepository.passcodeLockout.collect { lockout ->
                // Until the lockout set here is saved, the stored one can be older
                if (lockoutSaveJob?.isActive != true) passcodeLockout.value = lockout
            }
        }

        // Count down the latest lockout so the UI can show the remaining time, also while it is
        // still being saved
        viewModelScope.launch {
            passcodeLockout.collectLatest { lockout ->
                lockout.countdown(clock).collect { remaining ->
                    mutableStateFlow.update { it.copy(remainingLockout = remaining) }
                }
            }
        }
    }

    private var passcodeBuilder: StringBuilder = StringBuilder()

    /**
     * Handles UI actions like digit press, backspace, and continue click.
     *
     * @param action Action performed by user on the passcode screen
     */
    override fun handleAction(action: VerifyPasscodeAction) {
        when (action) {
            VerifyPasscodeAction.OnContinueClick -> validateAndUpdate()

            is VerifyPasscodeAction.OnDigitClick -> handleDigitClick(action.digit)

            VerifyPasscodeAction.OnBackspaceClick -> handleBackspaceClick()
        }
    }

    /**
     * Handles backspace action by removing the last entered digit.
     */
    private fun handleBackspaceClick() {
        if (passcodeBuilder.isNotEmpty()) {
            passcodeBuilder.deleteAt(passcodeBuilder.length - 1)
            updatePasscodeState()
        }
    }

    /**
     * Handles digit input by appending to the passcode if within limit.
     *
     * @param digit A single digit entered by the user.
     */
    private fun handleDigitClick(digit: String) {
        if (isLockedOut()) return

        if (passcodeBuilder.length < stateFlow.value.maxDigits) {
            passcodeBuilder.append(digit)
            updatePasscodeState()
        }
        validateAndUpdate()
    }

    /**
     * Validates the passcode:
     * - If correct: clears any failed attempts, emits [AuthResult(true)] and triggers
     *   [VerifyPasscodeEvent.PasscodeAccepted]
     * - If incorrect: records the failed attempt, resets the passcode state and shows error.
     */
    private fun validateAndUpdate() {
        if (isLockedOut()) return

        if (passcodeBuilder.length == stateFlow.value.maxDigits && passcodeBuilder.all { char -> char.isDigit() }) {
            val confirm = passcodeBuilder.toString()

            if (confirm == state.storedPasscode) {
                if (passcodeLockout.value != PasscodeLockout.NONE) updateLockout(PasscodeLockout.NONE)
                viewModelScope.launch {
                    // Report success only once the cleared lockout is saved
                    lockoutSaveJob?.join()
                    navigator.emit(AuthResult(true))
                    sendEvent(VerifyPasscodeEvent.PasscodeAccepted)
                }
            } else {
                passcodeBuilder.clear()
                val now = clock.now()
                val lockout = passcodeLockout.value.afterFailedAttempt(now)
                updateLockout(lockout)
                mutableStateFlow.update {
                    it.copy(
                        passcode = "",
                        filledDots = 0,
                        passcodeError = true,
                        remainingLockout = lockout.remainingLockout(now),
                    )
                }
            }
        }
    }

    /**
     * Applies [lockout] right away and saves it after all earlier lockout states, so that a
     * slower earlier save can never overwrite it.
     *
     * @param lockout The new lockout state.
     */
    private fun updateLockout(lockout: PasscodeLockout) {
        passcodeLockout.value = lockout
        val previousSave = lockoutSaveJob
        lockoutSaveJob = viewModelScope.launch {
            previousSave?.join()
            userPreferencesRepository.setPasscodeLockout(lockout)
        }
    }

    /**
     * Whether passcode entry is currently blocked because of too many wrong entries.
     *
     * Follows the displayed countdown rather than the stored end of the lockout, so input is
     * never ignored while the keypad is shown as enabled, even if the device clock was changed.
     */
    private fun isLockedOut(): Boolean = state.isLockedOut

    /**
     * Updates the state with current input:
     * - Sets the passcode string
     * - Updates filled dot count
     * - Clears error state
     */
    private fun updatePasscodeState() {
        mutableStateFlow.update {
            it.copy(
                passcode = passcodeBuilder.toString(),
                filledDots = passcodeBuilder.length,
                passcodeError = false,
            )
        }
    }
}

/**
 * UI state for the passcode verification screen.
 *
 * @property storedPasscode The actual passcode stored in preferences
 * @property maxDigits The number of digits required for verification
 * @property filledDots Number of digits entered by the user
 * @property passcode The current passcode entered by the user
 * @property passcodeError Whether to show an error state for incorrect input
 * @property remainingLockout How long passcode entry stays blocked after too many wrong entries
 */
internal data class VerifyPasscodeState(
    internal val storedPasscode: String = "",
    val maxDigits: Int = 4,
    val filledDots: Int = 0,
    val passcode: String = "",
    val passcodeError: Boolean = false,
    val remainingLockout: Duration = Duration.ZERO,
) {
    /** Whether passcode entry is currently blocked. */
    val isLockedOut: Boolean
        get() = remainingLockout.isPositive()
}

/**
 * Events emitted from the ViewModel to notify the UI of one-time effects.
 */
internal sealed interface VerifyPasscodeEvent {

    /**
     * Event sent when the passcode entered matches the stored passcode.
     * The UI should navigate forward.
     */
    data object PasscodeAccepted : VerifyPasscodeEvent
}

/**
 * Actions representing user interactions on the passcode screen.
 */
internal sealed interface VerifyPasscodeAction {

    /**
     * User tapped the continue/submit button to validate the passcode.
     */
    data object OnContinueClick : VerifyPasscodeAction

    /**
     * User tapped backspace to remove the last digit.
     */
    data object OnBackspaceClick : VerifyPasscodeAction

    /**
     * User tapped a digit key on the passcode keypad.
     *
     * @property digit The digit pressed by the user (0–9)
     */
    data class OnDigitClick(val digit: String) : VerifyPasscodeAction
}
