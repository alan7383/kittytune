package com.alananasss.kittytune.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction

/** The orders of the library that can be chosen. Each is a [LibrarySortOption] and the way it runs. */
internal enum class LibrarySort(val label: String, val icon: ImageVector, val option: LibrarySortOption, val descending: Boolean = true) {
    ADDED("sort_recently_added", Icons.Rounded.ArrowDownward, LibrarySortOption.RECENTS),
    FIRST_ADDED("sort_first_added", Icons.Rounded.ArrowUpward, LibrarySortOption.RECENTS, descending = false),
    UPDATED("lib_sort_updated", Icons.Rounded.Update, LibrarySortOption.UPDATED),
    TITLE("sort_title_az", Icons.Rounded.SortByAlpha, LibrarySortOption.ALPHABETICAL),
    ARTIST("sort_artist_az", Icons.Rounded.Person, LibrarySortOption.CREATOR),
    MANUAL("lib_sort_manual", Icons.Rounded.SwapVert, LibrarySortOption.MANUAL),
    ;

    companion object {
        /** Stations are remade every day and artists have but a name: those lists offer only what tells their rows apart. */
        fun offered(filter: LibraryFilter?): List<LibrarySort> = entries.filter {
            when (filter) {
                LibraryFilter.STATIONS -> it != UPDATED && it != MANUAL
                LibraryFilter.ARTISTS -> it != UPDATED && it != ARTIST && it != MANUAL
                else -> true
            }
        }

        /** The one in force, as [filter] shows it: an order it does not offer comes down to the nearest one. */
        fun of(option: LibrarySortOption, descending: Boolean, filter: LibraryFilter?): LibrarySort {
            val chosen = when (option) {
                LibrarySortOption.RECENTS, LibrarySortOption.DATE_ADDED -> if (descending) ADDED else FIRST_ADDED
                else -> entries.first { it.option == option }
            }
            return when {
                chosen in offered(filter) -> chosen
                chosen == ARTIST -> TITLE
                else -> ADDED
            }
        }
    }
}

/** Chooses the order of the library. The user's own order opens the mode that moves the cards. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LibrarySortMenu(current: LibrarySort, filter: LibraryFilter?, onChoose: (LibrarySort) -> Unit, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    KittyModalBottomSheet(onDismissRequest = onDismiss, containerColor = scheme.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Text(
                str("lib_sort_title"),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
            )
            LibrarySort.offered(filter).forEach { sort ->
                val chosen = sort == current
                Surface(
                    selected = chosen,
                    onClick = hapticAction(HapticKind.UI) { onChoose(sort); onDismiss() },
                    shape = RoundedCornerShape(if (chosen) 28.dp else 16.dp),
                    color = if (chosen) scheme.primaryContainer else Color.Transparent,
                    contentColor = if (chosen) scheme.onPrimaryContainer else scheme.onSurface,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).background(if (chosen) scheme.primary else scheme.surfaceContainerHighest, MaterialShapes.Cookie9Sided.toShape()),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(sort.icon, contentDescription = null, tint = if (chosen) scheme.onPrimary else scheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(
                            str(sort.label),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        if (chosen) Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
