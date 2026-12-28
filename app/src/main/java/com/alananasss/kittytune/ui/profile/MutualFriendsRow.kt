package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Diversity3
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.account.MutualFriends
import com.alananasss.kittytune.data.account.mutualFriends
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioCover
import kotlinx.coroutines.CancellationException

/** The list of people who follow someone and whom one follows, next to "followers" and "followings". */
internal const val FRIENDS = "friends"

internal fun userListTitle(type: String, mine: Boolean): String = str(
    when (type) {
        "followers" -> "profile_followers"
        FRIENDS -> if (mine) "friends_title" else "friends_mutual_title"
        else -> "profile_followings"
    }
)

/** At the top of one's own followings: those of them who follow back. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun TrueFriendsRow(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    StudioBlock(RoundedCornerShape(24.dp), modifier.padding(horizontal = 16.dp, vertical = 6.dp), padding = 12.dp, color = MaterialTheme.colorScheme.secondaryContainer, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(MaterialTheme.colorScheme.onSecondaryContainer, MaterialShapes.Cookie9Sided.toShape()), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Diversity3, null, tint = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(14.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(str("friends_title"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(str("friends_sub"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

/** On someone else's profile: who, among the people one follows, follows them too. Nothing when nobody does. */
@Composable
internal fun FollowedByFriends(userId: Long, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    var friends by remember(userId) { mutableStateOf<MutualFriends?>(null) }
    LaunchedEffect(userId) {
        friends = try {
            RetrofitClient.create(com.alananasss.kittytune.KittyTuneApp.instance).mutualFriends(userId, size = 3)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
    friends?.takeIf { it.users.isNotEmpty() }?.let { FollowedByLine(it, onOpen, modifier) }
}

internal fun followedBy(friends: MutualFriends): String {
    val names = friends.users.map { it.username.orEmpty() }
    return when {
        names.size == 1 && friends.total <= 1 -> str("friends_followed_by_one", names[0])
        names.size == 1 -> str("friends_followed_by_more", names[0], friends.total - 1)
        friends.total <= 2 -> str("friends_followed_by_two", names[0], names[1])
        else -> str("friends_followed_by_more", names[0] + ", " + names[1], friends.total - 2)
    }
}

@Composable
internal fun FollowedByLine(friends: MutualFriends, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    StudioBlock(CircleShape, modifier, padding = 8.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                friends.users.take(3).forEach { friend ->
                    Box(Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape).padding(2.dp)) { StudioCover(friend.avatarUrl, 32.dp, CircleShape) }
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(followedBy(friends), style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
        }
    }
}
