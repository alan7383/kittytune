plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

/**
 * The iOS app. It compiles the Android app's own sources, listed in ported.txt, next to:
 *  - src/compat: the few Android and Java types those sources name, rebuilt on Apple's frameworks;
 *  - src/iosMain: what only exists on iOS (player, FairPlay, entry point).
 * A fix made in :app is therefore a fix here too: build/ported only mirrors them.
 */
abstract class PortedSources : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val sources: ConfigurableFileCollection
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE) abstract val modules: ConfigurableFileCollection
    @get:Internal abstract val root: DirectoryProperty
    @get:OutputDirectory abstract val out: DirectoryProperty

    @TaskAction
    fun run() {
        val target = out.get().asFile.apply { deleteRecursively() }
        modules.forEach { f -> place(f, target).apply { parentFile.mkdirs() }.writeText(adapt(f.readText().replace("\r\n", "\n"))) }
        sources.forEach { f -> target.resolve(f.relativeTo(root.get().asFile)).apply { parentFile.mkdirs() }.writeText(adapt(f.readText().replace("\r\n", "\n"))) }
    }

    private fun place(module: File, target: File) = target.resolve("modules/" + module.path.replace('\\', '/').substringAfter("/src/main/").substringAfter('/'))

    /** The JVM idioms no library can provide; each keeps its line, so that errors point at the original. */
    private fun adapt(text: String): String {
        val s = text.replace(Regex("""object\s*:\s*(?:com\.google\.gson\.reflect\.)?TypeToken<(.+)>\(\)\s*\{\s*\}\.type"""), "com.google.gson.reflect.typeToken<$1>()")
            .replace(Regex("""\b(?:java\.util\.)?LinkedHashMap(<[^()=]*>)?\(([^(),]+), ([\d.]+f), true\)"""), "java.util.AccessOrderMap$1($2, $3, true)")
            .replace(Regex("""(fun removeEldestEntry\(eldest: )(?:Mutable)?Map\.(?:Mutable)?Entry<(.*)>\??\)"""), "$1MutableMap.MutableEntry<$2>)")
            .replace(Regex("""\bArray<(\w+)>::class\.java"""), "com.google.gson.reflect.arrayClass<$1>()")
            .replace(Regex("""\bString\(Character\.toChars\((\w+)\)\)"""), "Character.toChars($1).concatToString()")
            // The C++ library's functions, written again in Kotlin.
            .let { t -> Regex("""\b(?:class|object)\s+(\w+)""").find(t)?.groupValues?.get(1).let { owner -> t.replace(Regex("""\bexternal (fun (native\w+)\(([^)]*)\)(?::\s*\w+)?)""")) { m ->
                "${m.groupValues[1]} = com.alananasss.kittytune.audio.dsp.${owner}Natives.${m.groupValues[2]}(${Regex("""(\w+)\s*:""").findAll(m.groupValues[3]).joinToString { it.groupValues[1] }})" } } }
            .replace(Regex("""\.parse\((\w+), Instant::from\)"""), ".parseInstant($1)")
            .replace(Regex("""(onAudioDevices(?:Added|Removed)\(\w+: Array<out AudioDeviceInfo>)\?"""), "$1")
            .replace(Regex("""@(?:kotlin\.)?(?:jvm\.)?Throws\([^)]*\)"""), "")
            .replace(Regex("""(fun onReceive\(\w+: Context)\?(, \w+: [\w.]*Intent)\?"""), "$1$2")
            .replace(Regex("""\bnativeCanvas\b"""), "androidCanvas")
            .replace(Regex("""\bevent\.nativeKeyEvent\b"""), "event.androidKeyEvent").replace("import android.view.KeyEvent as AndroidKeyEvent", "import android.view.KeyEvent as AndroidKeyEvent")
            .replace(Regex("""\.setCharAt\((\w+), (\w+)\)"""), "[$1] = $2").replace(Regex("""\breturn String\((\w+)\)"""), "return $1.concatToString()")
            // What a web page calls is found by reflection on Android; here each method says its name.
            .replace(Regex("""object(?: : Any\(\))? \{(\s+)@(?:android\.webkit\.)?JavascriptInterface"""), "object : android.webkit.JsBridge() {$1@JavascriptInterface")
            .replace(Regex("""\n\) \{(\s+)@JavascriptInterface"""), "\n) : android.webkit.JsBridge() {$1@JavascriptInterface")
            .replace(Regex("""@(?:android\.webkit\.)?JavascriptInterface(\s+)fun (\w+)\(\)"""), "init { listen(\"$2\") { $2() } }$1fun $2()")
            .replace(Regex("""@(?:android\.webkit\.)?JavascriptInterface(\s+)fun (\w+)\((\w+: String\??)\)"""), "init { listen(\"$2\") { $2(it) } }$1fun $2($3)")
            .let { text -> if ("import android.webkit.WebView" !in text) text else text.replace(Regex("""\b(view|v|window): WebView\?(?=[,)])"""), "$1: WebView") }
            // Here the text engine serves one thread: measured beside the screen's own text, a song's lines closed the app.
            // They are measured on the main thread, one at a time, and the screen gets its turn between two.
            .replace(Regex("""withContext\(Dispatchers\.Default\)( \{\s*val normalStyle = stableNormalTextStyle)"""), "withContext(Dispatchers.Main)$1")
            .replace("val layout = measureSyllablesAndDetermineAnimation(", "kotlinx.coroutines.yield(); val layout = measureSyllablesAndDetermineAnimation(")
            // What is said of the device: an iPhone runs no Android.
            .replace(Regex("""listOf\(\s*"Model" to "[^"]*",[\s\S]*?SUPPORTED_ABIS\.joinToString\(", "\)\s*\)"""), "AppleDevice.facts()")
            .replace("\"Android \${android.os.Build.VERSION.RELEASE} (SDK \${android.os.Build.VERSION.SDK_INT})\"", "com.alananasss.kittytune.utils.AppleDevice.system")
            .replace("\"\${android.os.Build.MANUFACTURER} \${android.os.Build.MODEL}\"", "com.alananasss.kittytune.utils.AppleDevice.model")
            .replace("(Android \${android.os.Build.VERSION.RELEASE}, \${android.os.Build.MANUFACTURER} \${android.os.Build.MODEL})", "(\${com.alananasss.kittytune.utils.AppleDevice.system}, \${com.alananasss.kittytune.utils.AppleDevice.model})")
            .replace(Regex(""",\s*\{ shape ->\s*var androidAutoLyrics[\s\S]*?\n {28}\}"""), "")
            // iOS lets no app hear the others.
            .replace("options = listOf(RecognitionAudioSource.MIC, RecognitionAudioSource.DEVICE)", "options = listOf(RecognitionAudioSource.MIC)")
            .replace("!locales.isEmpty &&", "!locales.isEmpty() &&")
            .replace("effect.output", "effect.getOutput()")
            // Every frame is painted whole: see StillBlur.kt.
            .replace("import androidx.compose.ui.draw.blur\n", "import com.alananasss.kittytune.ui.modifiers.blur\n")
            // A light ground behind a dark cover showed as a thin line around its corners.
            .let { text -> if ("AnimatedArtwork(" !in text) text else text.replace(Regex("""(\.clip\(RoundedCornerShape\((\d+)\.dp\)\)\s+)\.background\(MaterialTheme\.colorScheme\.surfaceVariant\)""")) { "${it.groupValues[1]}.then(com.alananasss.kittytune.ui.modifiers.undercoat(MaterialTheme.colorScheme.surfaceVariant, ${it.groupValues[2]}.dp))" } }
            .replace("        ArtworkPlaceholder(Modifier.fillMaxSize())\n\n        if (gyroscopeActive", "        ArtworkPlaceholder(Modifier.fillMaxSize().then(com.alananasss.kittytune.ui.modifiers.insideCorners))\n\n        if (gyroscopeActive")
            // The player came up half transparent, its words over those of the page below, which was painted along with it.
            .replace("            ) + fadeIn(animationSpec = tween(400)),\n            exit = slideOutVertically(\n                targetOffsetY = { it },\n                animationSpec = tween(350, easing = FastOutLinearInEasing)\n            ) + fadeOut(animationSpec = tween(350)),", "            ),\n            exit = slideOutVertically(\n                targetOffsetY = { it },\n                animationSpec = tween(350, easing = FastOutLinearInEasing)\n            ),")
            // What moves all along a song does so at a calmer pace: see Calm.kt.
            .replace("import androidx.compose.animation.core.rememberInfiniteTransition\n", "import com.alananasss.kittytune.ui.modifiers.rememberInfiniteTransition\n")
            .replace("androidx.compose.animation.core.rememberInfiniteTransition(", "com.alananasss.kittytune.ui.modifiers.rememberInfiniteTransition(")
            .replace("rememberInfiniteTransition(label = \"playing_bars\")", "rememberInfiniteTransition(\"playing_bars\", if (isPlaying) 100L else 5_000L)")
            .replace("delay(FRAME_TICK_MS)", "delay(FRAME_TICK_MS); com.alananasss.kittytune.ui.modifiers.onScreen()")
            .replace("            withFrameNanos { now ->\n                shown.longValue = clock.step(", "            com.alananasss.kittytune.ui.modifiers.calmFrame(if (clock.isGliding) 16L else 66L) { now ->\n                shown.longValue = clock.step(")
            .replace("if (viewModel.uiIsPlaying) withFrameNanos { } else", "if (viewModel.uiIsPlaying) com.alananasss.kittytune.ui.modifiers.calmFrame { } else")
            .replace("            progress.animateTo(target, animationSpec = spec)", "            com.alananasss.kittytune.ui.modifiers.followSong(progress, target, spec)")
            .replace("offsetX.animateTo(\n                                targetValue = targetValue,\n                                animationSpec = tween(durationMillis = duration, easing = LinearEasing)\n                            )", "com.alananasss.kittytune.ui.modifiers.glide(offsetX, targetValue, duration)")
            .replace("val animatedPanProgress by animateFloatAsState(\n        targetValue = progressFrac,\n        animationSpec = if (snapAnimation) snap() else tween(durationMillis = 1000, easing = LinearEasing),\n        label = \"coverPan\"\n    )", "val animatedPanProgress by com.alananasss.kittytune.ui.modifiers.followingSong(progressFrac, snapAnimation)")
            .replace(Regex("""withFrameMillis \{(\s+val now = System\.currentTimeMillis\(\))"""), "com.alananasss.kittytune.ui.modifiers.calmFrame {$1")
            .replace("withFrameNanos { frameNanos ->\n                val deltaMs", "com.alananasss.kittytune.ui.modifiers.calmFrame { frameNanos ->\n                val deltaMs")
            .replace("withFrameMillis { it }", "com.alananasss.kittytune.ui.modifiers.calmMillis { it }").replace("withFrameMillis { frameTimeMillis ->", "com.alananasss.kittytune.ui.modifiers.calmMillis { frameTimeMillis ->")
            .replace("val frameNanos = withFrameNanos { frameTimeNanos -> frameTimeNanos }", "val frameNanos = com.alananasss.kittytune.ui.modifiers.calmFrame { it }")
            .replace("private const val FRAME_SECONDS = 1f / 30f\nprivate const val FRAME_TICK_MS = 33L", "private const val FRAME_SECONDS = 1f / 16f\nprivate const val FRAME_TICK_MS = 66L")
            // Each line of the lyrics has a blur of its own, drawn again at every frame.
            .replace("line_blur_enabled\", true)", "line_blur_enabled\", false)")
            // Widgets and alarms: see Widgets.kt and Alarms.kt.
            .replace(Regex("""SettingsSubPage\.(WIDGETS|AUDIO_ALARMS),(?= ?SettingsSubPage|\s)"""), "")
            .replace(Regex("""createSearchEntry\((?:(?!createSearchEntry)[\s\S])*?route = "widget_settings"[^\n]*\n[^\n]*\n\s*\),"""), "")
            .replace(Regex("""add \{ shape ->\s+SettingsItem\(\s+shape = shape,\s+title = stringResource\(R\.string\.alarms_title\)[\s\S]*?\n        \}\n"""), "")
            .replace(Regex("""add\(\s+DockOptionItem\(\s+Icons\.Rounded\.Alarm,[\s\S]*?\n                \}\)"""), "")
            .replace("Tile(\"alarm\", R.string.alarm_wake_up_with),", "")
            // A paired device is on the same Wi-Fi or nowhere: on a drive it was looked for at every song, thirty seconds each time.
            .replace("if (devices.isEmpty() || SyncLog.sessionPaused) return@withLock 0", "if (devices.isEmpty() || SyncLog.sessionPaused || reason != \"button\" && !ConnectPlatform.canUseLan() && !ConnectPlatform.vpnActive()) return@withLock 0")
            .replace("            http.newCall(request).execute().use { response ->\n                if (response.code == 401) {\n                    NetLog.w(\"sync\"", "            knock(targetHost, targetPort)\n            http.newCall(request).execute().use { response ->\n                if (response.code == 401) {\n                    NetLog.w(\"sync\"")
            // The cat lives in the app only, where it is not announced as something for the home screen.
            .replace("com.alananasss.kittytune.ui.widget.pet.PetConfig.shouldAnnounce(context, prefs.isSetupCompleted())", "false")
            .replace("val pages = PetSetupPage.entries", "val pages = PetSetupPage.entries - PetSetupPage.WIDGET")
            .replace(Regex("""\{ shape ->\s+SettingsItem\(\s+shape = shape,\s+title = stringResource\(R\.string\.pet_add_widget\)[\s\S]*?\n {24}\},"""), "")
            // The name of an Android version, looked up by reflection.
            .replace("Build.VERSION_CODES::class.java.fields.getOrNull(Build.VERSION.SDK_INT)?.name", "(null as String?)")
            // Items reached by reflection on the JVM share a parent here.
            .replace(Regex("""it\.javaClass\.getMethod\("get(\w)(\w+)"\)\.invoke\(it\)""")) { "(it as? com.zionhuang.innertube.models.YTItem)?.${it.groupValues[1].lowercase()}${it.groupValues[2]}" }
            .replace(Regex("""@get:Synchronized(\s+)(va[lr] [^\n]+\n\s*)get\(\)"""), "$1$2@Synchronized get()")
            .replace("@JvmInline", "@kotlin.jvm.JvmInline")
            // Gson's callbacks: the JVM leaves their nullability open, here they are never null.
            .replace(Regex("""\b(json: [\w.]*JsonElement)\?(,\s*typeOfT)"""), "$1$2")
            .replace(Regex("""\b(typeOf(?:T|Src): [\w.]*Type)\?"""), "$1")
            .replace(Regex("""\b(src: [^,\n]+?)\?(,\s*typeOfSrc)"""), "$1$2")
            .replace(Regex("""\b(context: [\w.]*Json(?:Des|S)erializationContext)\?"""), "$1")
            .replace("LocalOverscrollConfiguration", "LocalOverscrollFactory")
            // Java getters of the media3 interface, which Kotlin only turns into properties on the JVM.
            .replace("active.uri", "active.getUri()").replace("active?.uri", "active?.getUri()").replace("active?.responseHeaders", "active?.getResponseHeaders()").replace("active.responseHeaders", "active.getResponseHeaders()")
            // iPhones open SoundCloud's FairPlay rendition, Android phones the Widevine one.
            .replace("\"ctr-encrypted-hls\"", "\"cbc-encrypted-hls\"")
            .replace("import java.util.logging.Level.INFO", "import java.util.logging.INFO")
            .replace("import java.lang.Character.Unicode", "import kotlin.Character.Unicode")
            .replace(Regex("""\bDispatchers\.IO\b"""), "Dispatchers.ioPool")
            .replace(Regex("""create\(modelClass: Class<T>\)"""), "create(modelClass: kotlin.reflect.KClass<T>, extras: androidx.lifecycle.viewmodel.CreationExtras)")
            .replace("androidx.lifecycle.viewmodel.compose.viewModel", "androidx.lifecycle.compat.viewModel")
            .replace(Regex("""\s*decorFitsSystemWindows = false,?"""), "\n")
        return if ("@Synchronized" in s) locked(s) else s
    }

    /** @Synchronized becomes synchronized(this) around the body, whose end the indentation gives. */
    private fun locked(text: String): String {
        val lines = text.lines().toMutableList()
        var i = 0
        while (i < lines.size) {
            if (Regex("""@Synchronized\b""") !in lines[i]) { i++; continue }
            lines[i] = lines[i].replace(Regex("""@Synchronized\s?"""), "")
            val margin = lines[i].takeWhile { it == ' ' }.length
            var head = i
            while (!Regex("""\bfun\b|\bget\(\)""").containsMatchIn(lines[head])) head++
            val indent = lines[head].takeWhile { it == ' ' }.length.coerceAtLeast(margin.takeIf { head == i } ?: 0)
            // The signature ends where its parentheses close; the body starts at the next { or =.
            var depth = 0; var opened = false; var row = head; var column = -1
            search@ while (row < lines.size) {
                for ((c, ch) in lines[row].withIndex()) when {
                    ch == '(' -> { depth++; opened = true }
                    ch == ')' -> depth--
                    opened && depth == 0 && (ch == '{' || ch == '=') -> { column = c; break@search }
                }
                row++
            }
            val block = lines[row][column] == '{'
            var end = row
            if (!(block && lines[row].trimEnd().endsWith("}")) && !(!block && lines[row].substring(column + 1).isNotBlank() && !continues(lines, row, indent))) {
                end = row + 1
                while (end < lines.size && !(lines[end].isNotBlank() && lines[end].takeWhile { it == ' ' }.length <= indent)) end++
                // A closing bracket belongs to the body; anything else at this level is the next member.
                if (end >= lines.size || lines[end].trim().firstOrNull() !in listOf('}', ')')) { end--; while (lines[end].isBlank()) end-- }
                else if (!block && lines[end].trim() == "}" && lines[row].count { it == '{' } == lines[row].count { it == '}' }) { end--; while (lines[end].isBlank()) end-- }
            }
            lines[end] = if (block) lines[end].trimEnd().removeSuffix("}") + "} }" else lines[end] + " }"
            lines[row] = lines[row].substring(0, column + 1) + (if (block) " synchronized(this) {" else " synchronized(this) {") + lines[row].substring(column + 1)
            i = head + 1
        }
        return lines.joinToString("\n")
    }

    private fun continues(lines: List<String>, row: Int, indent: Int): Boolean {
        val next = lines.drop(row + 1).firstOrNull { it.isNotBlank() } ?: return false
        return next.takeWhile { it == ' ' }.length > indent || next.trim().first() in ")." || (next.trim() == "}" && lines[row].count { it == '{' } > lines[row].count { it == '}' })
    }
}

val portedSources = tasks.register<PortedSources>("portedSources") {
    val ported = file("ported.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    root = rootProject.file("app/src/main/java")
    sources.from(ported.map { root.file(it) })
    // The small libraries next to the app come whole.
    modules.from(listOf("innertube", "lrclib", "kugou", "shazamkit").map { rootProject.fileTree("$it/src/main") { include("**/*.kt"); exclude("**/BrotliEncoder.kt") } })
    out = layout.buildDirectory.dir("ported")
}

/** R.string for the shared sources, plus one Localizable.strings per language for the app bundle. */
@CacheableTask
abstract class AndroidStrings : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val res: DirectoryProperty
    /** Raw files only the iOS app has. */
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val extra: DirectoryProperty
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val icons: DirectoryProperty
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val font: ConfigurableFileCollection
    @get:OutputDirectory abstract val kotlinOut: DirectoryProperty
    @get:OutputDirectory abstract val bundleOut: DirectoryProperty

    private fun read(folder: File): Map<String, String> {
        val strings = LinkedHashMap<String, String>()
        folder.listFiles { f -> f.extension == "xml" }.orEmpty().sorted().forEach { file ->
            val nodes = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            for (i in 0 until nodes.length) (nodes.item(i) as org.w3c.dom.Element).let { strings[it.getAttribute("name")] = unescape(it.textContent) }
        }
        folder.listFiles { f -> f.extension == "xml" }.orEmpty().sorted().forEach { file ->
            val nodes = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("plurals")
            for (i in 0 until nodes.length) (nodes.item(i) as org.w3c.dom.Element).let { p ->
                val items = p.getElementsByTagName("item")
                for (k in 0 until items.length) (items.item(k) as org.w3c.dom.Element).let { strings["${p.getAttribute("name")}#${it.getAttribute("quantity")}"] = unescape(it.textContent) }
            }
        }
        return strings
    }

    /**
     * Vectors keep their XML, with Android's own colours written out; what only widgets and launchers draw is left out.
     * A path painted in a colour of the theme keeps its name: MaterialYouVectorDrawable fills it in.
     */
    private fun drawables(target: File): List<String> {
        target.apply { deleteRecursively(); mkdirs() }
        return (listOf("drawable", "drawable-nodpi").flatMap { res.get().dir(it).asFile.listFiles().orEmpty().toList() } + icons.get().asFile.listFiles().orEmpty()).sortedBy { it.name }.mapNotNull { f ->
            if (f.extension != "xml") { f.copyTo(target.resolve(f.name), true); return@mapNotNull f.name }
            val text = f.readText()
            if (!Regex("<vector[\\s>]").containsMatchIn(text)) return@mapNotNull null
            target.resolve(f.name).writeText(text.replace(Regex("\"(@android:color/|@color/)white\""), "\"#FFFFFFFF\"").replace(Regex("\"@android:color/black\""), "\"#FF000000\"")
                .replace("\"@android:color/transparent\"", "\"#00000000\"").replace(Regex("tint=\"\\?(android:)?attr/\\w+\""), "tint=\"#FFFFFFFF\""))
            f.name
        }
    }

    /** Android's own rules: blanks collapse outside quotes, then backslash escapes apply. */
    private fun unescape(raw: String): String {
        val out = StringBuilder(); var quoted = false; var i = 0
        val text = raw.trim()
        while (i < text.length) {
            val c = text[i++]
            when {
                c == '\\' && i < text.length -> when (val e = text[i++]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    'u' -> { out.append(text.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                    else -> out.append(e)
                }
                c == '"' -> quoted = !quoted
                c.isWhitespace() && !quoted -> if (out.lastOrNull() != ' ') out.append(' ')
                else -> out.append(c)
            }
        }
        return out.toString()
    }

    @TaskAction
    fun run() {
        val base = read(res.get().dir("values").asFile)
        val names = base.keys.filter { '#' !in it }
        val plurals = base.keys.filter { '#' in it }.map { it.substringBefore('#') }.distinct()
        val pkg = kotlinOut.get().dir("com/alananasss/kittytune").asFile.apply { deleteRecursively(); mkdirs() }
        val out = bundleOut.get().asFile.apply { deleteRecursively() }
        val pictures = drawables(out.resolve("drawable"))
        val raw = listOf(res.get().dir("raw").asFile, extra.get().asFile).flatMap { it.listFiles().orEmpty().toList() }.filter { it.extension != "xml" }.sortedBy { it.name }.map { it.copyTo(out.resolve("raw/${it.name}"), true).name }
        val fonts = font.files.sortedBy { it.name }.map { it.copyTo(out.resolve("font/${it.name}"), true).name }
        pkg.resolve("R.kt").writeText(buildString {
            appendLine("package com.alananasss.kittytune\n\nobject R {\n    object string {")
            names.forEachIndexed { i, n -> appendLine("        const val `$n` = $i") }
            appendLine("    }\n    object plurals {")
            plurals.forEachIndexed { i, n -> appendLine("        const val `$n` = ${0x10000 + i}") }
            appendLine("    }\n    object drawable {")
            pictures.forEachIndexed { i, n -> appendLine("        const val `${n.substringBeforeLast('.')}` = ${0x20000 + i}") }
            // Launcher icons are adaptive on Android; ios/icons holds each of them drawn.
            appendLine("    }\n    object mipmap {")
            pictures.forEachIndexed { i, n -> if (n.startsWith("sc_ic_") || n.startsWith("ic_launcher.")) appendLine("        const val `${n.substringBeforeLast('.')}` = ${0x20000 + i}") }
            appendLine("    }\n    object font {")
            fonts.forEachIndexed { i, n -> appendLine("        const val `${n.substringBeforeLast('.')}` = ${0x40000 + i}") }
            appendLine("    }\n    object array { const val com_google_android_gms_fonts_certs = 0")
            appendLine("    }\n    object raw {")
            raw.forEachIndexed { i, n -> appendLine("        const val `${n.substringBeforeLast('.')}` = ${0x30000 + i}") }
            appendLine("    }\n}\n")
            appendLine("internal val rawResourceNames: List<String> = listOf(${raw.joinToString { "\"$it\"" }})")
            appendLine("internal val fontResourceNames: List<String> = listOf(${fonts.joinToString { "\"$it\"" }})")
            appendLine("internal val pluralResourceNames: List<String> = \"\"\"\n${plurals.joinToString("\n")}\n\"\"\".trim().lines()")
            appendLine("internal val drawableResourceNames: List<String> = \"\"\"\n${pictures.joinToString("\n")}\n\"\"\".trim().lines()")
            appendLine("internal val stringResourceNames: List<String> = \"\"\"\n${names.joinToString("\n")}\n\"\"\".trim().lines()")
        })
        res.get().asFile.listFiles { f -> f.name == "values" || f.name.matches(Regex("values-[a-z]{2}(-r[A-Z]{2})?")) }.orEmpty().forEach { folder ->
            val strings = if (folder.name == "values") base else read(folder)
            if (strings.isEmpty()) return@forEach
            val language = folder.name.removePrefix("values").removePrefix("-").replace("-r", "-").ifEmpty { "en" }
            out.resolve("$language.lproj").apply { mkdirs() }.resolve("Localizable.strings").writeText(
                strings.entries.joinToString("\n") { (k, v) -> "\"$k\" = \"${v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")}\";" })
        }
    }
}

