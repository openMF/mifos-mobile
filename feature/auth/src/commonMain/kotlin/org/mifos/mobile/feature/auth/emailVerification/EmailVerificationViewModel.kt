/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
package org.mifos.mobile.feature.auth.emailVerification

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import io.ktor.client.plugins.ServerResponseException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mifos_mobile.core.ui.generated.resources.internal_server_error
import mifos_mobile.feature.auth.generated.resources.Res
import mifos_mobile.feature.auth.generated.resources.feature_email_verification_code_required_error
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.mifos.mobile.core.common.DataState
import org.mifos.mobile.core.data.repository.UserAuthRepository
import org.mifos.mobile.core.ui.utils.BaseViewModel
import org.mifos.mobile.core.ui.utils.ScreenUiState
import mifos_mobile.core.ui.generated.resources.Res as UiRes

internal class EmailVerificationViewModel(
    private val userAuthRepositoryImpl: UserAuthRepository,
    savedStateHandle: SavedStateHandle,
) : BaseViewModel<EmailVerificationState, EmailVerificationEvent, EmailVerificationAction>(
    initialState = EmailVerificationState(),
) {

    private var validationJob: Job? = null

    init {
        val route = savedStateHandle.toRoute<EmailVerificationNavigation>()
        mutableStateFlow.update {
            it.copy(email = route.email.orEmpty())
        }
    }

    override fun handleAction(action: EmailVerificationAction) {
        when (action) {
            is EmailVerificationAction.OnValidationCodeChange -> {
                handleValidationCodeChange(action.validationCode)
            }

            is EmailVerificationAction.OnValidateClick -> handleValidateClick()

            is EmailVerificationAction.OnChangeEmailClick -> {
                sendEvent(EmailVerificationEvent.NavigateToChangeEmail)
            }

            is EmailVerificationAction.DismissDialog -> dismissDialog()

            is EmailVerificationAction.Internal.ReceiveConfirmResult -> {
                handleConfirmResult(action.result)
            }
        }
    }

    private fun handleValidationCodeChange(code: String) {
        mutableStateFlow.update {
            it.copy(
                validationCode = code,
                validationCodeError = null,
            )
        }

        debounceValidation {
            val error = validateCode(code)
            mutableStateFlow.update {
                it.copy(validationCodeError = error)
            }
        }
    }

    private fun validateCode(code: String): StringResource? {
        return if (code.isBlank()) {
            Res.string.feature_email_verification_code_required_error
        } else {
            null
        }
    }

    private fun handleValidateClick() {
        val trimmedCode = state.validationCode.trim()
        val error = validateCode(trimmedCode)
        mutableStateFlow.update {
            it.copy(
                validationCode = trimmedCode,
                validationCodeError = error,
            )
        }

        if (error == null && !state.showOverlay) {
            verifyEmailCode(trimmedCode)
        }
    }

    private fun verifyEmailCode(validationCode: String) {
        mutableStateFlow.update { it.copy(showOverlay = true) }
        viewModelScope.launch {
            val result = userAuthRepositoryImpl.confirmClientUser(
                externalAuthenticationToken = validationCode,
            )
            sendAction(EmailVerificationAction.Internal.ReceiveConfirmResult(result))
        }
    }

    private fun handleConfirmResult(result: DataState<String>) {
        viewModelScope.launch {
            when (result) {
                is DataState.Success -> {
                    mutableStateFlow.update {
                        it.copy(
                            showOverlay = false,
                            dialogState = null,
                        )
                    }
                    sendEvent(EmailVerificationEvent.NavigateToNext)
                }

                is DataState.Error -> {
                    val errorMsg = if (result.exception.cause is ServerResponseException) {
                        getString(UiRes.string.internal_server_error)
                    } else {
                        result.message
                    }
                    mutableStateFlow.update {
                        it.copy(
                            showOverlay = false,
                            dialogState = EmailVerificationState.DialogState.Error(errorMsg),
                        )
                    }
                }

                DataState.Loading -> {
                    mutableStateFlow.update { it.copy(showOverlay = true) }
                }
            }
        }
    }

    private fun dismissDialog() {
        mutableStateFlow.update {
            it.copy(dialogState = null)
        }
    }

    private fun debounceValidation(validation: suspend () -> Unit) {
        validationJob?.cancel()
        validationJob = viewModelScope.launch {
            delay(300)
            validation()
        }
    }
}

internal data class EmailVerificationState(
    val email: String = "",
    val validationCode: String = "",
    val validationCodeError: StringResource? = null,
    val dialogState: DialogState? = null,
    val uiState: ScreenUiState = ScreenUiState.Success,
    val showOverlay: Boolean = false,
) {
    sealed interface DialogState {
        data class Error(val message: String) : DialogState
    }

    val isValidateButtonEnabled: Boolean
        get() = validationCode.isNotBlank()
}

internal sealed interface EmailVerificationAction {
    data class OnValidationCodeChange(val validationCode: String) : EmailVerificationAction
    data object OnValidateClick : EmailVerificationAction
    data object OnChangeEmailClick : EmailVerificationAction
    data object DismissDialog : EmailVerificationAction

    sealed interface Internal : EmailVerificationAction {
        data class ReceiveConfirmResult(val result: DataState<String>) : Internal
    }
}

internal sealed interface EmailVerificationEvent {
    data object NavigateToChangeEmail : EmailVerificationEvent
    data object NavigateToNext : EmailVerificationEvent
}
