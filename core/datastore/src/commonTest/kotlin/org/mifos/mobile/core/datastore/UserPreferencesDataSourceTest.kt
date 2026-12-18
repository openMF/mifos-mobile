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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.mifos.mobile.core.datastore.model.AppSettings
import org.mifos.mobile.core.datastore.model.PasscodeLockout
import org.mifos.mobile.core.model.MifosThemeConfig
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

    /** Keeps the lockout and every other change when the app settings are written concurrently. */
    @Test
    fun givenConcurrentSettingsWrites_whenAllAreDone_thenNoChangeIsLost() = runTest {
        val lockout = PasscodeLockout(failedAttempts = 3, lockedUntilEpochMillis = 1_700_000_030_000)
        val expected = AppSettings.DEFAULT.copy(
            passcode = "1234",
            appTheme = MifosThemeConfig.DARK,
            gcmToken = "token",
            isUnlocked = true,
            failedPasscodeAttempts = lockout.failedAttempts,
            passcodeLockedUntilEpochMillis = lockout.lockedUntilEpochMillis,
        )

        repeat(CONCURRENT_WRITE_ROUNDS) {
            val storedSettings = MapSettings()
            val dataSource = UserPreferencesDataSource(storedSettings, Dispatchers.Default)

            coroutineScope {
                launch { dataSource.setPasscodeLockout(lockout) }
                launch { dataSource.setPasscode("1234") }
                launch { dataSource.updateTheme(MifosThemeConfig.DARK) }
                launch { dataSource.saveGcmToken("token") }
                launch { dataSource.setIsUnlocked(true) }
            }

            assertEquals(expected, dataSource.settingsInfo.value)
            assertEquals(expected, UserPreferencesDataSource(storedSettings, Dispatchers.Default).settingsInfo.value)
        }
    }

    private companion object {
        const val CONCURRENT_WRITE_ROUNDS = 100
    }
}
