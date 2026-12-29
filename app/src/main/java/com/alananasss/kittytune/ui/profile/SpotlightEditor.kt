package com.alananasss.kittytune.ui.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.SaveSpotlightRequest
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.domain.SpotlightItem
import com.alananasss.kittytune.ui.player.GRAPHQL
import com.alananasss.kittytune.ui.player.child
import com.alananasss.kittytune.ui.player.text
import com.alananasss.kittytune.ui.studio.StudioBlock
import com.alananasss.kittytune.ui.studio.StudioChip
import com.alananasss.kittytune.ui.studio.StudioCover
import com.alananasss.kittytune.ui.studio.StudioNotice
import com.alananasss.kittytune.ui.upload.UploadPanel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class SpotlightTab(val label: String) { TRACKS("profile_tab_tracks"), ALBUMS("profile_tab_albums"), PLAYLISTS("spotlight_tab_playlists") }

internal class SpotlightPage(val items: List<SpotlightItem>, val next: String?)

internal interface SpotlightSource {
    /** How many things the plan lets pin; 0 on a free account. */
    suspend fun limit(): Int?
    suspend fun pinned(): List<SpotlightItem>?
    suspend fun own(tab: SpotlightTab, next: String?): SpotlightPage?
    suspend fun save(items: List<SpotlightItem>): Boolean
}

internal val SpotlightItem.urn: String
    get() = track?.let { "soundcloud:tracks:${it.id}" } ?: "soundcloud:playlists:${playlist?.id}"
private val SpotlightItem.name: String get() = track?.title ?: playlist?.title.orEmpty()
private val SpotlightItem.cover: String? get() = track?.fullResArtwork ?: playlist?.fullResArtwork

/** Reads and saves the Spotlight with the requests of SoundCloud's own app. */
internal class SoundCloudSpotlight(private val api: SoundCloudApi, private val userId: Long) : SpotlightSource {
    override suspend fun limit(): Int? = attempt {
        api.postGraphQl(GRAPHQL, GraphQlRequest("Me", "query Me { me { spotlightLimit } }", emptyMap<String, Any>()))
            .child("data")?.child("me")?.text("spotlightLimit")?.toDoubleOrNull()?.toInt()
    }

    override suspend fun pinned(): List<SpotlightItem>? = attempt { api.getMySpotlight().collection.spotlightItems() }

    override suspend fun own(tab: SpotlightTab, next: String?): SpotlightPage? = attempt {
        if (tab == SpotlightTab.TRACKS) {
            val page = if (next == null) api.getUserTracksMobile(userId) else api.getUserTracksMobileNextPage(next)
            SpotlightPage(page.collection.spotlightItems(), page.nextUrl)
        } else {
            val page = when {
                next != null -> api.getPlaylistPostsNextPage(next)
                tab == SpotlightTab.ALBUMS -> api.getUserAlbumsMobile(userId)
                else -> api.getUserPlaylistsMobile(userId)
            }
            SpotlightPage(page.collection.mapNotNull { post -> post.playlist?.toDomainPlaylist()?.let { SpotlightItem(playlist = it) } }, page.nextUrl)
        }
    }

    override suspend fun save(items: List<SpotlightItem>): Boolean =
        attempt { api.saveMySpotlight(SaveSpotlightRequest(items.map { it.urn })).isSuccessful } == true

