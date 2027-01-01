package com.alananasss.kittytune.ui.alarm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.alananasss.kittytune.domain.Track

internal fun Modifier.trackTextInput(): Modifier = this
internal object AlarmLibrary { fun source(track: Track): Any? = null }

/** No menu leads here on iOS. */
@Composable
fun AndroidAlarmsScreen(onBackClick: () -> Unit) { LaunchedEffect(Unit) { onBackClick() } }
