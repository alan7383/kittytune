package com.alananasss.kittytune.ui.upload

import com.alananasss.kittytune.KittyTuneApp
import com.alananasss.kittytune.ui.player.text
import com.alananasss.kittytune.ui.player.child
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.alananasss.kittytune.core.Toaster
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.MusicManager
import com.alananasss.kittytune.data.TokenManager
import com.alananasss.kittytune.data.network.RetrofitClient
import com.alananasss.kittytune.data.network.getMePreferMobile
import com.alananasss.kittytune.data.upload.*
import com.alananasss.kittytune.domain.Track
import com.alananasss.kittytune.ui.profile.ProfileViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.net.URI
import java.util.*

/** [knownAccount] stands in for the signed-in one in tests. */
class UploadViewModel(knownAccount: UploadAccount? = null) {

    private val repo = UploadRepository()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    val isLoggedIn: Boolean
        get() = TokenManager(KittyTuneApp.instance).let { !it.isGuestMode() && !it.getAccessToken().isNullOrEmpty() }

    private val _uploadState = MutableStateFlow<UploadState>(UploadState.Idle)
    val uploadState = _uploadState.asStateFlow()

    var editingTrack by mutableStateOf<Track?>(null)
    var editingTrackId by mutableStateOf<Long?>(null)
    var editingTrackUrn by mutableStateOf<String?>(null)
    var existingArtworkUrl by mutableStateOf<String?>(null)
    val isEditMode: Boolean get() = editingTrackId != null
    var isSavingEdit by mutableStateOf(false)
    var isDeletingTrack by mutableStateOf(false)
    var showDeleteConfirmationDialog by mutableStateOf(false)

    /** An edited track as SoundCloud had it when the form was filled: only what differs from it is sent. */
    private var before by mutableStateOf<UploadMetadata?>(null)
    var isLoadingEdit by mutableStateOf(false)
        private set
    var editLoadFailed by mutableStateOf(false)
        private set

    val account = knownAccount ?: UploadAccount(scope, com.alananasss.kittytune.data.studio.ArtistStudioSource(RetrofitClient.create(KittyTuneApp.instance))) {
        repo.checkEligibility().getOrNull()?.takeIf { !it.canUpload }?.let { it.reasons.orEmpty() }
    }

    // Form fields
    var title by mutableStateOf("")
    var userPermalink by mutableStateOf("")
    var permalink by mutableStateOf("")
    var isPermalinkManuallyEdited by mutableStateOf(false)
    var artist by mutableStateOf("")

    var description by mutableStateOf("")
    var genre by mutableStateOf("")
    var tagInput by mutableStateOf("")
    var tags by mutableStateOf(listOf<String>())
    var privacy by mutableStateOf(TrackPrivacy.PUBLIC)
    var downloadable by mutableStateOf(false)
    var amplify by mutableStateOf(false)
    var feedable by mutableStateOf(false)
    var embeddable by mutableStateOf(true)
    var apiStreamable by mutableStateOf(true)
    var commentable by mutableStateOf(true)
    var revealComments by mutableStateOf(true)
    var revealStats by mutableStateOf(true)
    var caption by mutableStateOf("")
    var labelName by mutableStateOf("")
    var releaseDate by mutableStateOf("")
    var license by mutableStateOf(TrackLicense.ALL_RIGHTS_RESERVED)
    var isrc by mutableStateOf("")
    var iswc by mutableStateOf("")
    var publisher by mutableStateOf("")
    var composer by mutableStateOf("")
    var purchaseTitle by mutableStateOf("")
    var purchaseUrl by mutableStateOf("")
    var explicitContent by mutableStateOf(false)
    var containsMusic by mutableStateOf(true)
    var albumTitle by mutableStateOf("")
    var releaseTitle by mutableStateOf("")
    var upcOrEan by mutableStateOf("")
    var pLine by mutableStateOf("")
    var cLine by mutableStateOf("")
    var selectedCategoryTab by mutableIntStateOf(0)

    // Scheduling
    var isSchedulingEnabled by mutableStateOf(false)
    var scheduledEpochMs by mutableStateOf<Long?>(null)
    var scheduledTimezone by mutableStateOf(TimeZone.getDefault().id)

    // Artwork
    var artworkBitmap by mutableStateOf<Picture?>(null)
    var tempArtworkBitmap by mutableStateOf<Picture?>(null)

    // Storefront / Commerce Option
    var selectedCommerceOption by mutableStateOf(CommerceOption.BUY_LINK)
    var hasStorefront by mutableStateOf(false)
    var storefrontType by mutableStateOf(BuyModuleType.DIGITAL)
    var storefrontTitle by mutableStateOf("")
    var storefrontPrice by mutableStateOf("")
    var storefrontLink by mutableStateOf("")
    var storefrontLinkTitle by mutableStateOf("")
    var storefrontDescription by mutableStateOf("")
    var storefrontBitmap by mutableStateOf<Picture?>(null)
    var storefrontImageUrl by mutableStateOf<String?>(null)
    var isSavingStorefront by mutableStateOf(false)
    var isDeletingStorefront by mutableStateOf(false)
    var storefrontErrorMessage by mutableStateOf<String?>(null)

