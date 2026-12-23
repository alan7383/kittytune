@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.alananasss.kittytune.ui.profile

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Place
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.alananasss.kittytune.R
import com.alananasss.kittytune.data.network.EditProfileLimits
import com.alananasss.kittytune.domain.CountryCatalog
import com.alananasss.kittytune.domain.ProfileCountry
import com.alananasss.kittytune.domain.User
import com.alananasss.kittytune.domain.isDefaultAvatar
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.KittyModalBottomSheet
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.hapticClickable
import com.alananasss.kittytune.ui.common.rememberWindowSizeInfo
import com.alananasss.kittytune.ui.navigation.SuppressAyuBackGestures
import com.alananasss.kittytune.utils.LocaleUtils
import java.io.File
import java.util.Locale

internal enum class EditProfileImageTarget {
    AVATAR,
    BANNER,
}

private enum class EditProfilePage {
    MAIN,
    COUNTRY,
    BIO,
}

internal data class EditProfileSavePayload(
    val username: String,
    val bio: String,
    val city: String,
    val countryCode: String?,
    val newAvatarBitmap: Bitmap?,
    val deleteAvatar: Boolean,
    val newBannerBitmap: Bitmap?,
    val deleteBanner: Boolean,
)

class EditProfileDraftViewModel : ViewModel() {
    private var initializedForUserId: Long? = null

    var name by mutableStateOf("")
    var city by mutableStateOf("")
    var bio by mutableStateOf("")
    var selectedCountryCode by mutableStateOf<String?>(null)
    var nameTouched by mutableStateOf(false)

    var pendingAvatarBitmap by mutableStateOf<Bitmap?>(null)
    var pendingDeleteAvatar by mutableStateOf(false)
    var pendingBannerBitmap by mutableStateOf<Bitmap?>(null)
    var pendingDeleteBanner by mutableStateOf(false)

    fun initializeIfNeeded(user: User, locale: Locale) {
        if (initializedForUserId == user.id) return
        initializedForUserId = user.id
        name = user.username.orEmpty()
        city = user.city.orEmpty()
        bio = user.description.orEmpty()
        selectedCountryCode = CountryCatalog.findByNameOrCode(user.countryCode, user.country, locale)?.code
        nameTouched = false
        pendingAvatarBitmap = null
        pendingDeleteAvatar = false
        pendingBannerBitmap = null
        pendingDeleteBanner = false
    }
}

private val EDIT_PROFILE_MAX_CONTENT_WIDTH = 680.dp

@Composable
fun EditProfileScreen(
    user: User,
    profileViewModel: ProfileViewModel,
    draftViewModel: EditProfileDraftViewModel = viewModel(),
    onBackClick: () -> Unit,
    onOpenCountry: (() -> Unit)? = null,
    onOpenBio: (() -> Unit)? = null,
) {
    EditProfileScreenContent(
        user = user,
        isSaving = profileViewModel.isSavingProfile,
        draftViewModel = draftViewModel,
        onBackClick = onBackClick,
        onOpenCountry = onOpenCountry,
        onOpenBio = onOpenBio,
        onSave = { payload ->
            profileViewModel.saveProfileChanges(
                username = payload.username,
                bio = payload.bio,
                city = payload.city,
                countryCode = payload.countryCode,
                newAvatarBitmap = payload.newAvatarBitmap,
                deleteAvatar = payload.deleteAvatar,
                newBannerBitmap = payload.newBannerBitmap,
                deleteBanner = payload.deleteBanner,
                onSuccess = onBackClick,
            )
        },
    )
}

