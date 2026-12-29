package com.alananasss.kittytune.ui.widget

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.alananasss.kittytune.MainActivity
import com.alananasss.kittytune.R

/**
 * Material 3 Expressive search bar widget combining a tonal search pill, an optional quick
 * Likes shortcut squircle, and a Cookie9Sided KittyTune home emblem.
 */
class SearchWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    companion object {
        private val KEY_ACTION = ActionParameters.Key<String>(LikesWidget.ACTION_KEY)

        private fun openLikesAction() = actionStartActivity(
            MainActivity::class.java,
            actionParametersOf(KEY_ACTION to LikesWidget.ACTION_TRACK_LIKES),
        )
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            GlanceTheme {
                SearchContent()
            }
        }
    }

    @Composable
    private fun SearchContent() {
        val context = LocalContext.current
        val size: DpSize = LocalSize.current
        val width = size.width
        val height = size.height

        val outerCorner = if (Build.VERSION.SDK_INT >= 31) minOf(32.dp, height / 2f) else 26.dp
        val pillHeight = (height - 16.dp).coerceIn(40.dp, 52.dp)
        val showLikesShortcut = width >= 265.dp

        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(outerCorner)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Tonal search bar pill opening KittyTune search
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height(pillHeight)
                    .background(GlanceTheme.colors.secondaryContainer)
                    .cornerRadius(pillHeight / 2f)
                    .clickable(actionRunCallback<OpenSearchAction>())
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_search_widget),
                    contentDescription = context.getString(R.string.widget_search_desc),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSecondaryContainer),
                    modifier = GlanceModifier.size(20.dp),
                )
                Spacer(GlanceModifier.width(12.dp))
                Text(
                    text = context.getString(R.string.widget_search_hint),
                    style = TextStyle(
                        color = GlanceTheme.colors.onSecondaryContainer,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }

            if (showLikesShortcut) {
                Spacer(GlanceModifier.width(8.dp))
                Box(
                    modifier = GlanceModifier
                        .size(pillHeight)
                        .background(GlanceTheme.colors.tertiaryContainer)
                        .cornerRadius(16.dp)
                        .clickable(openLikesAction()),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_heart_white),
                        contentDescription = context.getString(R.string.widget_liked_tracks_name),
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onTertiaryContainer),
                        modifier = GlanceModifier.size(19.dp),
                    )
                }
            }

            Spacer(GlanceModifier.width(8.dp))

            // Cookie9Sided primary emblem opening KittyTune Home
            Box(
                modifier = GlanceModifier
                    .size(pillHeight)
                    .clickable(actionRunCallback<OpenAppAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    provider = ImageProvider(R.drawable.widget_expressive_cookie),
                    contentDescription = context.getString(R.string.widget_default_title),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                    modifier = GlanceModifier.fillMaxSize(),
                )
                Image(
                    provider = ImageProvider(R.drawable.ic_kittytune_logo_tight),
                    contentDescription = context.getString(R.string.widget_default_title),
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimary),
                    modifier = GlanceModifier.size(width = 22.dp, height = 15.dp),
                )
            }
        }
    }
}
