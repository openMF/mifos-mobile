/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.core.data.repository

import org.mifos.mobile.core.common.DataState
import org.mifos.mobile.core.model.entity.User
import org.mifos.mobile.core.model.entity.register.RegisterPayload

interface UserAuthRepository {

    suspend fun registerUser(
        registerPayload: RegisterPayload,
    ): DataState<String>

    suspend fun login(username: String, password: String): DataState<User>

    suspend fun verifyUser(authenticationToken: String?, requestId: String?): DataState<String>

    suspend fun confirmClientUser(externalAuthenticationToken: String): DataState<String>

    suspend fun updateAccountPassword(
        newPassword: String,
        confirmPassword: String,
    ): DataState<String>
}