@Composable
internal fun EditProfileScreenContent(
    user: User,
    isSaving: Boolean,
    draftViewModel: EditProfileDraftViewModel = remember(user.id) { EditProfileDraftViewModel() },
    onBackClick: () -> Unit,
    onOpenCountry: (() -> Unit)? = null,
    onOpenBio: (() -> Unit)? = null,
    onSave: (EditProfileSavePayload) -> Unit,
) {
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val isTablet = rememberWindowSizeInfo().isTablet
    val hasCamera = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    val initialName = remember(user.id, user.username) { user.username.orEmpty() }
    val initialCity = remember(user.id, user.city) { user.city.orEmpty() }
    val initialBio = remember(user.id, user.description) { user.description.orEmpty() }
    val initialCountryCode = remember(user.id, user.countryCode, user.country, locale) {
        CountryCatalog.findByNameOrCode(user.countryCode, user.country, locale)?.code
    }

    remember(user.id, locale) {
        draftViewModel.initializeIfNeeded(user, locale)
        true
    }

    val name = draftViewModel.name
    val city = draftViewModel.city
    val bio = draftViewModel.bio
    val selectedCountryCode = draftViewModel.selectedCountryCode
    val nameTouched = draftViewModel.nameTouched

    val pendingAvatarBitmap = draftViewModel.pendingAvatarBitmap
    val pendingDeleteAvatar = draftViewModel.pendingDeleteAvatar
    val pendingBannerBitmap = draftViewModel.pendingBannerBitmap
    val pendingDeleteBanner = draftViewModel.pendingDeleteBanner

    var avatarToCrop by remember { mutableStateOf<Bitmap?>(null) }
    var bannerToCrop by remember { mutableStateOf<Bitmap?>(null) }

    var activeImageOptions by remember { mutableStateOf<EditProfileImageTarget?>(null) }
    var activePage by remember { mutableStateOf(EditProfilePage.MAIN) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    var pendingCameraTarget by remember { mutableStateOf<EditProfileImageTarget?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryAvatarLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                decodeEditableBitmap(context, uri)?.let { avatarToCrop = it }
            }
        },
    )

    val galleryBannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                decodeEditableBitmap(context, uri)?.let { bannerToCrop = it }
            }
        },
    )

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success ->
            val target = pendingCameraTarget
            val uri = pendingCameraUri
            pendingCameraTarget = null
            pendingCameraUri = null
            if (success && uri != null && target != null) {
                decodeEditableBitmap(context, uri)?.let { bmp ->
                    if (target == EditProfileImageTarget.AVATAR) {
                        avatarToCrop = bmp
                    } else {
                        bannerToCrop = bmp
                    }
                }
            }
        },
    )

    val launchCameraFor: (EditProfileImageTarget) -> Unit = { target ->
        runCatching {
            val tempFile = File(context.cacheDir, "edit_profile_${target.name.lowercase()}_${System.currentTimeMillis()}.jpg")
            val photoUri = FileProvider.getUriForFile(context, "${context.packageName}.provider", tempFile)
            pendingCameraTarget = target
            pendingCameraUri = photoUri
            takePictureLauncher.launch(photoUri)
        }.onFailure {
            pendingCameraTarget = null
            pendingCameraUri = null
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            val target = pendingCameraTarget
            if (granted && target != null) {
                launchCameraFor(target)
            } else {
                pendingCameraTarget = null
            }
        },
    )

    val requestTakePhoto: (EditProfileImageTarget) -> Unit = { target ->
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            launchCameraFor(target)
        } else {
            pendingCameraTarget = target
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val hasOriginalAvatar = remember(user.avatarUrl) { !user.avatarUrl.isDefaultAvatar() }
    val hasOriginalBanner = remember(user.bannerUrl) { !user.bannerUrl.isNullOrBlank() }

    val effectiveHasAvatar = pendingAvatarBitmap != null || (hasOriginalAvatar && !pendingDeleteAvatar)
    val effectiveHasBanner = pendingBannerBitmap != null || (hasOriginalBanner && !pendingDeleteBanner)
    val avatarModified = pendingAvatarBitmap != null || pendingDeleteAvatar
    val bannerModified = pendingBannerBitmap != null || pendingDeleteBanner

    val hasChanges = name.trim() != initialName.trim() ||
        city.trim() != initialCity.trim() ||
        bio != initialBio ||
        selectedCountryCode != initialCountryCode ||
        avatarModified ||
        bannerModified

    val isNameEmpty = name.trim().isEmpty()
    val isBioTooLong = bio.length > EditProfileLimits.BIO_MAX_LENGTH
    val canSave = hasChanges && !isNameEmpty && !isBioTooLong && !isSaving

    val selectedCountry = remember(selectedCountryCode, locale) {
        CountryCatalog.findByCode(selectedCountryCode, locale)
    }

    val requestClose: () -> Unit = {
        if (!isSaving) {
            when {
                activePage != EditProfilePage.MAIN -> activePage = EditProfilePage.MAIN
                hasChanges -> showDiscardDialog = true
                else -> onBackClick()
            }
        }
    }

    val submitSave: () -> Unit = {
        draftViewModel.nameTouched = true
        if (!isNameEmpty && !isBioTooLong && !isSaving) {
            onSave(
                EditProfileSavePayload(
                    username = name,
                    bio = bio,
                    city = city,
                    countryCode = selectedCountryCode,
                    newAvatarBitmap = pendingAvatarBitmap,
                    deleteAvatar = pendingDeleteAvatar,
                    newBannerBitmap = pendingBannerBitmap,
                    deleteBanner = pendingDeleteBanner,
                ),
            )
        }
    }

    // Only intercept system back when needed (sub-page, unsaved edits, or active save).
    // When idle on MAIN with no unsaved edits, leaving BackHandler disabled lets NavHost
    // and AyuPredictiveBack drive the native predictive back gesture revealing Profile behind it.
    val interceptSystemBack = activePage != EditProfilePage.MAIN || hasChanges || isSaving
    SuppressAyuBackGestures(enabled = interceptSystemBack)
    BackHandler(enabled = interceptSystemBack, onBack = requestClose)

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.profile_discard_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.profile_discard_msg)) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = hapticAction(HapticKind.UI) {
                        showDiscardDialog = false
                        onBackClick()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(R.string.profile_discard_confirm), fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = hapticAction(HapticKind.UI) { showDiscardDialog = false },
                ) {
                    Text(stringResource(R.string.profile_discard_keep))
                }
            },
        )
    }

    avatarToCrop?.let { raw ->
        AvatarCropDialog(
            bitmap = raw,
            username = name.ifBlank { user.username.orEmpty() },
            onDismiss = { avatarToCrop = null },
            onSave = { cropped ->
                avatarToCrop = null
                draftViewModel.pendingAvatarBitmap = cropped
                draftViewModel.pendingDeleteAvatar = false
            },
        )
    }

    bannerToCrop?.let { raw ->
        BannerCropDialog(
            bitmap = raw,
            onDismiss = { bannerToCrop = null },
            onSave = { cropped ->
                bannerToCrop = null
                draftViewModel.pendingBannerBitmap = cropped
                draftViewModel.pendingDeleteBanner = false
            },
        )
    }

    activeImageOptions?.let { target ->
        val isAvatar = target == EditProfileImageTarget.AVATAR
        EditProfileImageOptionsModal(
            isTablet = isTablet,
            title = stringResource(if (isAvatar) R.string.profile_avatar_options_title else R.string.profile_banner_options_title),
            canTakePhoto = hasCamera,
            canDelete = if (isAvatar) effectiveHasAvatar else effectiveHasBanner,
            canReset = if (isAvatar) avatarModified else bannerModified,
            deleteLabel = stringResource(if (isAvatar) R.string.profile_image_delete_avatar else R.string.profile_image_delete_banner),
            onDismiss = { activeImageOptions = null },
            onTakePhoto = {
                activeImageOptions = null
                requestTakePhoto(target)
            },
            onChooseLibrary = {
                activeImageOptions = null
                val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                if (isAvatar) galleryAvatarLauncher.launch(request) else galleryBannerLauncher.launch(request)
            },
            onDelete = {
                activeImageOptions = null
                if (isAvatar) {
                    draftViewModel.pendingAvatarBitmap = null
                    draftViewModel.pendingDeleteAvatar = hasOriginalAvatar
                } else {
                    draftViewModel.pendingBannerBitmap = null
                    draftViewModel.pendingDeleteBanner = hasOriginalBanner
                }
            },
            onReset = {
                activeImageOptions = null
                if (isAvatar) {
                    draftViewModel.pendingAvatarBitmap = null
                    draftViewModel.pendingDeleteAvatar = false
                } else {
                    draftViewModel.pendingBannerBitmap = null
                    draftViewModel.pendingDeleteBanner = false
                }
            },
        )
    }

    AnimatedContent(
        targetState = activePage,
        transitionSpec = {
            if (targetState != EditProfilePage.MAIN) {
                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
            } else {
                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 4 } + fadeOut())
            }
        },
        label = "edit_profile_page_transition",
        modifier = Modifier.fillMaxSize().testTag("edit_profile_screen"),
    ) { page ->
        when (page) {
            EditProfilePage.MAIN -> {
                EditProfileMainScreen(
                    user = user,
                    isTablet = isTablet,
                    name = name,
                    city = city,
                    bio = bio,
                    selectedCountry = selectedCountry,
                    showNameError = nameTouched && isNameEmpty,
                    isBioTooLong = isBioTooLong,
                    isSaving = isSaving,
                    canSave = canSave,
                    pendingAvatarBitmap = pendingAvatarBitmap,
                    pendingDeleteAvatar = pendingDeleteAvatar,
                    pendingBannerBitmap = pendingBannerBitmap,
                    pendingDeleteBanner = pendingDeleteBanner,
                    avatarModified = avatarModified,
                    bannerModified = bannerModified,
                    onNameChange = { incoming ->
                        draftViewModel.nameTouched = true
                        draftViewModel.name = incoming.take(EditProfileLimits.USERNAME_MAX_LENGTH)
                    },
                    onCityChange = { draftViewModel.city = it.take(EditProfileLimits.CITY_MAX_LENGTH) },
                    onBioChange = { draftViewModel.bio = it },
                    onBannerClick = { if (!isSaving) activeImageOptions = EditProfileImageTarget.BANNER },
                    onAvatarClick = { if (!isSaving) activeImageOptions = EditProfileImageTarget.AVATAR },
                    onCountryClick = {
                        if (!isSaving) {
                            if (onOpenCountry != null) onOpenCountry() else activePage = EditProfilePage.COUNTRY
                        }
                    },
                    onCountryClear = { if (!isSaving) draftViewModel.selectedCountryCode = null },
                    onExpandBio = {
                        if (!isSaving) {
                            if (onOpenBio != null) onOpenBio() else activePage = EditProfilePage.BIO
                        }
                    },
                    onBack = requestClose,
                    onSave = submitSave,
                )
            }

            EditProfilePage.COUNTRY -> {
                EditCountryFullScreen(
                    isTablet = isTablet,
                    selectedCode = selectedCountryCode,
                    onSelect = { code ->
                        draftViewModel.selectedCountryCode = code
                        activePage = EditProfilePage.MAIN
                    },
                    onBack = { activePage = EditProfilePage.MAIN },
                )
            }

            EditProfilePage.BIO -> {
                EditBioFullScreen(
                    isTablet = isTablet,
                    initialBio = bio,
                    onConfirm = { updated ->
                        draftViewModel.bio = updated
                        activePage = EditProfilePage.MAIN
                    },
                    onBack = { activePage = EditProfilePage.MAIN },
                )
            }
        }
    }
}

