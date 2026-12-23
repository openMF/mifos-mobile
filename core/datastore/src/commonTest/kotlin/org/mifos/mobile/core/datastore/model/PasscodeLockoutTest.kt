/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.core.datastore.model

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Verifies the progressive passcode lockout policy and its countdown. */
class PasscodeLockoutTest {
    private val now = Instant.fromEpochMilliseconds(1_700_000_000_000)

    /** Allows the first wrong entries without blocking passcode entry. */
    @Test
    fun givenFewerFailuresThanLimit_whenAttemptFails_thenPasscodeIsNotLockedOut() {
        val lockout = PasscodeLockout.NONE.failedAttempts(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1)

        assertEquals(PasscodeLockout.MAX_FAILED_ATTEMPTS - 1, lockout.failedAttempts)
        assertEquals(0L, lockout.lockedUntilEpochMillis)
        assertEquals(Duration.ZERO, lockout.remainingLockout(now))
    }

    /** Blocks passcode entry for the initial duration once the limit is reached. */
    @Test
    fun givenFailuresReachLimit_whenAttemptFails_thenPasscodeIsLockedForInitialDuration() {
        val lockout = PasscodeLockout.NONE.failedAttempts(PasscodeLockout.MAX_FAILED_ATTEMPTS)

        assertEquals(PasscodeLockout.INITIAL_LOCKOUT_DURATION, lockout.remainingLockout(now))
        assertEquals(Duration.ZERO, lockout.remainingLockout(now + 30.seconds))
    }

    /** Doubles the lockout for every further wrong entry and caps it. */
    @Test
    fun givenLockedOutPasscode_whenMoreAttemptsFail_thenLockoutDoublesUpToMaximum() {
        val lockouts = (3..12).map { PasscodeLockout.lockoutDurationFor(it) }

        assertEquals(
            listOf(
                30.seconds,
                1.minutes,
                2.minutes,
                4.minutes,
                8.minutes,
                16.minutes,
                32.minutes,
                1.hours,
                1.hours,
                1.hours,
            ),
            lockouts,
        )
        assertEquals(PasscodeLockout.MAX_LOCKOUT_DURATION, PasscodeLockout.lockoutDurationFor(Int.MAX_VALUE))
    }

    /** Does not let a device clock that moved backwards extend the lockout. */
    @Test
    fun givenClockMovedBackwards_whenRemainingLockoutIsRead_thenLockoutIsTreatedAsExpired() {
        val lockout = PasscodeLockout.NONE.failedAttempts(PasscodeLockout.MAX_FAILED_ATTEMPTS)

        assertEquals(Duration.ZERO, lockout.remainingLockout(now - 1.hours))
        assertEquals(PasscodeLockout.MAX_FAILED_ATTEMPTS + 1, lockout.afterFailedAttempt(now).failedAttempts)
    }

    /** Counts down once per second and ends with zero. */
    @Test
    fun givenLockedOutPasscode_whenCountdownIsCollected_thenItEmitsEverySecondUntilZero() = runTest {
        val lockout = PasscodeLockout(
            failedAttempts = 3,
            lockedUntilEpochMillis = (now + 3.seconds).toEpochMilliseconds(),
        )

        val emissions = lockout.countdown(testScheduler.clockStartingAt(now)).toList()

        assertEquals(listOf(3.seconds, 2.seconds, 1.seconds, Duration.ZERO), emissions)
        assertEquals(3.seconds.inWholeMilliseconds, testScheduler.currentTime)
    }

    /** Aligns the countdown to whole seconds when the lockout started mid-second. */
    @Test
    fun givenPartialSecondRemaining_whenCountdownIsCollected_thenItTicksAtWholeSeconds() = runTest {
        val lockout = PasscodeLockout(
            failedAttempts = 3,
            lockedUntilEpochMillis = (now + 1.seconds + 500.milliseconds).toEpochMilliseconds(),
        )

        val emissions = lockout.countdown(testScheduler.clockStartingAt(now)).toList()

        assertEquals(listOf(1.seconds + 500.milliseconds, 1.seconds, Duration.ZERO), emissions)
    }

    /** Completes immediately when passcode entry is not blocked. */
    @Test
    fun givenNoLockout_whenCountdownIsCollected_thenItEmitsZeroOnly() = runTest {
        val emissions = PasscodeLockout.NONE.countdown(testScheduler.clockStartingAt(now)).toList()

        assertEquals(listOf(Duration.ZERO), emissions)
    }

    private fun PasscodeLockout.failedAttempts(count: Int): PasscodeLockout {
        var lockout = this
        repeat(count) { lockout = lockout.afterFailedAttempt(now) }
        return lockout
    }

    private fun TestCoroutineScheduler.clockStartingAt(start: Instant) = object : Clock {
        override fun now(): Instant = start + currentTime.milliseconds
    }
}