    // Geo Blocking
    var geoBlockingMode by mutableStateOf(GeoBlockingMode.EVERYWHERE)
    var geoBlockingRegions by mutableStateOf("")

    fun toggleCountryCode(code: String) {
        val upper = code.trim().uppercase()
        if (upper.isBlank()) return
        val currentList = geoBlockingRegions
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }
            .toMutableList()

        if (currentList.contains(upper)) {
            currentList.remove(upper)
        } else {
            currentList.add(upper)
        }
        geoBlockingRegions = currentList.joinToString(", ")
    }

    // Snippet preview
    var snippetStartSeconds by mutableStateOf(0)
    var snippetEndSeconds by mutableStateOf(20)
    var trackDurationSeconds by mutableStateOf(0)
    var isSnippetCustomized by mutableStateOf(false)
    var waveformUrl by mutableStateOf<String?>(null)

    // Selected file
    var selectedFile by mutableStateOf<File?>(null)
    var selectedFileName by mutableStateOf("")
    var selectedFileSizeBytes by mutableStateOf(0L)
    var uploadFileProgress by mutableStateOf(0f)

    /** The files to send after this one. */
    var waiting by mutableStateOf<List<File>>(emptyList())
        private set

    /** Whether they go one after the other without stopping at the form. */
    var sendsAll by mutableStateOf(false)
    var sentCount by mutableIntStateOf(0)
        private set
    val isSeries: Boolean get() = sendsAll && waiting.isNotEmpty()

    /** The cover came with the file, so the next one does not take it. */
    private var isFileCover = false

    /** Filled in from a deleted track, which knows better than the file. */
    private var isReused = false

    var template by mutableStateOf<UploadMetadata?>(null)
        private set

    // Checklist
    val isTitleDone: Boolean get() = title.isNotBlank()
    val isArtworkDone: Boolean get() = artworkBitmap != null || !existingArtworkUrl.isNullOrBlank()
    val isGenreDone: Boolean get() = genre.isNotBlank()
    val isDescriptionDone: Boolean get() = description.isNotBlank()
    val isTagsDone: Boolean get() = tags.isNotEmpty()


    // Validation
    val isTitleValid: Boolean get() = title.isNotBlank()
    val isArtistValid: Boolean get() = artist.isNotBlank()
    val isPermalinkValid: Boolean
        get() = permalink.isBlank() || (permalink.matches(Regex("^[a-zA-Z0-9-_]+$")) && permalink.any { it.isLetter() })
    val isPurchaseUrlValid: Boolean get() = purchaseUrl.isBlank() || isValidUrl(purchaseUrl)
    val isStorefrontLinkValid: Boolean get() = !hasStorefront || storefrontLink.isBlank() || isValidUrl(storefrontLink)

    val isIsrcKept: Boolean get() = isrc.isBlank() && !before?.isrc.isNullOrBlank()
    val isScheduleLocked: Boolean get() = account.lacksPro && before?.isScheduled != true
    val isStorefrontLocked: Boolean get() = account.lacksPro && !hasStorefront
    val isFileLocked: Boolean get() = isEditMode && account.lacksPlan
    val canUpload: Boolean get() = !(isScheduleLocked && isSchedulingEnabled) && isTitleValid && isArtistValid && isPermalinkValid && isPurchaseUrlValid && isStorefrontLinkValid && isReleaseDateValid && !isScheduleInPast && selectedFile != null && !account.linkTaken && account.block == null && !isOverQuota

    /** The file is longer than what the plan still takes. */
    val isOverQuota: Boolean get() = !isEditMode && account.quota?.exceededBy(trackDurationSeconds) == true
    val canSubmit: Boolean
        get() = if (isEditMode) {
            isTitleValid && isArtistValid && isPermalinkValid && isPurchaseUrlValid && isStorefrontLinkValid && isReleaseDateValid && !isScheduleInPast && before != null && !isSavingEdit && !isDeletingTrack && !account.linkTaken
        } else {
            canUpload
        }

    val hasUnsavedChanges: Boolean
        get() = if (isEditMode) {
            before != null && (buildUploadMetadata() != before || selectedFile != null || artworkBitmap != null)
        } else {
            selectedFile != null || title.isNotBlank() || description.isNotBlank() || artworkBitmap != null
        }

    val isScheduleInPast: Boolean get() = isSchedulingEnabled && (scheduledEpochMs ?: 0L) <= System.currentTimeMillis()

    val isReleaseDateValid: Boolean get() = releaseDate.isBlank() || utcDay(releaseDate.trim()) != null

    val countryCodes: List<String> get() = geoBlockingRegions.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }

    /** Why the track being uploaded cannot be amplified, or null when it can. */
    val amplifyProblem: String?
        get() = when {
            account.plan == com.alananasss.kittytune.data.studio.StudioPlan.FREE -> "amplify_needs_plan"
            !account.canAmplify -> "amplify_credits_none"
            isSchedulingEnabled || privacy != TrackPrivacy.PUBLIC -> "amplify_needs_public"
            !containsMusic -> "amplify_needs_music"
            trackDurationSeconds > 0 && trackDurationSeconds !in 60..600 -> "amplify_needs_duration"
            else -> null
        }

    private var uploadJob: Job? = null

    private fun loadUserProfile() {
        if (!isLoggedIn) return
        scope.launch(Dispatchers.IO) {
            try {
                val api = RetrofitClient.create(KittyTuneApp.instance)
                val me = api.getMePreferMobile()
                withContext(Dispatchers.Main) {
                    if (artist.isBlank()) {
                        artist = me.username ?: ""
                    }
                    userPermalink = me.permalink ?: (if (me.id != 0L) "user-${me.id}" else "")
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun onTitleChanged(newTitle: String) {
        title = newTitle
        if (!isPermalinkManuallyEdited) {
            permalink = generateSlug(newTitle)
            checkLink()
        }
    }

    fun onPermalinkChanged(newPermalink: String) {
        permalink = newPermalink.lowercase().replace("\n", "").replace(" ", "-")
        isPermalinkManuallyEdited = true
        checkLink()
    }

    private fun checkLink() = account.checkLink(userPermalink, if (isPermalinkValid) permalink else "", before?.permalink)

    private fun generateSlug(input: String): String {
        return input.lowercase()
            .replace(Regex("[^a-z0-9-_]"), "-")
            .replace(Regex("-+"), "-")
            .trim('-')
    }

    /** The title taken from the file's name, which the one written in the file replaces. */
    private var fallbackTitle: String? = null

    fun onFileSelected(file: File) {
        if (isFileLocked) {
            Toaster.show(str("upload_replace_locked"))
            return
        }
        choose(file)
        scope.launch { readTags(file) }
        _uploadState.value = UploadState.FileSelected(selectedFileName, selectedFileSizeBytes)
    }

    /** The first is the one of the form, and the others wait for their turn. */
    fun onFilesSelected(files: List<File>) {
        val first = files.firstOrNull() ?: return
        onFileSelected(first)
        addWaiting(files.drop(1))
    }

    fun addWaiting(files: List<File>) {
        if (!isEditMode) waiting = (waiting + files).distinctBy { it.path }.filter { it != selectedFile }
    }

    fun removeWaiting(file: File) {
        waiting = waiting - file
    }

    /** Puts the next file in the form with what the series shares. */
    private suspend fun loadNext() {
        val next = waiting.first()
        waiting = waiting.drop(1)
        fill(buildUploadMetadata().forNextFile())
        clearStorefront()
        isPermalinkManuallyEdited = false
        fallbackTitle = null
        isReused = false
        if (isFileCover) artworkBitmap = null
        choose(next)
        readTags(next)
    }

    /** From the end of one upload to the form of the next. */
    fun next() {
        if (waiting.isEmpty() || isUploading) return
        scope.launch {
            loadNext()
            uploadWarnings = emptyList()
            _uploadState.value = UploadState.FileSelected(selectedFileName, selectedFileSizeBytes)
        }
    }

    fun saveTemplate() {
        val now = buildUploadMetadata()
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { TrackNotes.here.saveTemplate(now) }.isSuccess }
            if (saved) template = now.asTemplate()
            Toaster.show(str(if (saved) "upload_template_saved" else "error_generic"))
        }
    }

    /** What the template says replaces the form, but never what names this track, nor something by nothing. */
    fun useTemplate() {
        val saved = template ?: return
        val now = buildUploadMetadata()
        fill(
            saved.copy(
                title = now.title, permalink = now.permalink, caption = now.caption, releaseTitle = now.releaseTitle, releaseDate = now.releaseDate,
                isrc = now.isrc, iswc = now.iswc, upcOrEan = now.upcOrEan, amplify = now.amplify,
                isScheduled = now.isScheduled, scheduledDateEpochMs = now.scheduledDateEpochMs, scheduledTimezone = now.scheduledTimezone,
                artist = saved.artist.ifBlank { now.artist }, description = saved.description.ifBlank { now.description }, genre = saved.genre.ifBlank { now.genre },
                tags = saved.tags.ifEmpty { now.tags }, albumTitle = saved.albumTitle.ifBlank { now.albumTitle }, labelName = saved.labelName.ifBlank { now.labelName },
                composer = saved.composer.ifBlank { now.composer }, publisher = saved.publisher.ifBlank { now.publisher },
                pLine = saved.pLine.ifBlank { now.pLine }, cLine = saved.cLine.ifBlank { now.cLine },
                purchaseTitle = saved.purchaseTitle.ifBlank { now.purchaseTitle }, purchaseUrl = saved.purchaseUrl.ifBlank { now.purchaseUrl },
            ),
        )
        geoBlockingMode = saved.geoBlockingMode
        geoBlockingRegions = saved.geoBlockingRegions
        Toaster.show(str("upload_template_used"))
    }

    /** Fills the form with a deleted track's details. False when the form is already taken. */
    fun reuse(saved: SavedTrack, artwork: File?): Boolean {
        if (isUploading || hasUnsavedChanges) {
            Toaster.show(str("upload_form_busy"))
            return false
        }
        reset()
        fill(saved.track.copy(isScheduled = false, scheduledDateEpochMs = null, scheduledTimezone = null, amplify = false))
        isReused = true
        isPermalinkManuallyEdited = true
        checkLink()
        artwork?.let { file -> scope.launch { artworkBitmap = withContext(Dispatchers.IO) { decodePicture(file) } } }
        return true
    }

    private suspend fun readTags(file: File) {
        val tags = withContext(Dispatchers.IO) { readAudioTags(file) }
        // Another file may have been chosen while this one was read.
        if (selectedFile != file) return
        trackDurationSeconds = tags?.seconds ?: 0
        moveSnippet(0)
        isSnippetCustomized = false
        // An edited track keeps what it says already, whatever the new file says.
        if (tags == null || isEditMode) return
        if (tags.title != null && title == fallbackTitle) onTitleChanged(tags.title)
        if (!isReused) tags.artist?.let { artist = it }
        if (albumTitle.isBlank()) albumTitle = tags.album.orEmpty()
        if (genre.isBlank()) genre = (account.musicGenres + account.audioGenres).firstOrNull { it.equals(tags.genre, ignoreCase = true) }.orEmpty()
        if (releaseDate.isBlank()) releaseDate = tags.year?.let { if (it.length == 4) "$it-01-01" else it.take(10) }.orEmpty()
        if (composer.isBlank()) composer = tags.composer.orEmpty()
        if (isrc.isBlank()) isrc = tags.isrc.orEmpty()
        if (artworkBitmap == null && tags.artwork != null) {
            artworkBitmap = tags.artwork
            isFileCover = true
        }
    }

    private fun choose(file: File) {
        selectedFile = file
        selectedFileName = file.name
        selectedFileSizeBytes = file.length()
        trackDurationSeconds = 0
        if (title.isBlank()) {
            val baseName = selectedFileName
                .substringBeforeLast(".")
                .replace("_", " ")
                .replace("-", " ")
                .trim()
            onTitleChanged(baseName)
            fallbackTitle = baseName
        }
    }

    /** The twenty seconds listeners hear first, from [start]. */
    fun moveSnippet(start: Int) {
        val window = snippetWindow(start, trackDurationSeconds)
        snippetStartSeconds = window.first
        snippetEndSeconds = window.last
        isSnippetCustomized = true
    }

    fun addTag(tag: String) {
        val trimmed = tag.trim().removePrefix("#")
        if (trimmed.isNotBlank() && !tags.contains(trimmed) && tags.size < MAX_TAGS) {
            tags = tags + trimmed
        }
        tagInput = ""
    }

    fun removeTag(tag: String) {
        tags = tags - tag
    }

    fun toggleScheduling(enabled: Boolean) {
        isSchedulingEnabled = enabled
        if (enabled) {
            privacy = TrackPrivacy.PRIVATE
            if (scheduledEpochMs == null) {
                val calendar = Calendar.getInstance().apply {
                    add(Calendar.DAY_OF_MONTH, 1)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                scheduledEpochMs = calendar.timeInMillis
            }
        }
    }

    fun setArtwork(picture: Picture) {
        artworkBitmap = picture
        isFileCover = false
    }

    fun onArtworkSelected(file: File) {
        scope.launch { withContext(Dispatchers.IO) { decodePicture(file) }?.let { tempArtworkBitmap = it } ?: Toaster.show(str("upload_error_image")) }
    }

    /** Goes back to no cover, or to the one an edited track has on SoundCloud. */
    fun removeArtwork() {
        isFileCover = false
        artworkBitmap = null
        tempArtworkBitmap = null
    }

    fun onStorefrontImageSelected(file: File) {
        scope.launch { withContext(Dispatchers.IO) { decodePicture(file) }?.let { storefrontBitmap = it } ?: Toaster.show(str("upload_error_image")) }
    }

    fun removeStorefrontImage() {
        storefrontBitmap = null
        storefrontImageUrl = null
    }

    fun loadTrackForEditing(trackIdOrUrn: String) {
        val cleanId = trackIdOrUrn.substringAfterLast(":")
        val longId = cleanId.toLongOrNull() ?: return
        editingTrackId = longId
        editingTrackUrn = "soundcloud:tracks:$cleanId"

        isLoadingEdit = true
        editLoadFailed = false
        scope.launch {
            try {
                val urn = editingTrackUrn!!
                val editable = repo.getEditableTrack(urn).getOrNull()
                val web = repo.getWebTrack(longId)
                // Without its rights, saving the form would empty them.
                if (editable == null || web == null) {
                    editLoadFailed = true
                    return@launch
                }
                val track = repo.getTrackById(cleanId).getOrNull()
                editingTrack = track
                existingArtworkUrl = editable.artworkUrlTemplate?.replace("{size}", "t500x500") ?: track?.artworkUrl
                waveformUrl = editable.waveformUrl ?: track?.waveformUrl
                trackDurationSeconds = ((editable.fullDuration ?: track?.durationMs ?: 0L) / 1000L).toInt()
                moveSnippet(web.child("snippet_presets")?.text("start_seconds")?.toIntOrNull() ?: 0)
                isSnippetCustomized = false
                isPermalinkManuallyEdited = true
                fill(editable.toMetadata(web))
                repo.getBuyModule(urn).getOrNull()?.let { buy ->
                    hasStorefront = true
                    selectedCommerceOption = CommerceOption.STOREFRONT
                    storefrontType = BuyModuleType.fromValue(buy.type)
                    storefrontTitle = buy.title ?: ""
                    storefrontPrice = buy.price ?: ""
                    storefrontLink = buy.link ?: ""
                    storefrontLinkTitle = buy.linkTitle ?: ""
                    storefrontDescription = buy.description ?: ""
                    storefrontImageUrl = buy.imageUrl
                }
                before = buildUploadMetadata()
            } finally {
                isLoadingEdit = false
            }
        }
    }

    private fun fill(track: UploadMetadata) {
        title = track.title
        artist = track.artist
        permalink = track.permalink
        description = track.description
        caption = track.caption
        genre = track.genre
        tags = track.tags
        privacy = track.privacy
        labelName = track.labelName
        releaseDate = track.releaseDate.orEmpty()
        license = track.license
        downloadable = track.downloadable
        feedable = track.feedable
        embeddable = track.embeddable
        apiStreamable = track.apiStreamable
        commentable = track.commentable
        revealComments = track.revealComments
        revealStats = track.revealStats
        containsMusic = track.containsMusic
        explicitContent = track.explicitContent
        albumTitle = track.albumTitle
        releaseTitle = track.releaseTitle
        isrc = track.isrc
        iswc = track.iswc
        upcOrEan = track.upcOrEan
        publisher = track.publisher
        composer = track.composer
        pLine = track.pLine
        cLine = track.cLine
        purchaseTitle = track.purchaseTitle
        purchaseUrl = track.purchaseUrl
        isSchedulingEnabled = track.isScheduled
        scheduledEpochMs = track.scheduledDateEpochMs
        scheduledTimezone = track.scheduledTimezone ?: TimeZone.getDefault().id
        amplify = track.amplify
    }

    /** What could not be sent once the track existed: it is said on the last screen, for the track is there all the same. */
    var uploadWarnings by mutableStateOf<List<String>>(emptyList())
        private set

    /**
     * The file goes first and is made ready, and only then is the track created, as SoundCloud's own app does: nothing
     * that fails before that leaves a track behind, so trying again never makes a second one.
     */
    fun startUpload() {
        if (!canUpload || isUploading) return
        uploadWarnings = emptyList()
        isAmplified = false
        starting()
        keepUploading(this)
        uploadJob = scope.launch {
            // The state stays "uploading" from one file to the next: that is what keeps a phone at it.
            while (send() && isSeries) {
                loadNext()
                // SoundCloud finds a free link by itself; nobody is there to choose another.
                permalink = ""
                checkLink()
                if (!canUpload) {
                    _uploadState.value = UploadState.FileSelected(selectedFileName, selectedFileSizeBytes)
                    Toaster.show(str("upload_series_stopped", title))
                    return@launch
                }
                starting()
            }
        }
    }

    private fun starting() {
        uploadFileProgress = 0f
        _uploadState.value = UploadState.Uploading(UploadStep.FETCHING_POLICY, 0.02f)
    }

    /** Sends the file of the form, and says whether its track exists. */
    private suspend fun send(): Boolean {
        val file = selectedFile ?: return false
        fun at(step: UploadStep, progress: Float) { _uploadState.value = UploadState.Uploading(step, progress) }
        fun fail(key: String, why: Throwable? = null): Boolean { _uploadState.value = UploadState.Error(key, why?.message); return false }
        try {
            val eligibility = repo.checkEligibility().getOrNull()
            if (eligibility != null && !eligibility.canUpload) return fail(UploadBlock.of(eligibility.reasons.orEmpty()).messageKey)

            val policy = repo.fetchUploadPolicy(file.name, file.length()).getOrElse { return fail("upload_error_policy", it) }

            at(UploadStep.UPLOADING_FILE, 0.05f)
            val uid = repo.uploadFileToS3(file, policy) { sent ->
                // Told from the sending thread.
                scope.launch {
                    val now = _uploadState.value
                    if (now is UploadState.Uploading && now.step == UploadStep.UPLOADING_FILE) {
                        uploadFileProgress = sent
                        at(UploadStep.UPLOADING_FILE, 0.05f + sent * 0.6f)
                    }
                }
            }.getOrElse { return fail("upload_error_s3", it) }

            at(UploadStep.TRANSCODING, 0.65f)
            repo.createTranscoding(uid).getOrElse { return fail("upload_error_transcoding", it) }
            var ready = false
            repo.pollTranscodingStatus(uid).collect { (status, percent) ->
                ready = status == TranscodingStatus.FINISHED
                at(UploadStep.TRANSCODING, 0.65f + 0.2f * (percent ?: 0).coerceIn(0, 100) / 100f)
            }
            if (!ready) return fail("upload_error_transcoding_server")

            at(UploadStep.CREATING_TRACK, 0.88f)
            val metadata = buildUploadMetadata()
            val urn = repo.createTrack(uid, metadata, file.name).getOrElse {
                return fail(if (metadata.isScheduled) "upload_error_schedule_next_pro" else "upload_error_creation", it)
            }.urn

            artworkBitmap?.let { artwork ->
                at(UploadStep.UPLOADING_ARTWORK, 0.94f)
                val jpeg = withContext(Dispatchers.Default) { artwork.toJpegBase64() }
                if (repo.uploadArtwork(urn, jpeg).isFailure) uploadWarnings = uploadWarnings + "upload_error_artwork"
            }
            if (selectedCommerceOption == CommerceOption.STOREFRONT && hasStorefront && storefrontLink.isNotBlank()) {
                try {
                    saveStorefrontInternal(urn)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    uploadWarnings = uploadWarnings + "upload_error_storefront_save"
                }
            }
            ProfileViewModel.triggerRefresh()
            sentCount++
            if (!isSeries) {
                _uploadState.value = UploadState.Success(urn, metadata.title)
                if (!isPageOpen) Toaster.show(if (sentCount > 1) str("upload_series_done", sentCount) else str("upload_background_done", metadata.title))
            }
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return fail("upload_error_unknown", e)
        }
    }

    var isAmplifying by mutableStateOf(false)
        private set
    var isAmplified by mutableStateOf(false)
        private set

    /** Amplifies the track that was just uploaded, when that was not asked for with it. */
    fun amplifyUploaded() {
        val id = (_uploadState.value as? UploadState.Success)?.trackUrn?.substringAfterLast(":")?.toLongOrNull() ?: return
        if (isAmplifying) return
        isAmplifying = true
        scope.launch {
            isAmplified = account.amplify(id)
            isAmplifying = false
            if (!isAmplified) Toaster.show(str("studio_action_failed"))
        }
    }

    fun saveTrackEdits(onSuccess: () -> Unit) {
        val urn = editingTrackUrn ?: return
        if (!canSubmit) return

        isSavingEdit = true
        scope.launch(Dispatchers.IO) {
            try {
                val newFile = selectedFile
                val replacingUid = if (newFile != null) {
                    val policy = repo.fetchUploadPolicy(newFile.name, newFile.length()).getOrElse { e ->
                        withContext(Dispatchers.Main) {
                            isSavingEdit = false
                            Toaster.show(e.message ?: str("error_generic"))
                        }
                        return@launch
                    }
                    repo.uploadFileToS3(newFile, policy) { }.getOrElse { e ->
                        withContext(Dispatchers.Main) {
                            isSavingEdit = false
                            Toaster.show(e.message ?: str("error_generic"))
                        }
                        return@launch
                    }
                } else null

                // The new file is made ready first: a track pointed at one SoundCloud cannot read would go silent.
                if (replacingUid != null) {
                    var ready = repo.createTranscoding(replacingUid).isSuccess
                    if (ready) repo.pollTranscodingStatus(replacingUid).collect { (status, _) -> ready = status == TranscodingStatus.FINISHED }
                    if (!ready) {
                        withContext(Dispatchers.Main) {
                            isSavingEdit = false
                            Toaster.show(str("upload_error_transcoding_server"))
                        }
                        return@launch
                    }
                }

                val metadata = buildUploadMetadata()
                val result = repo.editTrack(
                    trackUrn = urn,
                    metadata = metadata,
                    before = before ?: return@launch,
                    replacingUid = replacingUid,
                    replacingFilename = if (replacingUid != null) selectedFileName else null
                )

                if (result.isFailure) {
                    val errorMsg = result.exceptionOrNull()?.message
                    withContext(Dispatchers.Main) {
                        isSavingEdit = false
                        // SoundCloud only says "Failed to edit track", whatever it refused.
                        val localizedMsg = when {
                            replacingUid != null -> str("upload_replace_locked")
                            metadata.isScheduled && before?.isScheduled != true -> str("upload_error_schedule_next_pro")
                            else -> errorMsg ?: str("error_generic")
                        }
                        Toaster.show(localizedMsg)
                    }
                    return@launch
                }

                // Upload new artwork if changed
                val newArtwork = artworkBitmap
                if (newArtwork != null) {
                    if (repo.uploadArtwork(urn, newArtwork.toJpegBase64()).isFailure) withContext(Dispatchers.Main) { Toaster.show(str("upload_error_artwork")) }
                }

                // Handle storefront
                if (selectedCommerceOption == CommerceOption.STOREFRONT && hasStorefront) {
                    val saved = runCatching { saveStorefrontInternal(urn) }
                    if (saved.isFailure) withContext(Dispatchers.Main) { Toaster.show(str("upload_error_storefront_save")) }
                } else if (hasStorefront) {
                    repo.deleteBuyModule(urn)
                }

                // Refresh active track & profiles
                ProfileViewModel.triggerRefresh()
                editingTrack?.let { current ->
                    val updated = current.copy(
                        title = metadata.title,
                        description = metadata.description,
                        genre = metadata.genre
                    )
                    MusicManager.updateTrackMetadata(updated)
                }

                withContext(Dispatchers.Main) {
                    isSavingEdit = false
                    Toaster.show(str("edit_track_saved_success"))
                    onSuccess()
                }
            } catch (e: CancellationException) {
                withContext(Dispatchers.Main) {
                    isSavingEdit = false
                }
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isSavingEdit = false
                    Toaster.show(e.message ?: str("error_generic"))
                }
            }
        }
    }

    fun saveStorefront(onSuccess: (() -> Unit)? = null) {
        hasStorefront = true
        // A new track has nowhere to keep it yet: it is sent with the upload.
        val trackUrn = editingTrackUrn ?: run { onSuccess?.invoke(); return }
        if (isSavingStorefront || isDeletingStorefront) return
        isSavingStorefront = true
        storefrontErrorMessage = null

        scope.launch(Dispatchers.IO) {
            try {
                saveStorefrontInternal(trackUrn)
                withContext(Dispatchers.Main) {
                    hasStorefront = true
                    isSavingStorefront = false
                    onSuccess?.invoke()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isSavingStorefront = false
                    val errorMsg = e.message ?: ""
                    storefrontErrorMessage = if (errorMsg.contains("permission", ignoreCase = true) ||
                        errorMsg.contains("forbidden", ignoreCase = true) ||
                        errorMsg.contains("unauthorized", ignoreCase = true) ||
                        errorMsg.contains("pro", ignoreCase = true) ||
                        errorMsg.contains("UnknownError", ignoreCase = true)
                    ) {
                        str("upload_error_storefront_next_pro")
                    } else {
                        e.message ?: str("upload_error_storefront_save")
                    }
                }
            }
        }
    }

    fun deleteStorefront(onSuccess: (() -> Unit)? = null) {
        val trackUrn = editingTrackUrn ?: run { clearStorefront(); onSuccess?.invoke(); return }
        if (isSavingStorefront || isDeletingStorefront) return
        isDeletingStorefront = true
        storefrontErrorMessage = null

        scope.launch(Dispatchers.IO) {
            try {
                repo.deleteBuyModule(trackUrn).onSuccess {
                    withContext(Dispatchers.Main) {
                        clearStorefront()
                        isDeletingStorefront = false
                        onSuccess?.invoke()
                    }
                }.onFailure { err ->
                    withContext(Dispatchers.Main) {
                        isDeletingStorefront = false
                        storefrontErrorMessage = err.message ?: str("upload_error_storefront_delete")
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isDeletingStorefront = false
                    storefrontErrorMessage = e.message ?: str("upload_error_storefront_delete")
                }
            }
        }
    }

    private fun clearStorefront() {
        hasStorefront = false
        selectedCommerceOption = CommerceOption.BUY_LINK
        storefrontType = BuyModuleType.DIGITAL
        storefrontTitle = ""
        storefrontPrice = ""
        storefrontLink = ""
        storefrontLinkTitle = ""
        storefrontDescription = ""
        storefrontBitmap = null
        storefrontImageUrl = null
    }

    private suspend fun saveStorefrontInternal(trackUrn: String) {
        val imgBase64 = storefrontBitmap?.toJpegBase64()
        repo.createOrUpdateBuyModule(
            trackUrn = trackUrn,
            type = storefrontType.value,
            title = storefrontTitle.ifBlank { "Buy" },
            price = storefrontPrice,
            link = normalizeUrl(storefrontLink),
            description = storefrontDescription.takeIf { it.isNotBlank() },
            linkTitle = storefrontLinkTitle.takeIf { it.isNotBlank() },
            imageData = imgBase64,
            imageUrl = storefrontImageUrl
        ).getOrThrow()
    }

    fun deleteTrack(onSuccess: () -> Unit) {
        val urn = editingTrackUrn ?: return
        isDeletingTrack = true
        scope.launch(Dispatchers.IO) {
            val result = repo.deleteTrack(urn)
            if (result.isSuccess) {
                editingTrackId?.let { MusicManager.notifyTrackDeleted(it) }
                ProfileViewModel.triggerRefresh()
                delay(600)
            }
            withContext(Dispatchers.Main) {
                isDeletingTrack = false
                showDeleteConfirmationDialog = false
                if (result.isSuccess) {
                    Toaster.show(str("edit_track_deleted_success"))
                    onSuccess()
                } else {
                    val err = result.exceptionOrNull()?.message ?: str("error_generic")
                    Toaster.show(err)
                }
            }
        }
    }

    private fun buildUploadMetadata(): UploadMetadata {
        return UploadMetadata(
            title = title.trim(),
            permalink = permalink.trim(),
            artist = artist.trim(),
            description = description.trim(),
            genre = genre.trim(),
            tags = tags,
            privacy = if (isSchedulingEnabled) TrackPrivacy.PRIVATE else privacy,
            caption = caption.trim(),
            labelName = labelName.trim(),
            releaseDate = releaseDate.trim(),
            license = license,
            downloadable = downloadable,
            feedable = feedable,
            embeddable = embeddable,
            apiStreamable = apiStreamable,
            commentable = commentable,
            revealComments = revealComments,
            revealStats = revealStats,
            containsMusic = containsMusic,
            albumTitle = albumTitle.trim(),
            isrc = isrc.trim(),
            iswc = iswc.trim(),
            upcOrEan = upcOrEan.trim(),
            publisher = publisher.trim(),
            composer = composer.trim(),
            releaseTitle = releaseTitle.trim(),
            pLine = pLine.trim(),
            cLine = cLine.trim(),
            explicitContent = explicitContent,
            purchaseTitle = if (selectedCommerceOption == CommerceOption.STOREFRONT && hasStorefront && storefrontLink.isNotBlank()) {
                storefrontLinkTitle.trim().ifBlank { storefrontTitle.trim().ifBlank { storefrontType.value } }
            } else if (selectedCommerceOption == CommerceOption.BUY_LINK) {
                purchaseTitle.trim()
            } else "",
            purchaseUrl = if (selectedCommerceOption == CommerceOption.STOREFRONT && hasStorefront && storefrontLink.isNotBlank()) {
                val trimmed = storefrontLink.trim()
                if (isValidUrl(trimmed)) normalizeUrl(trimmed) else ""
            } else if (selectedCommerceOption == CommerceOption.BUY_LINK && purchaseUrl.isNotBlank()) {
                val trimmed = purchaseUrl.trim()
                if (isValidUrl(trimmed)) normalizeUrl(trimmed) else ""
            } else "",
            isScheduled = isSchedulingEnabled,
            scheduledDateEpochMs = if (isSchedulingEnabled) scheduledEpochMs else null,
            scheduledTimezone = if (isSchedulingEnabled) scheduledTimezone else null,
            snippetStartSeconds = if (isSnippetCustomized) snippetStartSeconds else null,
            snippetEndSeconds = if (isSnippetCustomized) snippetEndSeconds else null,
            geoBlockingMode = geoBlockingMode,
            geoBlockingRegions = geoBlockingRegions,
            amplify = if (isEditMode) amplify else amplify && amplifyProblem == null
        )
    }

    fun reset() {
        uploadJob?.cancel()
        _uploadState.value = UploadState.Idle
        before = null
        editLoadFailed = false
        isAmplified = false
        uploadWarnings = emptyList()
        fallbackTitle = null
        waiting = emptyList()
        sendsAll = false
        sentCount = 0
        isFileCover = false
        isReused = false
        selectedFile = null
        selectedFileName = ""
        selectedFileSizeBytes = 0L
        uploadFileProgress = 0f
        editingTrack = null
        editingTrackId = null
        editingTrackUrn = null
        existingArtworkUrl = null
        title = ""
        permalink = ""
        isPermalinkManuallyEdited = false
        description = ""
        genre = ""
        tagInput = ""
        tags = emptyList()
        privacy = TrackPrivacy.PUBLIC
        artist = ""
        caption = ""
        artworkBitmap = null
        tempArtworkBitmap = null
        clearStorefront()
        isSchedulingEnabled = false
        scheduledEpochMs = null
        isSnippetCustomized = false
        snippetStartSeconds = 0
        snippetEndSeconds = 20
        geoBlockingMode = GeoBlockingMode.EVERYWHERE
        geoBlockingRegions = ""
        labelName = ""
        releaseDate = ""
        albumTitle = ""
        releaseTitle = ""
        isrc = ""
        iswc = ""
        upcOrEan = ""
        publisher = ""
        composer = ""
        pLine = ""
        cLine = ""
        purchaseTitle = ""
        purchaseUrl = ""
        downloadable = false
        amplify = false
        feedable = false
        embeddable = true
        apiStreamable = true
        commentable = true
        revealComments = true
        revealStats = true
        containsMusic = true
        explicitContent = false
        license = TrackLicense.ALL_RIGHTS_RESERVED
        selectedCategoryTab = 0
        loadUserProfile()
        if (isLoggedIn) account.load()
    }

    fun cancelUpload() {
        uploadJob?.cancel()
        uploadJob = null
        resetToFileSelected()
    }

    fun resetToFileSelected() {
        if (selectedFileName.isNotBlank()) {
            uploadJob?.cancel()
            _uploadState.value = UploadState.FileSelected(selectedFileName, selectedFileSizeBytes)
        } else {
            reset()
        }
    }

    /** False while an upload goes on behind another page; its end is then told in a message. */
    var isPageOpen = false

    /** The account may have changed, or have been used elsewhere, since the page was last open. */
    fun opened() {
        isPageOpen = true
        scope.launch { template = withContext(Dispatchers.IO) { TrackNotes.here.template() } }
        if (!isLoggedIn) return
        loadUserProfile()
        account.load()
    }

    val isUploading: Boolean get() = _uploadState.value is UploadState.Uploading

    companion object {
        private var held: UploadViewModel? = null

        /** The upload in progress, or a new one: leaving the page does not stop the file on its way. */
        fun current(): UploadViewModel = held ?: UploadViewModel().also { held = it }

        fun isValidUrl(url: String): Boolean {
            if (url.isBlank()) return false
            val candidate = if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                "https://$url"
            } else url
            return try {
                val uri = URI(candidate)
                val host = uri.host
                !host.isNullOrBlank() && host.contains(".") && !host.startsWith(".") && !host.endsWith(".")
            } catch (e: Exception) {
                false
            }
        }

        fun normalizeUrl(url: String): String {
            val trimmed = url.trim()
            return if (!trimmed.startsWith("http://", ignoreCase = true) && !trimmed.startsWith("https://", ignoreCase = true)) {
                "https://$trimmed"
            } else trimmed
        }
    }
}

/** The message for each reason SoundCloud gives. */
val UploadBlock.messageKey: String
    get() = when (this) {
        UploadBlock.EMAIL -> "upload_eligibility_not_confirmed"
        UploadBlock.TRACKS -> "upload_eligibility_limit_reached"
        UploadBlock.DURATION -> "upload_eligibility_duration"
        UploadBlock.DAILY -> "upload_eligibility_daily"
        UploadBlock.OTHER -> "upload_error_unknown"
    }
