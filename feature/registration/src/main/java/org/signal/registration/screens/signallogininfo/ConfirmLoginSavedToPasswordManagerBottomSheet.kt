/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.registration.screens.signallogininfo

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.Previews
import org.signal.registration.R
import org.signal.registration.screens.shared.SignalLoginConfirmationBottomSheet
import org.signal.registration.screens.shared.SignalLoginConfirmationBottomSheetContent
import org.signal.registration.test.TestTags

/**
 * Sheet shown once the password manager has taken the user's Signal Login, warning them that they're about to be asked
 * to fill it back in so we can check it really got stored.
 */
@Composable
fun ConfirmLoginSavedToPasswordManagerBottomSheet(
  maxButtonWidth: Dp,
  onConfirm: () -> Unit,
  onSeeLoginInfoAgain: () -> Unit,
  onDismiss: () -> Unit
) {
  SignalLoginConfirmationBottomSheet(
    titleRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_your_login_info_is_saved,
    bodyRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_that_your_login_info_was_saved,
    primaryButtonRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_login_info,
    secondaryButtonRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__see_login_info_again,
    sheetTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_SHEET,
    primaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_CONFIRM_BUTTON,
    secondaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_SEE_LOGIN_INFO_AGAIN_BUTTON,
    maxButtonWidth = maxButtonWidth,
    onPrimaryClick = onConfirm,
    onSecondaryClick = onSeeLoginInfoAgain,
    onDismiss = onDismiss
  )
}

@Preview
@Composable
private fun ConfirmLoginSavedToPasswordManagerBottomSheetPreview() {
  Previews.BottomSheetPreview {
    SignalLoginConfirmationBottomSheetContent(
      titleRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_your_login_info_is_saved,
      bodyRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_that_your_login_info_was_saved,
      primaryButtonRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__confirm_login_info,
      secondaryButtonRes = R.string.ConfirmLoginSavedToPasswordManagerBottomSheet__see_login_info_again,
      sheetTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_SHEET,
      primaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_CONFIRM_BUTTON,
      secondaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_SEE_LOGIN_INFO_AGAIN_BUTTON,
      maxButtonWidth = 320.dp,
      onPrimaryClick = {},
      onSecondaryClick = {}
    )
  }
}
