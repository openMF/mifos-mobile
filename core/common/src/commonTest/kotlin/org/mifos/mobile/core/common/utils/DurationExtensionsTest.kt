/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.core.common.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Verifies the `m:ss` countdown formatting. */
class DurationExtensionsTest {

    @Test
    fun formatsMinutesAndZeroPaddedSeconds() {
        assertEquals("0:30", 30.seconds.toCountdownText())
        assertEquals("12:05", (12.minutes + 5.seconds).toCountdownText())
        assertEquals("60:00", 1.hours.toCountdownText())
    }

    @Test
    fun roundsPartialSecondsUp() {
        assertEquals("0:01", 1.milliseconds.toCountdownText())
        assertEquals("0:30", (29.seconds + 1.milliseconds).toCountdownText())
    }

    @Test
    fun formatsZeroAndNegativeDurationsAsZero() {
        assertEquals("0:00", Duration.ZERO.toCountdownText())
        assertEquals("0:00", (-5).seconds.toCountdownText())
    }
}
