package com.alananasss.kittytune.ui.common

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.AppIconSwitcher
import com.alananasss.kittytune.data.local.PlayerPreferences

/**
 * Dynamic Android launcher app-icon shortcuts mirroring SoundCloud's DefaultShortcutController:
 *  - Research / Search
 *  - Play Likes
 *  - Change App Icon
 *
 * All shortcuts bind to the currently active launcher <activity-alias> from [AppIconSwitcher]
 * so Pixel Launcher and third-party launchers continue to show them regardless of icon theme.
 */
object LauncherShortcuts {
    const val ID_SEARCH = "search"
    const val ID_PLAY_LIKES = "play_likes"
    const val ID_CHANGE_APP_ICON = "change_app_icon"

    const val ACTION_SHORTCUT_SEARCH = "com.alananasss.kittytune.action.SHORTCUT_SEARCH"
    const val ACTION_SHORTCUT_PLAY_LIKES = "com.alananasss.kittytune.action.SHORTCUT_PLAY_LIKES"
    const val ACTION_SHORTCUT_CHANGE_APP_ICON = "com.alananasss.kittytune.action.SHORTCUT_CHANGE_APP_ICON"

    fun activeLauncherClassName(context: Context, iconId: String? = null): String {
        val resolvedIconId = iconId ?: PlayerPreferences(context).getAppIconId()
        return "${context.packageName}.${AppIconSwitcher.aliasName(resolvedIconId)}"
    }

    fun activeLauncherComponent(context: Context, iconId: String? = null): ComponentName {
        return ComponentName(
            context.packageName,
            activeLauncherClassName(context, iconId),
        )
    }

    fun buildShortcuts(context: Context, iconId: String? = null): List<ShortcutInfoCompat> {
        val targetActivity = activeLauncherComponent(context, iconId)
        return listOf(
            ShortcutInfoCompat.Builder(context, ID_SEARCH)
                .setShortLabel(context.getString(R.string.shortcut_search))
                .setLongLabel(context.getString(R.string.shortcut_search_long))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_adaptive_shortcut_search))
                .setRank(0)
                .setActivity(targetActivity)
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_SEARCH
                        putExtra("open_search", true)
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build(),
            ShortcutInfoCompat.Builder(context, ID_PLAY_LIKES)
                .setShortLabel(context.getString(R.string.shortcut_play_likes))
                .setLongLabel(context.getString(R.string.shortcut_play_likes_long))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_adaptive_shortcut_likes))
                .setRank(1)
                .setActivity(targetActivity)
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_PLAY_LIKES
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build(),
            ShortcutInfoCompat.Builder(context, ID_CHANGE_APP_ICON)
                .setShortLabel(context.getString(R.string.shortcut_change_app_icon))
                .setLongLabel(context.getString(R.string.shortcut_change_app_icon_long))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_adaptive_shortcut_app_icon))
                .setRank(2)
                .setActivity(targetActivity)
                .setIntent(
                    Intent(context, MainActivity::class.java).apply {
                        action = ACTION_SHORTCUT_CHANGE_APP_ICON
                        addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    }
                )
                .build(),
        )
    }

    fun publish(context: Context, iconId: String? = null) {
        val appContext = context.applicationContext
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(appContext, buildShortcuts(appContext, iconId))
        }.getOrNull()
    }

    fun reportUsed(context: Context, shortcutId: String) {
        runCatching {
            ShortcutManagerCompat.reportShortcutUsed(context.applicationContext, shortcutId)
        }.getOrNull()
    }
}
