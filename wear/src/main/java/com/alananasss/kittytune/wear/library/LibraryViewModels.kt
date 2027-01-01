package com.alananasss.kittytune.wear.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.alananasss.kittytune.wear.common.WearPlaylist
import com.alananasss.kittytune.wear.common.WearTrack
import com.alananasss.kittytune.wear.common.WearTracksRequest
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    /** Null while nothing has ever been read. */
    val playlists: List<WearPlaylist>? = null,
    val isLoading: Boolean = true,
    val error: LibraryError? = null,
)

class LibraryViewModel(private val repository: LibraryRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(LibraryUiState(repository.playlists.value))
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()
    private var job: Job? = null

    init {
        viewModelScope.launch { repository.playlists.collect { list -> _uiState.update { it.copy(playlists = list) } } }
        refresh()
    }

    fun refresh() {
        if (job?.isActive == true) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        job = viewModelScope.launch {
            val error = repository.refresh()
            _uiState.update { it.copy(isLoading = false, error = error) }
        }
    }
}

data class PlaylistUiState(
    val playlist: WearPlaylist,
    val tracks: List<WearTrack> = emptyList(),
    val total: Int = playlist.trackCount,
    val isLoading: Boolean = true,
    val error: LibraryError? = null,
) {
    val isComplete: Boolean get() = !isLoading && error == null && tracks.size >= total
}

class PlaylistViewModel(playlist: WearPlaylist, private val repository: LibraryRepository) : ViewModel() {
    private val _uiState = MutableStateFlow(PlaylistUiState(playlist))
    val uiState: StateFlow<PlaylistUiState> = _uiState.asStateFlow()
    private var job: Job? = null
    private var read = 0

    init {
        loadMore()
    }

    /** Reads the next page: at first, when the end of the list comes near, and to try again after an error. */
    fun loadMore() {
        val state = _uiState.value
        if (job?.isActive == true || state.isComplete) return
        _uiState.update { it.copy(isLoading = true, error = null) }
        job = viewModelScope.launch {
            val (page, error) = readFromPhone { repository.tracks(WearTracksRequest(state.playlist.id, read)) }
            read += page?.tracks?.size ?: 0
            _uiState.update {
                it.copy(
                    tracks = it.tracks + page?.tracks.orEmpty(),
                    // A page with nothing in it is the end, whatever the count said.
                    total = if (page == null) it.total else if (page.tracks.isEmpty()) it.tracks.size else page.total,
                    isLoading = false, error = error,
                )
            }
        }
    }
}
