/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.registration.screens.signalloginmanualsave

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
 * Sheet shown once the user says they've recorded their Signal Login, warning them that they're about to be asked for
 * it and offering a way back to the keys if they aren't sure.
 */
@Composable
fun ConfirmLoginSavedBottomSheet(
  maxButtonWidth: Dp,
  onContinue: () -> Unit,
  onShowLoginInfoAgain: () -> Unit,
  onDismiss: () -> Unit
) {
  SignalLoginConfirmationBottomSheet(
    titleRes = R.string.ConfirmLoginSavedBottomSheet__confirm_your_login_info_is_saved,
    bodyRes = R.string.ConfirmLoginSavedBottomSheet__you_will_be_prompted_to_sign_in,
    primaryButtonRes = R.string.ConfirmLoginSavedBottomSheet__continue,
    secondaryButtonRes = R.string.ConfirmLoginSavedBottomSheet__show_login_info_again,
    sheetTestTag = TestTags.CONFIRM_LOGIN_SAVED_SHEET,
    primaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_CONTINUE_BUTTON,
    secondaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_SHOW_LOGIN_INFO_AGAIN_BUTTON,
    maxButtonWidth = maxButtonWidth,
    onPrimaryClick = onContinue,
    onSecondaryClick = onShowLoginInfoAgain,
    onDismiss = onDismiss
  )
}

@Preview
@Composable
private fun ConfirmLoginSavedBottomSheetPreview() {
  Previews.BottomSheetPreview {
    SignalLoginConfirmationBottomSheetContent(
      titleRes = R.string.ConfirmLoginSavedBottomSheet__confirm_your_login_info_is_saved,
      bodyRes = R.string.ConfirmLoginSavedBottomSheet__you_will_be_prompted_to_sign_in,
      primaryButtonRes = R.string.ConfirmLoginSavedBottomSheet__continue,
      secondaryButtonRes = R.string.ConfirmLoginSavedBottomSheet__show_login_info_again,
      sheetTestTag = TestTags.CONFIRM_LOGIN_SAVED_SHEET,
      primaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_CONTINUE_BUTTON,
      secondaryButtonTestTag = TestTags.CONFIRM_LOGIN_SAVED_SHOW_LOGIN_INFO_AGAIN_BUTTON,
      maxButtonWidth = 320.dp,
      onPrimaryClick = {},
      onSecondaryClick = {}
    )
  }
}
