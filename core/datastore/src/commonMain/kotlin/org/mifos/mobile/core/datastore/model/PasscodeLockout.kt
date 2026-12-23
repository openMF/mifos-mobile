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

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Brute-force protection state of the app passcode.
 *
 * Once [MAX_FAILED_ATTEMPTS] consecutive wrong passcodes have been entered, passcode entry is
 * blocked for [INITIAL_LOCKOUT_DURATION]. Every further wrong passcode doubles the block, up to
 * [MAX_LOCKOUT_DURATION]. A correct passcode resets the state to [NONE].
 *
 * @property failedAttempts Consecutive wrong passcode entries since the last correct one.
 * @property lockedUntilEpochMillis Epoch milliseconds until which passcode entry is blocked,
 * or `0` if no lockout has been applied.
 */
data class PasscodeLockout(
    val failedAttempts: Int = 0,
    val lockedUntilEpochMillis: Long = 0L,
) {
    /**
     * Returns how long passcode entry stays blocked at [now], or [Duration.ZERO] if it is not
     * blocked.
     *
     * A remaining time longer than the applied lockout means the device clock was moved backwards
     * after the lockout started, e.g. by a network time correction. Such a lockout is treated as
     * expired, so that a clock change cannot block passcode entry for longer than the lockout
     * itself. The failed attempts are kept, so the next wrong entry locks again.
     */
    fun remainingLockout(now: Instant): Duration {
        val remaining = (lockedUntilEpochMillis - now.toEpochMilliseconds()).milliseconds
        return if (remaining > lockoutDurationFor(failedAttempts)) {
            Duration.ZERO
        } else {
            remaining.coerceAtLeast(Duration.ZERO)
        }
    }

    /**
     * Emits the remaining lockout every time its whole-second value changes, ending with
     * [Duration.ZERO] once passcode entry is allowed again. Emits only [Duration.ZERO] if passcode
     * entry is not blocked.
     */
    fun countdown(clock: Clock): Flow<Duration> = flow {
        do {
            val remaining = remainingLockout(clock.now())
            emit(remaining)
            if (remaining.isPositive()) delay(remaining.untilNextWholeSecond())
        } while (remaining.isPositive())
    }

    /** Returns the state after one more wrong passcode entry made at [now]. */
    fun afterFailedAttempt(now: Instant): PasscodeLockout {
        val attempts = failedAttempts + 1
        val lockoutDuration = lockoutDurationFor(attempts)
        return PasscodeLockout(
            failedAttempts = attempts,
            lockedUntilEpochMillis = if (lockoutDuration.isPositive()) {
                (now + lockoutDuration).toEpochMilliseconds()
            } else {
                0L
            },
        )
    }

    companion object {
        /** Number of consecutive wrong entries that triggers the first lockout. */
        const val MAX_FAILED_ATTEMPTS = 3

        /** Duration of the first lockout. */
        val INITIAL_LOCKOUT_DURATION = 30.seconds

        /** Upper bound of a single lockout. */
        val MAX_LOCKOUT_DURATION = 1.hours

        /** State without failed attempts or an active lockout. */
        val NONE = PasscodeLockout()

        /** Doubling more often than this already exceeds [MAX_LOCKOUT_DURATION]. */
        private const val MAX_DOUBLINGS = 7

        /** Returns the lockout applied once [failedAttempts] consecutive wrong entries are made. */
        fun lockoutDurationFor(failedAttempts: Int): Duration {
            if (failedAttempts < MAX_FAILED_ATTEMPTS) return Duration.ZERO
            val doublings = (failedAttempts - MAX_FAILED_ATTEMPTS).coerceAtMost(MAX_DOUBLINGS)
            return (INITIAL_LOCKOUT_DURATION * (1 shl doublings)).coerceAtMost(MAX_LOCKOUT_DURATION)
        }

        private fun Duration.untilNextWholeSecond(): Duration {
            val millisIntoSecond = inWholeMilliseconds % 1.seconds.inWholeMilliseconds
            return if (millisIntoSecond == 0L) 1.seconds else millisIntoSecond.milliseconds
        }
    }
}
