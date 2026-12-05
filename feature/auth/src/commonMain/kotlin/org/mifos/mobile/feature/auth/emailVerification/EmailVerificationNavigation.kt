/*
 * Copyright 2026 Mifos Initiative
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 *
 * See https://github.com/openMF/mobile-mobile/blob/master/LICENSE.md
 */
@file:Suppress("MatchingDeclarationName")

package org.mifos.mobile.feature.auth.emailVerification

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import kotlinx.serialization.Serializable
import org.mifos.mobile.core.ui.composableWithStayTransitions

@Serializable
data class EmailVerificationRoute(
    val email: String? = null,
)

fun NavController.navigateToEmailVerificationScreen(
    email: String? = null,
    navOptions: NavOptions? = null,
) {
    this.navigate(EmailVerificationRoute(email = email), navOptions)
}

fun NavGraphBuilder.emailVerificationDestination(
    navigateToChangeEmail: () -> Unit,
    navigateToNextScreen: () -> Unit,
) {
    composableWithStayTransitions<EmailVerificationRoute> {
        EmailVerificationScreen(
            navigateToChangeEmail = navigateToChangeEmail,
            navigateToNextScreen = navigateToNextScreen,
        )
    }
}
