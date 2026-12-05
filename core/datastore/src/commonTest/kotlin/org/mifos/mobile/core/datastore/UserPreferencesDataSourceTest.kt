/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.core.datastore

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.mifos.mobile.core.datastore.model.PasscodeLockout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Verifies that the passcode lockout is persisted with the app settings. */
class UserPreferencesDataSourceTest {
    private val settings = MapSettings()

    /** Keeps the lockout when the app is restarted. */
    @Test
    fun givenStoredLockout_whenDataSourceIsRecreated_thenLockoutIsRestored() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val lockout = PasscodeLockout(failedAttempts = 3, lockedUntilEpochMillis = 1_700_000_030_000)

        UserPreferencesDataSource(settings, dispatcher).setPasscodeLockout(lockout)
        val restarted = UserPreferencesDataSource(settings, dispatcher)

        assertEquals(lockout, restarted.settingsInfo.value.passcodeLockout)
    }

    /** Reads settings stored by app versions without passcode lockout without losing them. */
    @Test
    fun givenSettingsWithoutLockout_whenDataSourceIsCreated_thenOtherSettingsAreKept() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        UserPreferencesDataSource(settings, dispatcher).setPasscode("1234")
        val lockoutKeys = listOf("appSettings.failedPasscodeAttempts", "appSettings.passcodeLockedUntilEpochMillis")
        assertTrue(settings.keys.containsAll(lockoutKeys))
        lockoutKeys.forEach(settings::remove)

        val upgraded = UserPreferencesDataSource(settings, dispatcher)

        assertEquals("1234", upgraded.settingsInfo.value.passcode)
        assertEquals(PasscodeLockout.NONE, upgraded.settingsInfo.value.passcodeLockout)
    }
}
