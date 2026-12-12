package io.nahhasio.client

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal actual fun Modifier.platformShelfWheel(onStep: (Float) -> Boolean): Modifier = this
