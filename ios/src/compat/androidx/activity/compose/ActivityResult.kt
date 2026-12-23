package androidx.activity.compose

import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

class ManagedActivityResultLauncher<I, O> internal constructor(private val contract: ActivityResultContract<I, O>, private val done: (O) -> Unit) {
    fun launch(input: I) = contract.launch(input, done)
}

@Composable
fun <I, O> rememberLauncherForActivityResult(contract: ActivityResultContract<I, O>, onResult: (O) -> Unit): ManagedActivityResultLauncher<I, O> {
    val latest = rememberUpdatedState(onResult)
    return remember { ManagedActivityResultLauncher(contract) { latest.value(it) } }
}