@Composable
private fun EditProfileMainScreen(
    user: User,
    isTablet: Boolean,
    name: String,
    city: String,
    bio: String,
    selectedCountry: ProfileCountry?,
    showNameError: Boolean,
    isBioTooLong: Boolean,
    isSaving: Boolean,
    canSave: Boolean,
    pendingAvatarBitmap: Bitmap?,
    pendingDeleteAvatar: Boolean,
    pendingBannerBitmap: Bitmap?,
    pendingDeleteBanner: Boolean,
    avatarModified: Boolean,
    bannerModified: Boolean,
    onNameChange: (String) -> Unit,
    onCityChange: (String) -> Unit,
    onBioChange: (String) -> Unit,
    onBannerClick: () -> Unit,
    onAvatarClick: () -> Unit,
    onCountryClick: () -> Unit,
    onCountryClear: () -> Unit,
    onExpandBio: () -> Unit,
    onBack: () -> Unit,
    onSave: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val horizontalPad = if (isTablet) 24.dp else 18.dp

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background,
                    scrolledContainerColor = scheme.surfaceContainerLow,
                ),
                navigationIcon = {
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI, onBack),
                        enabled = !isSaving,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .testTag("edit_profile_close"),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.btn_back),
                        )
                    }
                },
                title = {
                    Column(modifier = Modifier.padding(start = 6.dp)) {
                        Text(
                            text = stringResource(R.string.profile_your_profile).uppercase(locale),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = scheme.primary,
                            letterSpacing = 1.5.sp,
                        )
                        Text(
                            text = stringResource(R.string.profile_edit_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                            color = scheme.onBackground,
                        )
                    }
                },
            )
        },
        bottomBar = {
            Surface(
                color = scheme.surfaceContainerLow,
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    HorizontalDivider(color = scheme.outlineVariant.copy(alpha = 0.45f))
                    Row(
                        modifier = Modifier
                            .widthIn(max = EDIT_PROFILE_MAX_CONTENT_WIDTH)
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPad, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = hapticAction(HapticKind.UI, onBack),
                            enabled = !isSaving,
                            modifier = Modifier
                                .weight(0.42f)
                                .height(52.dp),
                        ) {
                            Text(stringResource(R.string.btn_cancel), fontWeight = FontWeight.SemiBold)
                        }
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            enabled = canSave,
                            onClick = hapticAction(HapticKind.UI, onSave),
                            modifier = Modifier
                                .weight(0.58f)
                                .height(52.dp)
                                .testTag("edit_profile_save"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.2.dp,
                                    color = scheme.onPrimary,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(stringResource(R.string.profile_saving), fontWeight = FontWeight.Bold)
                            } else {
                                Text(stringResource(R.string.btn_save_changes), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = EDIT_PROFILE_MAX_CONTENT_WIDTH)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                EditProfileVisualsCard(
                    user = user,
                    isTablet = isTablet,
                    displayNamePreview = name.trim().ifBlank { user.username.orEmpty() },
                    locationPreview = CountryCatalog.formatLocation(
                        city = city,
                        countryCode = selectedCountry?.code,
                        countryName = null,
                        displayLocale = locale,
                    ),
                    pendingAvatarBitmap = pendingAvatarBitmap,
                    pendingDeleteAvatar = pendingDeleteAvatar,
                    pendingBannerBitmap = pendingBannerBitmap,
                    pendingDeleteBanner = pendingDeleteBanner,
                    avatarModified = avatarModified,
                    bannerModified = bannerModified,
                    onBannerClick = onBannerClick,
                    onAvatarClick = onAvatarClick,
                )

                // Section 1: Identity
                EditProfileSectionCard(
                    icon = Icons.Rounded.Badge,
                    title = stringResource(R.string.profile_section_identity),
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = onNameChange,
                        label = { Text(stringResource(R.string.profile_display_name)) },
                        singleLine = true,
                        enabled = !isSaving,
                        isError = showNameError,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (showNameError) stringResource(R.string.profile_error_empty_name) else "",
                                    color = scheme.error,
                                )
                                Text(
                                    text = "${name.length} / ${EditProfileLimits.USERNAME_MAX_LENGTH}",
                                    color = if (name.length >= EditProfileLimits.USERNAME_MAX_LENGTH) scheme.primary else scheme.onSurfaceVariant,
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = scheme.surfaceContainer,
                            focusedContainerColor = scheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("edit_profile_name_field"),
                    )
                }

                // Section 2: Location (City + Official 249-Country Picker)
                EditProfileSectionCard(
                    icon = Icons.Rounded.Place,
                    title = stringResource(R.string.profile_section_location),
                ) {
                    OutlinedTextField(
                        value = city,
                        onValueChange = onCityChange,
                        label = { Text(stringResource(R.string.profile_city_hint)) },
                        singleLine = true,
                        enabled = !isSaving,
                        shape = RoundedCornerShape(16.dp),
                        trailingIcon = if (city.isNotEmpty() && !isSaving) {
                            {
                                IconButton(
                                    shapes = IconButtonDefaults.shapes(),
                                    onClick = hapticAction(HapticKind.UI) { onCityChange("") },
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.btn_clear),
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else null,
                        supportingText = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Text(
                                    text = "${city.length} / ${EditProfileLimits.CITY_MAX_LENGTH}",
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = scheme.surfaceContainer,
                            focusedContainerColor = scheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("edit_profile_city_field"),
                    )

                    CountrySelectorRow(
                        selectedCountry = selectedCountry,
                        enabled = !isSaving,
                        onClick = onCountryClick,
                        onClear = onCountryClear,
                    )
                }

                // Section 3: Bio / About
                EditProfileSectionCard(
                    icon = Icons.Rounded.Description,
                    title = stringResource(R.string.profile_section_about),
                    trailing = {
                        TextButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = hapticAction(HapticKind.UI, onExpandBio),
                            enabled = !isSaving,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("edit_profile_bio_expand"),
                        ) {
                            Icon(
                                Icons.Rounded.OpenInFull,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = stringResource(R.string.profile_bio_expand),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                ) {
                    OutlinedTextField(
                        value = bio,
                        onValueChange = onBioChange,
                        placeholder = { Text(stringResource(R.string.profile_bio_hint)) },
                        enabled = !isSaving,
                        isError = isBioTooLong,
                        minLines = 4,
                        maxLines = 8,
                        shape = RoundedCornerShape(16.dp),
                        supportingText = {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (isBioTooLong) stringResource(R.string.profile_error_bio_too_long) else "",
                                    color = scheme.error,
                                )
                                Text(
                                    text = "${bio.length} / ${EditProfileLimits.BIO_MAX_LENGTH}",
                                    color = if (isBioTooLong) scheme.error else scheme.onSurfaceVariant,
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = scheme.surfaceContainer,
                            focusedContainerColor = scheme.surfaceContainer,
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("edit_profile_bio_field"),
                    )
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun EditCountryFullScreen(
    isTablet: Boolean,
    selectedCode: String?,
    onSelect: (String?) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val locale = remember(context) { LocaleUtils.getLocale(context) }
    val allCountries = remember(locale) { CountryCatalog.all(locale) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(allCountries, query, locale) { CountryCatalog.filter(allCountries, query, locale) }
    val horizontalPad = if (isTablet) 24.dp else 18.dp

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                navigationIcon = {
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI, onBack),
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.btn_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.profile_country),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = EDIT_PROFILE_MAX_CONTENT_WIDTH)
                    .fillMaxSize()
                    .padding(horizontal = horizontalPad),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.profile_country_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = if (query.isNotEmpty()) {
                        {
                            IconButton(
                                shapes = IconButtonDefaults.shapes(),
                                onClick = hapticAction(HapticKind.UI) { query = "" },
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_clear))
                            }
                        }
                    } else null,
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = scheme.surfaceContainerHigh,
                        focusedContainerColor = scheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 12.dp)
                        .testTag("country_picker_search"),
                )

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (query.isBlank() && selectedCode != null) {
                        item(key = "__none__") {
                            Surface(
                                onClick = hapticAction(HapticKind.UI) { onSelect(null) },
                                shape = RoundedCornerShape(18.dp),
                                color = scheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.profile_country_none),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    if (filtered.isEmpty()) {
                        item(key = "__empty__") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(R.string.profile_country_empty),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(filtered, key = { it.code }) { option ->
                            val isSelected = option.code.equals(selectedCode, ignoreCase = true)
                            Surface(
                                onClick = hapticAction(HapticKind.UI) { onSelect(option.code) },
                                shape = RoundedCornerShape(18.dp),
                                color = if (isSelected) scheme.primaryContainer else Color.Transparent,
                                modifier = Modifier.fillMaxWidth().testTag("country_option_${option.code}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    Text(option.flag, fontSize = 22.sp)
                                    Text(
                                        text = option.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) scheme.onPrimaryContainer else scheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = option.code,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isSelected) scheme.onPrimaryContainer.copy(alpha = 0.8f) else scheme.onSurfaceVariant,
                                    )
                                    if (isSelected) {
                                        Icon(
                                            Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = scheme.onPrimaryContainer,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditBioFullScreen(
    isTablet: Boolean,
    initialBio: String,
    onConfirm: (String) -> Unit,
    onBack: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var draft by remember(initialBio) { mutableStateOf(initialBio) }
    val tooLong = draft.length > EditProfileLimits.BIO_MAX_LENGTH
    val horizontalPad = if (isTablet) 24.dp else 18.dp

    Scaffold(
        containerColor = scheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = scheme.background),
                navigationIcon = {
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = hapticAction(HapticKind.UI, onBack),
                        modifier = Modifier.padding(start = 8.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.btn_back),
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.profile_section_about),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                },
                actions = {
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        enabled = !tooLong,
                        onClick = hapticAction(HapticKind.UI) { onConfirm(draft) },
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Text(stringResource(R.string.profile_bio_done), fontWeight = FontWeight.Bold)
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = EDIT_PROFILE_MAX_CONTENT_WIDTH)
                    .fillMaxSize()
                    .padding(horizontal = horizontalPad, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(stringResource(R.string.profile_bio_hint)) },
                    isError = tooLong,
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = scheme.surfaceContainerLow,
                        focusedContainerColor = scheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("bio_expanded_field"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (tooLong) stringResource(R.string.profile_error_bio_too_long) else "",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.error,
                    )
                    Text(
                        text = "${draft.length} / ${EditProfileLimits.BIO_MAX_LENGTH}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (tooLong) scheme.error else scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EditProfileVisualsCard(
    user: User,
    isTablet: Boolean,
    displayNamePreview: String,
    locationPreview: String?,
    pendingAvatarBitmap: Bitmap?,
    pendingDeleteAvatar: Boolean,
    pendingBannerBitmap: Bitmap?,
    pendingDeleteBanner: Boolean,
    avatarModified: Boolean,
    bannerModified: Boolean,
    onBannerClick: () -> Unit,
    onAvatarClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val pendingBannerCompose = remember(pendingBannerBitmap) { pendingBannerBitmap?.asImageBitmap() }
    val pendingAvatarCompose = remember(pendingAvatarBitmap) { pendingAvatarBitmap?.asImageBitmap() }
    val cookieShape = MaterialShapes.Cookie12Sided.toShape()
    val badgeShape = MaterialShapes.Cookie9Sided.toShape()

    val bannerHeight = if (isTablet) 176.dp else 154.dp
    val avatarSize = if (isTablet) 124.dp else 108.dp
    val totalHeight = if (isTablet) 240.dp else 214.dp

    Box(modifier = Modifier.fillMaxWidth().height(totalHeight)) {
        // Expressive Banner Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight)
                .clip(RoundedCornerShape(28.dp))
                .background(scheme.surfaceContainerHigh)
                .hapticClickable(onClick = onBannerClick)
                .testTag("edit_profile_banner_card"),
        ) {
            when {
                pendingBannerCompose != null -> {
                    Image(
                        bitmap = pendingBannerCompose,
                        contentDescription = stringResource(R.string.profile_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                !pendingDeleteBanner && !user.bannerUrl.isNullOrBlank() -> {
                    AsyncImage(
                        model = user.bannerUrl,
                        contentDescription = stringResource(R.string.profile_banner),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                else -> {
                    Box(
                        Modifier
                            .offset(x = (-30).dp, y = (-55).dp)
                            .size(if (isTablet) 230.dp else 185.dp)
                            .rotate(-12f)
                            .clip(MaterialShapes.Cookie12Sided.toShape())
                            .background(scheme.primaryContainer),
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 40.dp, y = (-35).dp)
                            .size(if (isTablet) 240.dp else 190.dp)
                            .rotate(14f)
                            .clip(MaterialShapes.Sunny.toShape())
                            .background(scheme.tertiaryContainer),
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = 55.dp)
                            .size(if (isTablet) 150.dp else 125.dp)
                            .rotate(20f)
                            .clip(MaterialShapes.Clover4Leaf.toShape())
                            .background(scheme.secondaryContainer),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)),
                        ),
                    ),
            )

            Surface(
                onClick = hapticAction(HapticKind.UI, onBannerClick),
                shape = CircleShape,
                color = scheme.surfaceContainerHigh.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.profile_header_action),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    if (bannerModified) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(scheme.primary),
                        )
                    }
                }
            }
        }

        // Overlapping Cookie12Sided Avatar + Live Preview
        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Box(modifier = Modifier.size(avatarSize)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(cookieShape)
                        .background(scheme.background)
                        .padding(5.dp)
                        .clip(cookieShape)
                        .hapticClickable(onClick = onAvatarClick)
                        .testTag("edit_profile_avatar_card"),
                ) {
                    when {
                        pendingAvatarCompose != null -> {
                            Image(
                                bitmap = pendingAvatarCompose,
                                contentDescription = stringResource(R.string.profile_avatar),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        pendingDeleteAvatar -> {
                            ArtistAvatar(avatarUrl = null, modifier = Modifier.fillMaxSize())
                        }
                        else -> {
                            ArtistAvatar(avatarUrl = user.avatarUrl, modifier = Modifier.fillMaxSize())
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(if (isTablet) 40.dp else 36.dp)
                        .clip(badgeShape)
                        .background(scheme.background)
                        .padding(3.dp)
                        .clip(badgeShape)
                        .background(if (avatarModified) scheme.tertiary else scheme.primary)
                        .hapticClickable(onClick = onAvatarClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Rounded.PhotoCamera,
                        contentDescription = stringResource(R.string.profile_avatar_options_title),
                        tint = if (avatarModified) scheme.onTertiary else scheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 8.dp),
            ) {
                Text(
                    text = displayNamePreview.ifBlank { stringResource(R.string.profile_display_name) },
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Black),
                    color = scheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = locationPreview
                    ?: user.permalink?.takeIf { it.isNotBlank() }?.let { "@${it.removePrefix("@")}" }
                if (!subtitle.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (locationPreview != null) {
                            Icon(
                                Icons.Rounded.Place,
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditProfileSectionCard(
    icon: ImageVector,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = scheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = title.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.primary,
                        letterSpacing = 1.1.sp,
                    )
                }
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
private fun CountrySelectorRow(
    selectedCountry: ProfileCountry?,
    enabled: Boolean,
    onClick: () -> Unit,
    onClear: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = hapticAction(HapticKind.UI, onClick),
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainer,
        border = BorderStroke(1.dp, scheme.outline.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().testTag("edit_profile_country_row"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (selectedCountry != null) {
                Text(text = selectedCountry.flag, fontSize = 22.sp)
            } else {
                Icon(
                    Icons.Rounded.Public,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.profile_country),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = selectedCountry?.displayName ?: stringResource(R.string.profile_country_select),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (selectedCountry != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selectedCountry != null) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            AnimatedVisibility(visible = selectedCountry != null && enabled) {
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = hapticAction(HapticKind.UI, onClear),
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.btn_clear),
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EditProfileImageOptionsModal(
    isTablet: Boolean,
    title: String,
    canTakePhoto: Boolean,
    canDelete: Boolean,
    canReset: Boolean,
    deleteLabel: String,
    onDismiss: () -> Unit,
    onTakePhoto: () -> Unit,
    onChooseLibrary: () -> Unit,
    onDelete: () -> Unit,
    onReset: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val body: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = scheme.onSurface,
                )
                IconButton(
                    shapes = IconButtonDefaults.shapes(),
                    onClick = hapticAction(HapticKind.UI, onDismiss),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.btn_close))
                }
            }

            if (canTakePhoto) {
                ImageOptionTile(
                    icon = Icons.Rounded.CameraAlt,
                    label = stringResource(R.string.profile_image_take_photo),
                    containerColor = scheme.primaryContainer,
                    contentColor = scheme.onPrimaryContainer,
                    onClick = onTakePhoto,
                )
            }

            ImageOptionTile(
                icon = Icons.Rounded.PhotoLibrary,
                label = stringResource(R.string.profile_image_choose_library),
                containerColor = if (canTakePhoto) scheme.secondaryContainer else scheme.primaryContainer,
                contentColor = if (canTakePhoto) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
                onClick = onChooseLibrary,
            )

            if (canDelete) {
                ImageOptionTile(
                    icon = Icons.Rounded.DeleteOutline,
                    label = deleteLabel,
                    containerColor = scheme.errorContainer,
                    contentColor = scheme.onErrorContainer,
                    onClick = onDelete,
                )
            }

            if (canReset) {
                ImageOptionTile(
                    icon = Icons.Rounded.RestartAlt,
                    label = stringResource(R.string.profile_image_reset),
                    containerColor = scheme.tertiaryContainer,
                    contentColor = scheme.onTertiaryContainer,
                    onClick = onReset,
                )
            }
        }
    }

    if (isTablet) {
        Dialog(onDismissRequest = onDismiss) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.widthIn(min = 320.dp, max = 420.dp),
            ) {
                body()
            }
        }
    } else {
        KittyModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = scheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp)
                        .size(width = 36.dp, height = 4.dp)
                        .clip(CircleShape)
                        .background(scheme.outlineVariant.copy(alpha = 0.7f)),
                )
                body()
            }
        }
    }
}

@Composable
private fun ImageOptionTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = hapticAction(HapticKind.UI, onClick),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = contentColor,
            )
        }
    }
}

private fun decodeEditableBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT < 28) {
        @Suppress("DEPRECATION")
        MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
    } else {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.isMutableRequired = true
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }
}.getOrNull()
