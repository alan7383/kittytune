package com.alananasss.kittytune.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.SaleLabel
import com.alananasss.kittytune.data.SaleLabels
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.domain.Track

/** A small mark on the row of a track its artist sells, or that was bought. As quiet as the heart of a liked one. */
@Composable
fun SaleMark(track: Track) {
    val context = LocalContext.current
    val shown = remember { PlayerPreferences(context).getPanelSupportShown() }
    if (!shown || track.id <= 0L || !(track.source.isNullOrEmpty() || track.source == "soundcloud")) return
    LaunchedEffect(track.id, SaleLabels.round) { SaleLabels.request(track.id) }
    SaleMark(SaleLabels.of(track.id) ?: return)
}

@Composable
internal fun SaleMark(label: SaleLabel) {
    val owned = label == SaleLabel.OWNED
    Icon(
        if (owned) Icons.Rounded.ShoppingBag else Icons.Rounded.Sell,
        contentDescription = str(if (owned) "sale_owned" else "sale_available"),
        tint = if (owned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp).size(12.dp),
    )
}
