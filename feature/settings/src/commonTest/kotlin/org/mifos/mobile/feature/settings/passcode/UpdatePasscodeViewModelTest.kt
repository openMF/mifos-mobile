/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.feature.settings.passcode

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import mifos_mobile.feature.settings.generated.resources.Res
import mifos_mobile.feature.settings.generated.resources.feature_settings_passcode_confirm_error
import mifos_mobile.feature.settings.generated.resources.feature_settings_passcode_old_passcode_error
import org.mifos.mobile.core.datastore.UserPreferencesDataSource
import org.mifos.mobile.core.datastore.UserPreferencesRepository
import org.mifos.mobile.core.datastore.UserPreferencesRepositoryImpl
import org.mifos.mobile.core.datastore.model.PasscodeLockout
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
/** Verifies that changing the passcode is protected by the passcode lockout. */
internal class UpdatePasscodeViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    /** Change of the device clock, e.g. by the user or a network time correction. */
    private var clockAdjustment = Duration.ZERO
    private val clock = object : Clock {
        override fun now(): Instant =
            START + testDispatcher.scheduler.currentTime.milliseconds + clockAdjustment
    }
    private lateinit var repository: UserPreferencesRepository

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = UserPreferencesRepositoryImpl(
            preferenceManager = UserPreferencesDataSource(MapSettings(), testDispatcher),
            unconfinedDispatcher = testDispatcher,
        )
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Does not reveal whether the old passcode is correct while it is being typed. */
    @Test
    fun givenWrongOldPasscode_whenTyped_thenMismatchIsNotRevealed() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.trySendAction(PasscodeAction.OnOldPasscodeChange(WRONG_PASSCODE))
        advanceTimeBy(1.seconds)
        runCurrent()

        assertNull(viewModel.stateFlow.value.oldPasscodeError)
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Records a failed attempt when a wrong old passcode is submitted. */
    @Test
    fun givenWrongOldPasscode_whenSubmitted_thenFailedAttemptIsRecorded() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.submit(oldPasscode = WRONG_PASSCODE)

        assertEquals(
            Res.string.feature_settings_passcode_old_passcode_error,
            viewModel.stateFlow.value.oldPasscodeError,
        )
        assertEquals(1, storedLockout().failedAttempts)
        assertEquals(PASSCODE, repository.passcode.first())
    }

    /** Blocks submitting, even with the correct passcode, once the limit is reached. */
    @Test
    fun givenWrongOldPasscode_whenLimitIsReached_thenSubmitIsBlocked() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.submit(oldPasscode = WRONG_PASSCODE) }

        assertTrue(viewModel.stateFlow.value.isLockedOut)
        assertEquals(30.seconds, viewModel.stateFlow.value.remainingLockout)

        viewModel.submit(oldPasscode = PASSCODE)

        assertNull(viewModel.stateFlow.value.dialogState)
        assertEquals(PASSCODE, repository.passcode.first())
    }

    /** Shares the lockout applied on the passcode verification screen. */
    @Test
    fun givenLockoutFromVerification_whenScreenIsOpened_thenSubmitIsBlocked() = runTest(testDispatcher) {
        repository.setPasscodeLockout(
            PasscodeLockout(
                failedAttempts = PasscodeLockout.MAX_FAILED_ATTEMPTS,
                lockedUntilEpochMillis = (START + 30.seconds).toEpochMilliseconds(),
            ),
        )
        val viewModel = createViewModel()

        viewModel.submit(oldPasscode = PASSCODE)

        assertTrue(viewModel.stateFlow.value.isLockedOut)
        assertEquals(PASSCODE, repository.passcode.first())
    }

    /** Updates the passcode and clears failed attempts when the old passcode is correct. */
    @Test
    fun givenCorrectOldPasscode_whenSubmitted_thenPasscodeIsUpdatedAndAttemptsAreReset() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        viewModel.submit(oldPasscode = WRONG_PASSCODE)

        viewModel.submit(oldPasscode = PASSCODE)

        assertIs<PasscodeState.DialogState.Shown>(viewModel.stateFlow.value.dialogState)
        assertEquals(NEW_PASSCODE, repository.passcode.first())
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Clears failed attempts when the old passcode is correct, even if the new one is invalid. */
    @Test
    fun givenCorrectOldPasscodeAndInvalidNewPasscode_whenSubmitted_thenAttemptsAreReset() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        viewModel.submit(oldPasscode = WRONG_PASSCODE)

        viewModel.submit(oldPasscode = PASSCODE, confirmPasscode = WRONG_PASSCODE)

        assertNull(viewModel.stateFlow.value.oldPasscodeError)
        assertEquals(
            Res.string.feature_settings_passcode_confirm_error,
            viewModel.stateFlow.value.confirmPasscodeError,
        )
        assertEquals(PasscodeLockout.NONE, storedLockout())
        assertEquals(PASSCODE, repository.passcode.first())
    }

    /** Keeps the mismatch error when the old passcode is typed last and submitted right away. */
    @Test
    fun givenOldPasscodeTypedLast_whenSubmittedRightAway_thenMismatchErrorIsKept() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        viewModel.trySendAction(PasscodeAction.OnNewPasscodeChange(NEW_PASSCODE))
        viewModel.trySendAction(PasscodeAction.OnConfirmPasscodeChange(NEW_PASSCODE))
        viewModel.trySendAction(PasscodeAction.OnOldPasscodeChange(WRONG_PASSCODE))
        viewModel.trySendAction(PasscodeAction.SubmitClick)
        advanceTimeBy(1.seconds)
        runCurrent()

        assertEquals(
            Res.string.feature_settings_passcode_old_passcode_error,
            viewModel.stateFlow.value.oldPasscodeError,
        )
    }

    /** Accepts a submit once the lockout is shown as over, even if the clock is changed back again. */
    @Test
    fun givenClockMovedBackwardsDuringLockout_whenClockIsCorrected_thenSubmitIsAccepted() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.submit(oldPasscode = WRONG_PASSCODE) }

        clockAdjustment = -1.hours
        advanceTimeBy(1.seconds)
        runCurrent()
        assertFalse(viewModel.stateFlow.value.isLockedOut)

        clockAdjustment = Duration.ZERO
        viewModel.submit(oldPasscode = PASSCODE)

        assertEquals(NEW_PASSCODE, repository.passcode.first())
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Keeps counting from the latest wrong old passcode when saving an earlier one takes longer. */
    @Test
    fun givenSlowLockoutSaves_whenWrongOldPasscodesAreSubmitted_thenLatestLockoutIsKept() = runTest(testDispatcher) {
        repository = SlowLockoutSaveRepository(repository, saveDurations = listOf(2.seconds, 1.seconds))
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1) { viewModel.submit(oldPasscode = WRONG_PASSCODE) }

        // Only the first wrong old passcode is saved so far.
        advanceTimeBy(2.seconds)
        runCurrent()
        viewModel.submit(oldPasscode = WRONG_PASSCODE)

        assertEquals(30.seconds, viewModel.stateFlow.value.remainingLockout)

        advanceTimeBy(1.seconds)
        runCurrent()

        assertEquals(29.seconds, viewModel.stateFlow.value.remainingLockout)
        assertEquals(PasscodeLockout.MAX_FAILED_ATTEMPTS, storedLockout().failedAttempts)
    }

    /** Counts the lockout down and ends it on time, even while it is still being saved. */
    @Test
    fun givenSlowLockoutSave_whenLimitIsReached_thenLockoutEndsOnTime() = runTest(testDispatcher) {
        repository = SlowLockoutSaveRepository(repository, saveDurations = listOf(1.hours))
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.submit(oldPasscode = WRONG_PASSCODE) }

        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(20.seconds, viewModel.stateFlow.value.remainingLockout)

        advanceTimeBy(20.seconds)
        runCurrent()
        assertFalse(viewModel.stateFlow.value.isLockedOut)
        // None of the wrong old passcodes is saved yet.
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Saves the new passcode only after the failed attempts are reset, also by an earlier submit. */
    @Test
    fun givenSlowLockoutSaves_whenPasscodeIsUpdated_thenItIsSavedAfterAttemptsAreReset() = runTest(testDispatcher) {
        repository = SlowLockoutSaveRepository(repository, saveDurations = listOf(2.seconds, 1.seconds))
        val viewModel = createViewModel()
        viewModel.submit(oldPasscode = WRONG_PASSCODE)
        viewModel.submit(oldPasscode = PASSCODE, confirmPasscode = WRONG_PASSCODE)

        viewModel.submit(oldPasscode = PASSCODE)

        assertEquals(PASSCODE, repository.passcode.first())

        advanceTimeBy(3.seconds)
        runCurrent()

        assertIs<PasscodeState.DialogState.Shown>(viewModel.stateFlow.value.dialogState)
        assertEquals(NEW_PASSCODE, repository.passcode.first())
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    private suspend fun createViewModel(): UpdatePasscodeViewModel {
        repository.setPasscode(PASSCODE)
        return UpdatePasscodeViewModel(repository, clock).also {
            testDispatcher.scheduler.runCurrent()
        }
    }

    private fun UpdatePasscodeViewModel.submit(
        oldPasscode: String,
        confirmPasscode: String = NEW_PASSCODE,
    ) {
        trySendAction(PasscodeAction.OnOldPasscodeChange(oldPasscode))
        trySendAction(PasscodeAction.OnNewPasscodeChange(NEW_PASSCODE))
        trySendAction(PasscodeAction.OnConfirmPasscodeChange(confirmPasscode))
        trySendAction(PasscodeAction.SubmitClick)
        testDispatcher.scheduler.runCurrent()
    }

    private fun storedLockout(): PasscodeLockout = repository.settingsInfo.value.passcodeLockout

    private companion object {
        const val PASSCODE = "1234"
        const val WRONG_PASSCODE = "0000"
        const val NEW_PASSCODE = "5678"
        val START = Instant.fromEpochMilliseconds(1_700_000_000_000)
    }
}

/** Repository whose lockout saves take the given [saveDurations], in the order they are made. */
private class SlowLockoutSaveRepository(
    private val delegate: UserPreferencesRepository,
    saveDurations: List<Duration>,
) : UserPreferencesRepository by delegate {
    private val saveDurations = ArrayDeque(saveDurations)

    override suspend fun setPasscodeLockout(passcodeLockout: PasscodeLockout) {
        delay(saveDurations.removeFirstOrNull() ?: Duration.ZERO)
        delegate.setPasscodeLockout(passcodeLockout)
    }
}
