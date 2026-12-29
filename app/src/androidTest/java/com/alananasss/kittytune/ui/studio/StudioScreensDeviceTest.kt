package com.alananasss.kittytune.ui.studio

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.alananasss.kittytune.data.local.AppThemeMode
import com.alananasss.kittytune.data.network.SoundCloudApi
import com.alananasss.kittytune.data.studio.StudioMetric
import com.alananasss.kittytune.data.studio.StudioWindow
import com.alananasss.kittytune.domain.GraphQlRequest
import com.alananasss.kittytune.ui.theme.SoundTuneTheme
import com.alananasss.kittytune.ui.upload.Editor
import com.alananasss.kittytune.ui.upload.FilePicker
import com.alananasss.kittytune.ui.upload.UploadPickers
import com.alananasss.kittytune.ui.upload.UploadViewModel
import com.google.gson.JsonParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.lang.reflect.Proxy
import java.time.LocalDate

/** The Studio and the upload page, drawn on a phone with made-up answers. The pictures are left in the app's own files, under "shots". */
@RunWith(AndroidJUnit4::class)
class StudioScreensDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val track = """"artworkUrlTemplate":null,"public":true,"counts":{"plays":18400,"likes":932,"comments":41,"reposts":77}"""
    private val fans = (1..3).joinToString { """{"count":${40 - it * 7},"fan":{"urn":"soundcloud:users:$it","username":"Listener $it","followed":${it == 2}}}""" }
    private val home = """{"data":{"me":{"urn":"soundcloud:users:7"},"activeCreatorSubscription":{"planId":"pro-unlimited"},
        "stats7Days":{"plays":1240,"likes":86,"comments":9,"reposts":4},"statsAllTime":{"plays":182000,"likes":9400,"comments":512,"reposts":830},
        "myTracks":{"tracks":[
        {"urn":"soundcloud:tracks:1","title":"Midnight Kitty","createdAt":"${LocalDate.now().minusDays(2)}T10:00:00Z","share":{"access":"PUBLIC"},"firstFansOptIn":{"eligibilityStatus":"ELIGIBLE"},$track},
        {"urn":"soundcloud:tracks:2","title":"A much longer title that does not fit on a single line of the page","createdAt":"2026-01-01T10:00:00Z","share":{"access":"PRIVATE"},"firstFansOptIn":{"eligibilityStatus":"NOT_ELIGIBLE_PRIVATE"},$track}]},
        "topListeners":[$fans]}}"""
    private val insights = """{"data":{"totals":{"plays":24810,"likes":1200,"comments":61,"reposts":95,"downloads":12},
        "points":[${(1..30).joinToString { """{"value":${(it * 37) % 90 * 11},"timestamp":"2026-11-${it.toString().padStart(2, '0')}T00:00:00Z"}""" }}],
        "tracks":[{"count":900,"track":{"urn":"soundcloud:tracks:1"}}],"fans":[$fans],
        "countries":[{"count":700,"country":{"name":"France","countryCode":"FR"}},{"count":300,"country":{"name":"Japan","countryCode":"JP"}}],
        "cities":[{"count":400,"city":{"name":"Lyon","country":{"countryCode":"FR"}}}],"playlists":[{"count":50,"playlist":{"urn":"soundcloud:playlists:1","title":"Late drive"}}],
        "sources":[{"count":120,"algorithm":{"name":"Related tracks"}}]}}"""

    private val api = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SoundCloudApi::class.java)) { _, method, args ->
        if (method.name != "postGraphQl") error("not in this test: ${method.name}")
        when ((args[1] as GraphQlRequest).operationName) {
            "FetchMyTracks" -> home
            "MyTracks" -> home
            "ArtistInsights" -> insights
            "InsightTracks" -> """{"data":{"tracks":[{"urn":"soundcloud:tracks:1","title":"Midnight Kitty"}]}}"""
            "ActivePlan" -> """{"data":{"activeCreatorSubscription":null}}"""
            "FeaturedFansOptOutStatus" -> """{"data":{"featuredFansArtistOptOutStatus":{"optedOut":false}}}"""
            else -> """{"data":{}}"""
        }.let { JsonParser.parseString(it).asJsonObject }
    } as SoundCloudApi

    private val links = StudioLinks(null, {}, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { _, _ -> })
    private fun studio() = ArtistStudio(CoroutineScope(Dispatchers.Unconfined), api, 7) {}

    private fun draw(name: String, dark: Boolean = true, end: Boolean = false, page: @Composable () -> Unit) {
        compose.setContent {
            SoundTuneTheme(themeMode = if (dark) AppThemeMode.DARK else AppThemeMode.LIGHT, dynamicColor = false) { Surface(Modifier.fillMaxSize()) { page() } }
        }
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(1500)
        if (end) {
            repeat(6) { compose.onRoot().performTouchInput { swipeUp(durationMillis = 100) }; compose.mainClock.advanceTimeBy(1500) }
        }
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir("shots")!!
        File(folder, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun form(tab: Int) = UploadViewModel().apply {
        onTitleChanged("Midnight Kitty"); artist = "Alan"; tags = listOf("night", "cat"); trackDurationSeconds = 212; selectedFileName = "midnight.wav"; moveSnippet(60)
        selectedCategoryTab = tab
    }

    private fun drawTab(tab: Int) {
        val form = InstrumentationRegistry.getInstrumentation().run { var made: UploadViewModel? = null; runOnMainSync { made = form(tab) }; made!! }
        draw("upload$tab", dark = tab % 2 == 0) { Editor(form, UploadPickers({}, {}, {})) {} }
        compose.onNodeWithText("midnight.wav").assertExists()
    }

    @Test fun studioHome() { draw("studio") { ArtistStudioScreen(studio(), links) }; compose.onNodeWithText("Midnight Kitty").assertExists() }
    @Test fun studioEnd() = draw("studio-end", end = true) { ArtistStudioScreen(studio(), links) }
    @Test fun insightsPage() { draw("insights", dark = false) { InsightsScreen(studio(), links, StudioMetric.PLAYS, StudioWindow.DAYS_30, 0, "") } }
    @Test fun infoTab() = drawTab(0)
    @Test fun detailsTab() = drawTab(1)
    @Test fun rightsTab() = drawTab(2)
    @Test fun snippetTab() = drawTab(3)
    @Test fun picker() { val form = InstrumentationRegistry.getInstrumentation().run { var made: UploadViewModel? = null; runOnMainSync { made = UploadViewModel() }; made!! }; draw("picker") { FilePicker(form, false) {} } }

    @Test fun lockedInfo() = drawLocked(0)
    @Test fun lockedRights() = drawLocked(2)

    private fun drawLocked(tab: Int) {
        val account = com.alananasss.kittytune.ui.upload.UploadAccount(CoroutineScope(Dispatchers.Unconfined), com.alananasss.kittytune.data.studio.ArtistStudioSource(api)) { null }.also { it.load() }
        var form: UploadViewModel? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            form = UploadViewModel(account).apply { onTitleChanged("Midnight Kitty"); artist = "Alan"; trackDurationSeconds = 212; selectedFileName = "midnight.wav"; selectedCategoryTab = tab }
        }
        draw("locked$tab", end = true) { Editor(form!!, UploadPickers({}, {}, {})) {} }
    }

    /** The notification follows the upload, then says how it ended when the page is not open. */
    @Test fun uploadGoesOnInANotification() {
        val run = InstrumentationRegistry.getInstrumentation()
        val context = run.targetContext
        run.uiAutomation.executeShellCommand("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS").close()
        compose.setContent { }
        val form = UploadViewModel.current()
        @Suppress("UNCHECKED_CAST")
        val state = UploadViewModel::class.java.getDeclaredField("_uploadState").apply { isAccessible = true }.get(form) as kotlinx.coroutines.flow.MutableStateFlow<com.alananasss.kittytune.data.upload.UploadState>
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        fun texts() = manager.activeNotifications.map { it.notification.extras.getCharSequence("android.text").toString() + " " + it.notification.extras.getInt("android.progress") }
        fun waitFor(what: String, ok: () -> Boolean) { repeat(50) { if (ok()) return; Thread.sleep(100) }; error("$what: ${texts()}") }
        run.runOnMainSync {
            form.isPageOpen = false
            state.value = com.alananasss.kittytune.data.upload.UploadState.Uploading(com.alananasss.kittytune.data.upload.UploadStep.UPLOADING_FILE, 0.4f)
            com.alananasss.kittytune.ui.upload.UploadService.start(context)
        }
        waitFor("no progress") { texts().any { it.endsWith(" 40") } }
        state.value = com.alananasss.kittytune.data.upload.UploadState.Uploading(com.alananasss.kittytune.data.upload.UploadStep.TRANSCODING, 0.7f)
        waitFor("not updated") { texts().any { it.endsWith(" 70") } }
        state.value = com.alananasss.kittytune.data.upload.UploadState.Success("soundcloud:tracks:1", "Midnight Kitty")
        waitFor("no outcome") { texts().any { "Midnight Kitty" in it } && texts().none { it.endsWith(" 70") } }
        manager.cancelAll()
        run.runOnMainSync { form.reset() }
    }
}
