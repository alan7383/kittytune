package com.alananasss.kittytune.ui.account

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.data.account.AccountSwitch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The account's switches while a page shows them. A switch moves at once and stays usable while SoundCloud is told:
 * it only goes back if the change is refused. One that SoundCloud has not answered for cannot be moved.
 */
internal class AccountSettingsState(
    private val scope: CoroutineScope,
    private val read: suspend () -> Map<AccountSwitch, Boolean>,
    private val write: suspend (AccountSwitch, Boolean) -> Boolean?,
    private val refused: () -> Unit,
) {
    var values by mutableStateOf<Map<AccountSwitch, Boolean>>(emptyMap())
        private set
    var loading by mutableStateOf(false)
        private set
    private val sending = HashSet<AccountSwitch>()
    private var owner = 0L

    /** Some of them could not be read: the page offers to try again. */
    val incomplete: Boolean get() = !loading && values.size < AccountSwitch.entries.size

    /** Counts the changes made, so that an answer read before one never undoes it. */
    private val changes = HashMap<AccountSwitch, Int>()

    /** Shows what [account]'s switches were last time straight away, then reads them again. */
    fun open(account: Long) {
        owner = account
        if (lastOwner == account) values = last + values
        load()
    }

    fun load() {
        if (loading) return
        loading = true
        val before = HashMap(changes)
        scope.launch {
            try {
                val now = read()
                show(now.filterKeys { it !in sending && changes[it] == before[it] })
            } finally {
                loading = false
            }
        }
    }

    fun set(switch: AccountSwitch, on: Boolean) {
        val before = values[switch] ?: return
        if (before == on) return
        changes[switch] = (changes[switch] ?: 0) + 1
        show(mapOf(switch to on))
        // The change on its way picks up this one when it is done: they never overtake each other.
        if (!sending.add(switch)) return
        // Leaving the page must not lose the change.
        scope.launch {
            withContext(NonCancellable) {
                var kept = before
                try {
                    while (true) {
                        val wanted = values[switch] ?: break
                        if (wanted == kept) break
                        if (write(switch, wanted) != wanted) {
                            show(mapOf(switch to kept))
                            refused()
                            break
                        }
                        kept = wanted
                    }
                } finally {
                    sending.remove(switch)
                }
            }
        }
    }

    private fun show(some: Map<AccountSwitch, Boolean>) {
        values = values + some
        if (owner == 0L) return
        last = if (lastOwner == owner) last + some else values
        lastOwner = owner
    }

    private companion object {
        var lastOwner = 0L
        var last: Map<AccountSwitch, Boolean> = emptyMap()
    }
}
