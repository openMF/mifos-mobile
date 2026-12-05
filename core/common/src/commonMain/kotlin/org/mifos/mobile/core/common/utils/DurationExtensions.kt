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

import kotlin.math.ceil
import kotlin.time.Duration
import kotlin.time.DurationUnit

/**
 * Formats this duration as an `m:ss` countdown, e.g. `0:30` or `12:05`.
 *
 * Partial seconds are rounded up so that the countdown does not show `0:00` while time is
 * still left. Negative durations are formatted as `0:00`.
 */
fun Duration.toCountdownText(): String {
    val totalSeconds = ceil(coerceAtLeast(Duration.ZERO).toDouble(DurationUnit.SECONDS)).toLong()
    val minutes = totalSeconds / 60
    val seconds = (totalSeconds % 60).toString().padStart(2, '0')
    return "$minutes:$seconds"
}
