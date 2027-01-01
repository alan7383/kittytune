package com.alananasss.kittytune.ui.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect

/** No menu leads here on iOS, which has no widgets of ours. */
@Composable
fun WidgetSettingsScreen(onNavigateToWidgetConfig: () -> Unit, onNavigateToPetSettings: () -> Unit, onBackClick: () -> Unit) { LaunchedEffect(Unit) { onBackClick() } }
