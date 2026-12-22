package com.alananasss.kittytune.ui.customize

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Brightness4
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.local.PlayerPreferences
import com.alananasss.kittytune.data.theme.ThemeStore
import com.alananasss.kittytune.data.theme.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WallpaperScreen(onBackClick: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val prefs = remember { PlayerPreferences(context) }
    val theme by currentTheme()
    var draft by remember(theme) { mutableStateOf(theme) }
    val file = prefs.getWallpaperFile()
    val look = rememberThemeLook(draft, file, MaterialTheme.colorScheme) { Wallpapers.file(context, file)?.readBytes() }
    val scope = rememberCoroutineScope()
    val s = MaterialTheme.colorScheme
    val wallpaper = theme.wallpaper

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val stored = withContext(Dispatchers.IO) { Wallpapers.import(context, uri) }
            if (stored == null) Toast.makeText(context, R.string.wallpaper_rejected, Toast.LENGTH_SHORT).show() else {
                prefs.setWallpaperFile(stored)
                withContext(Dispatchers.IO) { ThemeStore.prune(context) }
            }
        }
    }

    CustomizeScaffold(stringResource(R.string.wallpaper_title), onBackClick) {
        Column(
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(s.secondaryContainer).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            ThemePreview(look, Modifier.widthIn(max = 230.dp).shadow(12.dp, RoundedCornerShape(28.dp)).clip(RoundedCornerShape(28.dp)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton(Icons.Rounded.Image, stringResource(if (wallpaper != null) R.string.wallpaper_change else R.string.wallpaper_choose)) {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                if (wallpaper != null) {
                    val plain = ButtonDefaults.buttonColors(s.surfaceContainerLow, s.onSurface)
                    PillButton(Icons.Rounded.Delete, stringResource(R.string.wallpaper_remove), colors = plain) {
                        prefs.setWallpaperFile(null)
                        scope.launch(Dispatchers.IO) { ThemeStore.prune(context) }
                    }
                    PillButton(Icons.Rounded.Colorize, stringResource(R.string.wallpaper_match_colors), colors = plain) {
                        scope.launch {
                            val seed = withContext(Dispatchers.IO) { Wallpapers.file(context, prefs.getWallpaperFile())?.let { Wallpapers.seedOf(context, it) } }
                            if (seed != null) {
                                prefs.setDynamicTheme(false)
                                prefs.setTrackDynamicTheme(false)
                                prefs.setKeyColor(seed)
                                prefs.setColorStyle("TonalSpot")
                            }
                        }
                    }
                }
            }
        }

        if (wallpaper != null) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
                ControlGroup {
                    SliderRow(stringResource(R.string.wallpaper_blur), wallpaper.blur, 0..100, leading = { RowIcon(Icons.Rounded.BlurOn) }) { prefs.setWallpaperBlur(it) }
                    SliderRow(
                        stringResource(R.string.wallpaper_dim), wallpaper.dim, 0..90, leading = { RowIcon(Icons.Rounded.Brightness4) },
                        onDrag = { draft = theme.copy(wallpaper = wallpaper.copy(dim = it)) },
                    ) { prefs.setWallpaperDim(it) }
                    SliderRow(
                        stringResource(R.string.wallpaper_panels), wallpaper.panels, 20..100, leading = { RowIcon(Icons.Rounded.Opacity) },
                        onDrag = { draft = theme.copy(wallpaper = wallpaper.copy(panels = it)) },
                    ) { prefs.setWallpaperPanels(it) }
                }
                Text(
                    stringResource(R.string.wallpaper_panels_note), Modifier.padding(horizontal = 12.dp),
                    style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector) =
    ShapeIcon(icon, CircleShape, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