val androidStrings = tasks.register<AndroidStrings>("androidStrings") {
    res = rootProject.file("app/src/main/res")
    extra = file("raw")
    icons = file("icons")
    font.from(rootProject.file("app/src/main/res/font/sfprodisplaybold.ttf"), rootProject.file("wear-common/src/main/res/font/kittytune_flex.ttf"))
    kotlinOut = layout.buildDirectory.dir("generated/strings/kotlin")
    bundleOut = layout.buildDirectory.dir("generated/strings/bundle")
}.map { it.kotlinOut }

kotlin {
    // The framework Swift links is :ios-framework.
    iosArm64(); iosSimulatorArm64()
    compilerOptions {
        // The compat layer completes kotlin.text and friends with what the JVM adds to them.
        freeCompilerArgs.addAll("-Xallow-kotlin-package", "-Xexpect-actual-classes")
        optIn.addAll(
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.ui.ExperimentalComposeUiApi",
            "kotlin.ExperimentalStdlibApi",
            "kotlin.experimental.ExperimentalNativeApi",
            "kotlinx.cinterop.ExperimentalForeignApi",
            "kotlinx.cinterop.BetaInteropApi",
        )
    }
    sourceSets {
        iosMain {
            kotlin.srcDir("src/compat")
            kotlin.srcDir(androidStrings)
            kotlin.srcDir(portedSources.map { it.out })
            dependencies {
                val compose = libs.versions.composeMultiplatform.get()
                implementation("org.jetbrains.compose.runtime:runtime:$compose")
                implementation("org.jetbrains.compose.foundation:foundation:$compose")
                implementation("org.jetbrains.compose.material3:material3:$compose")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
                implementation("org.jetbrains.skiko:skiko-skottie:0.156.1")
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.json)
                implementation(libs.ktor.client.encoding)
                implementation(libs.accompanist.lyrics.core)
                implementation("io.ktor:ktor-client-websockets:${libs.versions.ktor.get()}")
                implementation("io.ktor:ktor-client-darwin:${libs.versions.ktor.get()}")
                implementation("com.squareup.okio:okio:3.19.0")
                implementation("io.coil-kt.coil3:coil-compose:3.7.0")
                implementation("io.coil-kt.coil3:coil-network-ktor3:3.7.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
                implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
                implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.4.0")
                implementation(libs.androidx.room.runtime)
                implementation("androidx.sqlite:sqlite-bundled:2.6.2")
                implementation(libs.reorderable)
                implementation(libs.aboutlibraries.core)
                implementation(libs.material.kolor)
                implementation("org.jetbrains.kotlinx:atomicfu:0.29.0")
                implementation("org.jetbrains.kotlinx:kotlinx-datetime:0.8.0")
                implementation("org.jetbrains.compose.components:components-resources:$compose")
            }
        }
        iosTest.dependencies { implementation(kotlin("test")) }
    }
}

// By default the tests get a simulator that was never started, without the system's audio server:
// -Psimulator=UDID runs them in one that is.
tasks.withType<org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest>().configureEach {
    providers.gradleProperty("simulator").orNull?.let { device = it; standalone = false }
}

dependencies {
    listOf("kspIosArm64", "kspIosSimulatorArm64").forEach {
        add(it, project(":ios-processor"))
        add(it, libs.androidx.room.compiler)
    }
}
