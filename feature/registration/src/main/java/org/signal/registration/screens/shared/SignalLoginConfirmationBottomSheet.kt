/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.registration.screens.shared

import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.BottomSheets
import org.signal.core.ui.compose.Buttons
import org.signal.core.ui.compose.dismissWithAnimation
import org.signal.registration.R

/**
 * Reusable modal bottom sheet confirming that the user has saved their Signal Login credentials
 * before proceeding to verification.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SignalLoginConfirmationBottomSheet(
  @StringRes titleRes: Int,
  @StringRes bodyRes: Int,
  @StringRes primaryButtonRes: Int,
  @StringRes secondaryButtonRes: Int,
  sheetTestTag: String,
  primaryButtonTestTag: String,
  secondaryButtonTestTag: String,
  maxButtonWidth: Dp,
  onPrimaryClick: () -> Unit,
  onSecondaryClick: () -> Unit,
  onDismiss: () -> Unit
) {
  val sheetState = rememberModalBottomSheetState()
  val scope = rememberCoroutineScope()

  BottomSheets.BottomSheet(
    onDismissRequest = { sheetState.dismissWithAnimation(scope, onComplete = onDismiss) },
    sheetState = sheetState
  ) {
    SignalLoginConfirmationBottomSheetContent(
      titleRes = titleRes,
      bodyRes = bodyRes,
      primaryButtonRes = primaryButtonRes,
      secondaryButtonRes = secondaryButtonRes,
      sheetTestTag = sheetTestTag,
      primaryButtonTestTag = primaryButtonTestTag,
      secondaryButtonTestTag = secondaryButtonTestTag,
      maxButtonWidth = maxButtonWidth,
      onPrimaryClick = { sheetState.dismissWithAnimation(scope, onComplete = onPrimaryClick) },
      onSecondaryClick = { sheetState.dismissWithAnimation(scope, onComplete = onSecondaryClick) }
    )
  }
}

@Composable
internal fun SignalLoginConfirmationBottomSheetContent(
  @StringRes titleRes: Int,
  @StringRes bodyRes: Int,
  @StringRes primaryButtonRes: Int,
  @StringRes secondaryButtonRes: Int,
  sheetTestTag: String,
  primaryButtonTestTag: String,
  secondaryButtonTestTag: String,
  maxButtonWidth: Dp,
  onPrimaryClick: () -> Unit,
  onSecondaryClick: () -> Unit
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 24.dp)
      .padding(top = 24.dp, bottom = 16.dp)
      .testTag(sheetTestTag)
  ) {
    Image(
      painter = painterResource(R.drawable.image_signal_login_lock_checkmark),
      contentDescription = null,
      modifier = Modifier.size(96.dp)
    )

    Spacer(modifier = Modifier.height(24.dp))

    Text(
      text = stringResource(titleRes),
      style = MaterialTheme.typography.titleLarge,
      textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(12.dp))

    Text(
      text = stringResource(bodyRes),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center
    )

    Spacer(modifier = Modifier.height(36.dp))

    Buttons.LargeTonal(
      onClick = onPrimaryClick,
      colors = ButtonDefaults.filledTonalButtonColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
      ),
      modifier = Modifier
        .widthIn(max = maxButtonWidth)
        .fillMaxWidth()
        .testTag(primaryButtonTestTag)
    ) {
      Text(stringResource(primaryButtonRes))
    }

    TextButton(
      onClick = onSecondaryClick,
      modifier = Modifier
        .widthIn(max = maxButtonWidth)
        .fillMaxWidth()
        .testTag(secondaryButtonTestTag)
    ) {
      Text(stringResource(secondaryButtonRes))
    }
  }
}
