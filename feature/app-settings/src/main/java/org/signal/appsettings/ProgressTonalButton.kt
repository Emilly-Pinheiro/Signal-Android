/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.appsettings

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import org.signal.core.ui.compose.Buttons

/**
 * A primary-container tonal button that swaps its label for a spinner while [inProgress], keeping the label's size so
 * the button doesn't jump. It can't be clicked while in progress.
 */
@Composable
internal fun ProgressTonalButton(
  text: String,
  onClick: () -> Unit,
  inProgress: Boolean,
  modifier: Modifier = Modifier,
  enabled: Boolean = true
) {
  Buttons.LargeTonalProgress(
    text = text,
    onClick = onClick,
    inProgress = inProgress,
    enabled = enabled,
    colors = ButtonDefaults.filledTonalButtonColors(
      containerColor = MaterialTheme.colorScheme.primaryContainer,
      contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ),
    spinnerColor = MaterialTheme.colorScheme.onPrimaryContainer,
    modifier = modifier
  )
}
