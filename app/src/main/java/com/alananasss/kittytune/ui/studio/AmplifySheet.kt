@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.studio

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.upload.UploadPanel
import com.alananasss.kittytune.data.studio.Amplify
import com.alananasss.kittytune.data.studio.AmplifyCredits
import com.alananasss.kittytune.data.studio.StudioPlan

internal const val AMPLIFY_PLANS_URL = "https://checkout.soundcloud.com/you/subscriptions/artist"

internal val Amplify.icon: ImageVector
    get() = when (this) {
        Amplify.NONE, Amplify.AVAILABLE -> Icons.Rounded.Campaign
        Amplify.PENDING -> Icons.Rounded.HourglassTop
        Amplify.ACTIVE -> Icons.Rounded.TrendingUp
        Amplify.COMPLETE -> Icons.Rounded.CheckCircle
        Amplify.NOT_ELIGIBLE -> Icons.Rounded.Block
    }

@Composable
internal fun Amplify.label(): String = when (this) {
    Amplify.NONE, Amplify.AVAILABLE -> str("amplify_track")
    Amplify.PENDING -> str("amplify_pending")
    Amplify.ACTIVE -> str("amplify_active")
    Amplify.COMPLETE -> str("amplify_complete")
    Amplify.NOT_ELIGIBLE -> str("amplify_not_eligible")
}

@Composable
private fun Amplify.explained(): String = when (this) {
    Amplify.NONE, Amplify.AVAILABLE -> str("amplify_what")
    Amplify.PENDING -> str("amplify_pending_desc")
    Amplify.ACTIVE -> str("amplify_active_desc")
    Amplify.COMPLETE -> str("amplify_complete_desc")
    Amplify.NOT_ELIGIBLE -> str("amplify_not_eligible_desc")
}

@Composable
internal fun creditsLabel(credits: AmplifyCredits): String = when {
    credits.total == null -> str("amplify_credits_unlimited")
    credits.left <= 0 -> str("amplify_credits_none")
    else -> str("amplify_credits", credits.left, credits.total)
}

/** Days, then hours, that an amplified track still has. */
@Composable
internal fun amplifyLeft(ms: Long): String {
    val hours = (ms / 3_600_000L).coerceAtLeast(1)
    return if (hours >= 24) str("amplify_days_left", hours / 24) else str("amplify_hours_left", hours)
}

/**
 * What Amplify is, or where the track is with it. [onAmplify] is there when the track can be amplified now: a plan
 * without it is sent to SoundCloud's plans instead, since only SoundCloud can sell one.
 */
@Composable
internal fun AmplifyDialog(
    state: Amplify, leftMs: Long, plan: StudioPlan, credits: AmplifyCredits?, busy: Boolean,
    onAmplify: (() -> Unit)?, onPlans: () -> Unit, onClose: () -> Unit,
) {
    val offered = state == Amplify.AVAILABLE || state == Amplify.NONE
    UploadPanel("", onClose, width = 480.dp) {
        Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(80.dp).clip(MaterialShapes.Cookie9Sided.toShape()).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(state.icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(38.dp))
            }
            Spacer(Modifier.height(16.dp))
            Text(if (offered) str("amplify_what_title") else state.label(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(8.dp))
            Text(state.explained(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
            if (state == Amplify.ACTIVE && leftMs > 0) {
                Spacer(Modifier.height(12.dp))
                StudioBadge(amplifyLeft(leftMs))
            }
            if (offered) {
                Spacer(Modifier.height(16.dp))
                StudioGroup(
                    listOf(
                        { shape -> AmplifyFact(shape, str("amplify_eligible_title"), str("amplify_eligible")) },
                        { shape -> AmplifyFact(shape, str("amplify_how_title"), str("amplify_how")) },
                    ),
                )
            }
            if (credits != null) {
                Spacer(Modifier.height(12.dp))
                StudioBadge(creditsLabel(credits))
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = hapticAction(HapticKind.UI, onClose), shapes = ButtonDefaults.shapes()) { Text(str("btn_close")) }
                if (state == Amplify.AVAILABLE && plan == StudioPlan.FREE) {
                    Button(onClick = hapticAction(HapticKind.UI, onPlans), shapes = ButtonDefaults.shapes()) { Text(str("amplify_see_plans"), fontWeight = FontWeight.Bold) }
                } else if (state == Amplify.AVAILABLE && onAmplify != null) {
                    Button(onClick = hapticAction(HapticKind.UI, onAmplify), enabled = !busy && (credits == null || credits.left > 0), shapes = ButtonDefaults.shapes()) {
                        if (busy) LoadingIndicator(Modifier.size(24.dp)) else Text(str("amplify_track"), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AmplifyFact(shape: androidx.compose.ui.graphics.Shape, title: String, body: String) {
    StudioBlock(shape) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
