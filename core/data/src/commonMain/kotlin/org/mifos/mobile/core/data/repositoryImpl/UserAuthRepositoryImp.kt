/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.core.data.repositoryImpl

import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.io.IOException
import org.mifos.mobile.core.common.DataState
import org.mifos.mobile.core.data.mapper.auth.toModel
import org.mifos.mobile.core.data.mapper.payloads.toDto
import org.mifos.mobile.core.data.repository.UserAuthRepository
import org.mifos.mobile.core.data.util.extractErrorMessage
import org.mifos.mobile.core.model.entity.UpdatePasswordPayload
import org.mifos.mobile.core.model.entity.User
import org.mifos.mobile.core.model.entity.payload.LoginPayload
import org.mifos.mobile.core.model.entity.register.ConfirmClientUserPayload
import org.mifos.mobile.core.model.entity.register.RegisterPayload
import org.mifos.mobile.core.model.entity.register.UserVerify
import org.mifos.mobile.core.network.DataManager

class UserAuthRepositoryImp(
    private val dataManager: DataManager,
    private val ioDispatcher: CoroutineDispatcher,
) : UserAuthRepository {

    override suspend fun registerUser(
        registerPayload: RegisterPayload,
    ): DataState<String> {
        return withContext(ioDispatcher) {
            try {
                val response = dataManager.registrationApi.registerUser(registerPayload.toDto())
                DataState.Success(response.bodyAsText())
            } catch (e: ClientRequestException) {
                val errorMessage = extractErrorMessage(e.response)
                DataState.Error(Exception(errorMessage), null)
            } catch (e: IOException) {
                DataState.Error(Exception("Network error", e), null)
            } catch (e: ServerResponseException) {
                DataState.Error(Exception("Server error", e), null)
            }
        }
    }

    override suspend fun login(username: String, password: String): DataState<User> {
        val loginPayload = LoginPayload(
            username = username,
            password = password,
        ).toDto()

        return try {
            withContext(ioDispatcher) {
                val user = dataManager.authenticationApi
                    .authenticate(loginPayload)
                    .toModel()

                if (user.base64EncodedAuthenticationKey != null) {
                    DataState.Success(user)
                } else {
                    DataState.Error(Exception("Invalid Credentials"), null)
                }
            }
        } catch (e: ClientRequestException) {
            val errorMessage = extractErrorMessage(e.response)
            DataState.Error(Exception(errorMessage), null)
        } catch (e: IOException) {
            DataState.Error(Exception("Network error", e), null)
        } catch (e: ServerResponseException) {
            DataState.Error(Exception("Server error", e), null)
        }
    }

    override suspend fun verifyUser(
        authenticationToken: String?,
        requestId: String?,
    ): DataState<String> {
        val userVerify = UserVerify(
            authenticationToken = authenticationToken,
            requestId = requestId,
        ).toDto()

        return withContext(ioDispatcher) {
            try {
                val response = dataManager.registrationApi.verifyUser(userVerify)
                DataState.Success(response.bodyAsText())
            } catch (e: ClientRequestException) {
                val errorMessage = extractErrorMessage(e.response)
                DataState.Error(Exception(errorMessage), null)
            } catch (e: IOException) {
                DataState.Error(Exception("Network error", e), null)
            } catch (e: ServerResponseException) {
                DataState.Error(Exception("Server error", e), null)
            }
        }
    }

    override suspend fun confirmClientUser(
        externalAuthenticationToken: String,
    ): DataState<String> {
        val payload = ConfirmClientUserPayload(
            externalAuthenticationToken = externalAuthenticationToken,
        ).toDto()

        return withContext(ioDispatcher) {
            try {
                val response = dataManager.registrationApi.confirmClientUser(payload)
                if (response.status.isSuccess()) {
                    DataState.Success(response.bodyAsText())
                } else {
                    DataState.Error(Exception(extractErrorMessage(response)), null)
                }
            } catch (e: ClientRequestException) {
                val errorMessage = extractErrorMessage(e.response)
                DataState.Error(Exception(errorMessage), null)
            } catch (e: IOException) {
                DataState.Error(Exception("Network error", e), null)
            } catch (e: ServerResponseException) {
                DataState.Error(Exception("Server error", e), null)
            }
        }
    }

    override suspend fun updateAccountPassword(
        newPassword: String,
        confirmPassword: String,
    ): DataState<String> {
        val payload = UpdatePasswordPayload(
            password = newPassword,
            repeatPassword = confirmPassword,
        ).toDto()

        return withContext(ioDispatcher) {
            try {
                val response = dataManager.userDetailsApi.updateAccountPassword(payload)
                DataState.Success(response.bodyAsText())
            } catch (e: ClientRequestException) {
                val errorMessage = extractErrorMessage(e.response)
                DataState.Error(Exception(errorMessage), null)
            } catch (e: IOException) {
                DataState.Error(Exception("Network error", e), null)
            } catch (e: ServerResponseException) {
                DataState.Error(Exception("Server error", e), null)
            }
        }
    }
}
