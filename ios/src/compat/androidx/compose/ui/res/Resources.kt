package androidx.compose.ui.res

import android.content.Strings
import androidx.compose.runtime.Composable

@Composable
fun stringResource(id: Int): String = Strings.text(id)

@Composable
fun stringResource(id: Int, vararg formatArgs: Any): String = Strings.text(id).format(*formatArgs)
