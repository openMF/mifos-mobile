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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mifos_mobile.feature.auth.generated.resources.Res
import mifos_mobile.feature.auth.generated.resources.feature_email_verification_change_email
import mifos_mobile.feature.auth.generated.resources.feature_email_verification_code_label
import mifos_mobile.feature.auth.generated.resources.feature_email_verification_title
import mifos_mobile.feature.auth.generated.resources.feature_email_verification_validate
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.ui.tooling.preview.Preview
import org.koin.compose.viewmodel.koinViewModel
import org.mifos.mobile.core.designsystem.component.BasicDialogState
import org.mifos.mobile.core.designsystem.component.MifosBasicDialog
import org.mifos.mobile.core.designsystem.component.MifosButton
import org.mifos.mobile.core.designsystem.component.MifosOutlinedTextField
import org.mifos.mobile.core.designsystem.component.MifosScaffold
import org.mifos.mobile.core.designsystem.component.MifosTextFieldConfig
import org.mifos.mobile.core.designsystem.icon.MifosIcons
import org.mifos.mobile.core.designsystem.theme.DesignToken
import org.mifos.mobile.core.designsystem.theme.MifosMobileTheme
import org.mifos.mobile.core.designsystem.theme.MifosTypography
import org.mifos.mobile.core.ui.component.MifosPoweredCard
import org.mifos.mobile.core.ui.component.MifosProgressIndicatorOverlay
import org.mifos.mobile.core.ui.utils.EventsEffect
import org.mifos.mobile.core.ui.utils.ScreenUiState
import org.mifos.mobile.feature.auth.registration.MifosLogoHeader
import template.core.base.designsystem.theme.KptTheme

@Composable
internal fun EmailVerificationScreen(
    navigateToChangeEmail: () -> Unit,
    navigateToNextScreen: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EmailVerificationViewModel = koinViewModel(),
) {
    val state by viewModel.stateFlow.collectAsStateWithLifecycle()

    EventsEffect(viewModel.eventFlow) { event ->
        when (event) {
            is EmailVerificationEvent.NavigateToChangeEmail -> navigateToChangeEmail.invoke()
            is EmailVerificationEvent.NavigateToNext -> navigateToNextScreen.invoke()
        }
    }

    EmailVerificationDialogs(
        dialogState = state.dialogState,
        onDismissRequest = remember(viewModel) {
            { viewModel.trySendAction(EmailVerificationAction.DismissDialog) }
        },
    )

    EmailVerificationScreenContent(
        state = state,
        onAction = remember(viewModel) {
            { viewModel.trySendAction(it) }
        },
        modifier = modifier,
    )
}

@Composable
private fun EmailVerificationDialogs(
    dialogState: EmailVerificationState.DialogState?,
    onDismissRequest: () -> Unit,
) {
    when (dialogState) {
        is EmailVerificationState.DialogState.Error -> MifosBasicDialog(
            visibilityState = BasicDialogState.Shown(
                message = dialogState.message,
            ),
            onDismissRequest = onDismissRequest,
        )

        null -> Unit
    }
}

@Composable
internal fun EmailVerificationScreenContent(
    state: EmailVerificationState,
    onAction: (EmailVerificationAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val keyboardController = LocalSoftwareKeyboardController.current

    MifosScaffold(
        bottomBar = {
            Surface {
                MifosPoweredCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                )
            }
        },
    ) {
        when (state.uiState) {
            ScreenUiState.Success -> {
                Column(
                    modifier = modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures { keyboardController?.hide() } }
                        .verticalScroll(rememberScrollState())
                        .padding(KptTheme.spacing.md)
                        .statusBarsPadding(),
                    verticalArrangement = Arrangement.spacedBy(KptTheme.spacing.sm),
                ) {
                    MifosLogoHeader()

                    Spacer(modifier = Modifier.height(KptTheme.spacing.sm))

                    Text(
                        text = stringResource(Res.string.feature_email_verification_title),
                        style = MifosTypography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = KptTheme.colorScheme.onBackground,
                    )

                    if (state.email.isNotBlank()) {
                        Text(
                            text = state.email,
                            style = MifosTypography.bodyMedium,
                            color = KptTheme.colorScheme.secondary,
                        )
                    }

                    Spacer(modifier = Modifier.height(KptTheme.spacing.xs))

                    MifosOutlinedTextField(
                        value = state.validationCode,
                        onValueChange = {
                            onAction(EmailVerificationAction.OnValidationCodeChange(it))
                        },
                        label = stringResource(Res.string.feature_email_verification_code_label),
                        modifier = Modifier.fillMaxWidth(),
                        shape = KptTheme.shapes.medium,
                        textStyle = MifosTypography.bodyLarge,
                        config = MifosTextFieldConfig(
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            isError = state.validationCodeError != null,
                            errorText = state.validationCodeError?.let { stringResource(it) },
                            trailingIcon = if (state.validationCodeError != null) {
                                {
                                    Icon(
                                        imageVector = MifosIcons.ErrorCircle,
                                        contentDescription = "Error",
                                        tint = KptTheme.colorScheme.error,
                                    )
                                }
                            } else {
                                null
                            },
                        ),
                    )

                    Spacer(modifier = Modifier.height(KptTheme.spacing.md))

                    MifosButton(
                        onClick = { onAction(EmailVerificationAction.OnValidateClick) },
                        enabled = state.isValidateButtonEnabled,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(DesignToken.sizes.inputHeight),
                        shape = KptTheme.shapes.medium,
                    ) {
                        Text(
                            text = stringResource(Res.string.feature_email_verification_validate),
                            style = MifosTypography.titleMedium,
                        )
                    }

                    Spacer(modifier = Modifier.height(KptTheme.spacing.xs))

                    Text(
                        text = stringResource(Res.string.feature_email_verification_change_email),
                        style = MifosTypography.bodySmall,
                        color = KptTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .clickable { onAction(EmailVerificationAction.OnChangeEmailClick) }
                            .padding(KptTheme.spacing.xs),
                    )
                }

                if (state.showOverlay) {
                    MifosProgressIndicatorOverlay()
                }
            }

            else -> Unit
        }
    }
}

@Preview
@Composable
private fun EmailVerificationScreenPreview() {
    MifosMobileTheme {
        EmailVerificationScreenContent(
            state = EmailVerificationState(),
            onAction = {},
        )
    }
}
