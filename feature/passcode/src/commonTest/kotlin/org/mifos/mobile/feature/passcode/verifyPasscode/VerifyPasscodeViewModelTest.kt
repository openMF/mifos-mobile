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

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.mifos.mobile.core.datastore.UserPreferencesDataSource
import org.mifos.mobile.core.datastore.UserPreferencesRepository
import org.mifos.mobile.core.datastore.UserPreferencesRepositoryImpl
import org.mifos.mobile.core.datastore.model.PasscodeLockout
import org.mifos.mobile.core.ui.utils.DefaultResultNavigator
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
/** Verifies passcode verification and its brute-force lockout. */
internal class VerifyPasscodeViewModelTest {
    private val testDispatcher = StandardTestDispatcher()

    /** Change of the device clock, e.g. by the user or a network time correction. */
    private var clockAdjustment = Duration.ZERO
    private val clock = object : Clock {
        override fun now(): Instant =
            START + testDispatcher.scheduler.currentTime.milliseconds + clockAdjustment
    }
    private val settings = MapSettings()
    private lateinit var repository: UserPreferencesRepository

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = createRepository()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Accepts the stored passcode without recording failed attempts. */
    @Test
    fun givenCorrectPasscode_whenEntered_thenPasscodeIsAccepted() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val events = collectEvents(viewModel)

        viewModel.enterPasscode(PASSCODE)

        assertEquals(listOf<VerifyPasscodeEvent>(VerifyPasscodeEvent.PasscodeAccepted), events)
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Shows an error but keeps the keypad usable for the first wrong entries. */
    @Test
    fun givenWrongPasscode_whenEnteredBelowLimit_thenErrorIsShownWithoutLockout() = runTest(testDispatcher) {
        val viewModel = createViewModel()

        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1) { viewModel.enterPasscode(WRONG_PASSCODE) }

        val state = viewModel.stateFlow.value
        assertTrue(state.passcodeError)
        assertFalse(state.isLockedOut)
        assertEquals(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1, storedLockout().failedAttempts)
    }

    /** Ignores input while locked out and accepts the passcode again once the lockout ends. */
    @Test
    fun givenWrongPasscode_whenLimitIsReached_thenInputIsBlockedUntilLockoutEnds() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val events = collectEvents(viewModel)

        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.enterPasscode(WRONG_PASSCODE) }

        assertTrue(viewModel.stateFlow.value.isLockedOut)
        assertEquals(30.seconds, viewModel.stateFlow.value.remainingLockout)

        viewModel.enterPasscode(PASSCODE)
        assertEquals(0, viewModel.stateFlow.value.filledDots)
        assertTrue(events.isEmpty())

        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(20.seconds, viewModel.stateFlow.value.remainingLockout)

        advanceTimeBy(20.seconds)
        runCurrent()
        assertFalse(viewModel.stateFlow.value.isLockedOut)

        viewModel.enterPasscode(PASSCODE)
        assertEquals(listOf<VerifyPasscodeEvent>(VerifyPasscodeEvent.PasscodeAccepted), events)
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Applies a longer lockout when a wrong passcode is entered again after a lockout. */
    @Test
    fun givenExpiredLockout_whenWrongPasscodeIsEnteredAgain_thenLockoutDoubles() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.enterPasscode(WRONG_PASSCODE) }
        advanceTimeBy(30.seconds)
        runCurrent()

        viewModel.enterPasscode(WRONG_PASSCODE)

        assertEquals(1.minutes, viewModel.stateFlow.value.remainingLockout)
        assertEquals(PasscodeLockout.MAX_FAILED_ATTEMPTS + 1, storedLockout().failedAttempts)
    }

    /** Keeps the lockout when the screen or the app is opened again. */
    @Test
    fun givenStoredLockout_whenScreenIsReopened_thenInputStaysBlocked() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.enterPasscode(WRONG_PASSCODE) }
        advanceTimeBy(5.seconds)
        runCurrent()

        repository = createRepository()
        val reopened = createViewModel()

        assertEquals(25.seconds, reopened.stateFlow.value.remainingLockout)
        reopened.enterPasscode(PASSCODE)
        assertEquals(0, reopened.stateFlow.value.filledDots)
    }

    /** Accepts input once the lockout is shown as over, even if the clock is changed back again. */
    @Test
    fun givenClockMovedBackwardsDuringLockout_whenClockIsCorrected_thenInputIsAccepted() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        val events = collectEvents(viewModel)
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.enterPasscode(WRONG_PASSCODE) }

        clockAdjustment = -1.hours
        advanceTimeBy(1.seconds)
        runCurrent()
        assertFalse(viewModel.stateFlow.value.isLockedOut)

        clockAdjustment = Duration.ZERO
        viewModel.enterPasscode(PASSCODE)

        assertEquals(listOf<VerifyPasscodeEvent>(VerifyPasscodeEvent.PasscodeAccepted), events)
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    /** Keeps counting from the latest wrong entry when saving an earlier one takes longer. */
    @Test
    fun givenSlowLockoutSaves_whenWrongPasscodesAreEntered_thenLatestLockoutIsKept() = runTest(testDispatcher) {
        repository = SlowLockoutSaveRepository(repository, saveDurations = listOf(2.seconds, 1.seconds))
        val viewModel = createViewModel()
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1) { viewModel.enterPasscode(WRONG_PASSCODE) }

        // Only the first wrong entry is saved so far
        advanceTimeBy(2.seconds)
        runCurrent()
        viewModel.enterPasscode(WRONG_PASSCODE)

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
        repeat(PasscodeLockout.MAX_FAILED_ATTEMPTS) { viewModel.enterPasscode(WRONG_PASSCODE) }

        advanceTimeBy(10.seconds)
        runCurrent()
        assertEquals(20.seconds, viewModel.stateFlow.value.remainingLockout)

        advanceTimeBy(20.seconds)
        runCurrent()
        assertFalse(viewModel.stateFlow.value.isLockedOut)
        // None of the wrong entries is saved yet
        assertEquals(PasscodeLockout.NONE, storedLockout())
    }

    private suspend fun createViewModel(): VerifyPasscodeViewModel {
        repository.setPasscode(PASSCODE)
        return VerifyPasscodeViewModel(repository, DefaultResultNavigator(), clock).also {
            testDispatcher.scheduler.runCurrent()
        }
    }

    private fun createRepository(): UserPreferencesRepository = UserPreferencesRepositoryImpl(
        preferenceManager = UserPreferencesDataSource(settings, testDispatcher),
        unconfinedDispatcher = testDispatcher,
    )

    private fun TestScope.collectEvents(viewModel: VerifyPasscodeViewModel): List<VerifyPasscodeEvent> {
        val events = mutableListOf<VerifyPasscodeEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.eventFlow.toList(events)
        }
        return events
    }

    private fun VerifyPasscodeViewModel.enterPasscode(passcode: String) {
        passcode.forEach { trySendAction(VerifyPasscodeAction.OnDigitClick(it.toString())) }
        testDispatcher.scheduler.runCurrent()
    }

    private fun storedLockout(): PasscodeLockout = repository.settingsInfo.value.passcodeLockout

    private companion object {
        const val PASSCODE = "1234"
        const val WRONG_PASSCODE = "0000"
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