    private suspend fun <T> attempt(call: suspend () -> T): T? = try {
        call()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

internal class SpotlightEditor(private val scope: CoroutineScope, private val source: SpotlightSource) {
    class Shelf {
        val items = mutableStateListOf<SpotlightItem>()
        var next by mutableStateOf<String?>(null)
        var loading by mutableStateOf(false)
        var loaded by mutableStateOf(false)
        var failed by mutableStateOf(false)
    }

    val pinned = mutableStateListOf<SpotlightItem>()
    private var saved: List<String> = emptyList()
    var limit by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(true)
        private set
    var failed by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set
    private val shelves = mutableStateMapOf<SpotlightTab, Shelf>()

    /** SoundCloud only lets paying artists pin. */
    val locked: Boolean get() = !loading && !failed && limit == 0
    val full: Boolean get() = pinned.size >= limit
    val changed: Boolean get() = pinned.map { it.urn } != saved
    // More than the plan allows, after going down a plan: something has to leave first.
    val canSave: Boolean get() = changed && !saving && pinned.size <= limit

    fun shelf(tab: SpotlightTab): Shelf = shelves[tab] ?: Shelf()

    fun load() {
        loading = true
        failed = false
        scope.launch {
            val allowed = source.limit()
            val now = if (allowed != null && allowed > 0) source.pinned() else emptyList()
            // Saving replaces the whole list: without knowing it, a save would unpin what could not be read.
            if (allowed == null || now == null) failed = true
            else {
                limit = allowed
                pinned.clear()
                pinned.addAll(now)
                saved = now.map { it.urn }
            }
            loading = false
        }
    }

    fun more(tab: SpotlightTab) {
        val shelf = shelves.getOrPut(tab) { Shelf() }
        if (shelf.loading || (shelf.loaded && shelf.next == null)) return
        shelf.loading = true
        shelf.failed = false
        scope.launch {
            val page = source.own(tab, shelf.next)
            if (page == null) shelf.failed = true
            else {
                val known = shelf.items.mapTo(HashSet()) { it.urn }
                shelf.items.addAll(page.items.filter { known.add(it.urn) })
                shelf.next = page.next
                shelf.loaded = true
            }
            shelf.loading = false
        }
    }

    fun isPinned(item: SpotlightItem) = pinned.any { it.urn == item.urn }

    fun toggle(item: SpotlightItem) {
        if (saving) return
        if (!pinned.removeAll { it.urn == item.urn } && !full) pinned.add(item)
    }

    fun move(index: Int, by: Int) {
        val to = index + by
        if (saving || index !in pinned.indices || to !in pinned.indices) return
        pinned.add(to, pinned.removeAt(index))
    }

    fun save(done: (List<SpotlightItem>?) -> Unit) {
        if (!canSave) return
        saving = true
        val chosen = pinned.toList()
        scope.launch {
            val taken = source.save(chosen)
            saving = false
            if (taken) saved = chosen.map { it.urn }
            done(chosen.takeIf { taken })
        }
    }
}

/** Where one's own Spotlight would be, while nothing is in it yet. */
@Composable
internal fun SpotlightInvite(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    StudioBlock(androidx.compose.foundation.shape.RoundedCornerShape(24.dp), modifier, padding = 14.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.PushPin, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(str("spotlight_edit_title"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(str("spotlight_edit_sub"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun SpotlightEditorPanel(userId: Long, onClose: () -> Unit, onSaved: (List<SpotlightItem>) -> Unit) {
    val scope = rememberCoroutineScope()
    val editor = remember(userId) { SpotlightEditor(scope, SoundCloudSpotlight(RetrofitClient.create(com.alananasss.kittytune.KittyTuneApp.instance), userId)).also { it.load() } }
    UploadPanel(str("spotlight_edit_title"), onClose, width = 600.dp) {
        SpotlightEditorContent(editor) { chosen ->
            Toaster.show(str(if (chosen == null) "spotlight_save_failed" else "spotlight_saved"))
            if (chosen != null) {
                onSaved(chosen)
                onClose()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ColumnScope.SpotlightEditorContent(editor: SpotlightEditor, onDone: (List<SpotlightItem>?) -> Unit) {
    when {
        editor.loading -> Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(56.dp)) }
        editor.failed -> StudioNotice(Icons.Rounded.CloudOff, str("spotlight_load_failed"), null, str("btn_retry"), editor::load)
        editor.locked -> StudioNotice(Icons.Rounded.Lock, str("spotlight_locked_title"), str("spotlight_locked_body"))
        else -> {
            var tab by remember { mutableStateOf(SpotlightTab.TRACKS) }
            LaunchedEffect(tab) { if (!editor.shelf(tab).loaded) editor.more(tab) }
            val shelf = editor.shelf(tab)
            LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                item(key = "pinned") { Heading(str("spotlight_pinned", editor.pinned.size, editor.limit)) }
                if (editor.pinned.isEmpty()) item(key = "empty") {
                    Text(str("spotlight_empty"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 8.dp))
                }
                itemsIndexed(editor.pinned, key = { _, item -> "pinned/" + item.urn }) { index, item ->
                    SpotlightRow(item, artistGroupShape(index, editor.pinned.size, outer = 24.dp), Modifier.animateItem()) {
                        IconButton(onClick = { editor.move(index, -1) }, enabled = index > 0, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.KeyboardArrowUp, str("spotlight_move_up"))
                        }
                        IconButton(onClick = { editor.move(index, 1) }, enabled = index < editor.pinned.lastIndex, shapes = IconButtonDefaults.shapes()) {
                            Icon(Icons.Rounded.KeyboardArrowDown, str("spotlight_move_down"))
                        }
                        IconButton(onClick = { editor.toggle(item) }, shapes = IconButtonDefaults.shapes()) { Icon(Icons.Rounded.Close, str("spotlight_unpin")) }
                    }
                }
                item(key = "tabs") {
                    Column {
                        Heading(str("spotlight_add"))
                        Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpotlightTab.entries.forEach { StudioChip(it == tab, str(it.label)) { tab = it } }
                        }
                    }
                }
                itemsIndexed(shelf.items, key = { _, item -> "own/" + item.urn }) { index, item ->
                    val on = editor.isPinned(item)
                    SpotlightRow(
                        item, artistGroupShape(index, shelf.items.size, outer = 24.dp),
                        onClick = if (on || !editor.full) ({ editor.toggle(item) }) else null,
                    ) {
                        Icon(
                            if (on) Icons.Rounded.Check else Icons.Rounded.Add, str(if (on) "spotlight_unpin" else "spotlight_pin"), Modifier.padding(12.dp),
                            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (editor.full) 0.38f else 1f),
                        )
                    }
                }
                item(key = "more") {
                    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                        when {
                            shelf.loading -> LoadingIndicator(Modifier.size(40.dp))
                            shelf.failed -> TextButton(onClick = { editor.more(tab) }, shapes = ButtonDefaults.shapes()) { Text(str("btn_retry")) }
                            shelf.next != null -> TextButton(onClick = { editor.more(tab) }, shapes = ButtonDefaults.shapes()) { Text(str("spotlight_more")) }
                            shelf.loaded && shelf.items.isEmpty() -> Text(str("spotlight_nothing_here"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(onClick = { editor.save(onDone) }, enabled = editor.canSave, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().height(56.dp)) {
                if (editor.saving) LoadingIndicator(Modifier.size(28.dp)) else Text(str("btn_save_changes"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun Heading(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))

@Composable
private fun SpotlightRow(item: SpotlightItem, shape: Shape, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, actions: @Composable () -> Unit) {
    StudioBlock(shape, modifier, padding = 8.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioCover(item.cover, 48.dp)
            Spacer(Modifier.width(12.dp))
            Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            actions()
        }
    }
}
