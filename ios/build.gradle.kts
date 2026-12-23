plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * The iOS app. It compiles the Android app's own sources, listed in ported.txt, next to:
 *  - src/compat: the few Android and Java types those sources name, rebuilt on Apple's frameworks;
 *  - src/iosMain: what only exists on iOS (player, FairPlay, entry point).
 * A fix made in :app is therefore a fix here too. Nothing is copied.
 */
val ported = file("ported.txt").readLines().filterTo(HashSet()) { it.isNotBlank() && !it.startsWith("#") }
val androidSources = rootProject.file("app/src/main/java")

/** R.string for the shared sources, plus one Localizable.strings per language for the app bundle. */
@CacheableTask
abstract class AndroidStrings : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.RELATIVE) abstract val res: DirectoryProperty
    @get:OutputDirectory abstract val kotlinOut: DirectoryProperty
    @get:OutputDirectory abstract val bundleOut: DirectoryProperty

    private fun read(folder: File): Map<String, String> {
        val strings = LinkedHashMap<String, String>()
        folder.listFiles { f -> f.extension == "xml" }.orEmpty().sorted().forEach { file ->
            val nodes = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).getElementsByTagName("string")
            for (i in 0 until nodes.length) (nodes.item(i) as org.w3c.dom.Element).let { strings[it.getAttribute("name")] = unescape(it.textContent) }
        }
        return strings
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
        val names = base.keys.toList()
        val pkg = kotlinOut.get().dir("com/alananasss/kittytune").asFile.apply { deleteRecursively(); mkdirs() }
        pkg.resolve("R.kt").writeText(buildString {
            appendLine("package com.alananasss.kittytune\n\nobject R {\n    object string {")
            names.forEachIndexed { i, n -> appendLine("        const val `$n` = $i") }
            appendLine("    }\n}\n")
            appendLine("internal val stringResourceNames: List<String> = \"\"\"\n${names.joinToString("\n")}\n\"\"\".trim().lines()")
        })
        val out = bundleOut.get().asFile.apply { deleteRecursively() }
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
    kotlinOut = layout.buildDirectory.dir("generated/strings/kotlin")
    bundleOut = layout.buildDirectory.dir("generated/strings/bundle")
}.map { it.kotlinOut }

kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "KittyTuneKit"
            isStatic = true
        }
    }
    compilerOptions {
        // The compat layer completes kotlin.text and friends with what the JVM adds to them.
        freeCompilerArgs.add("-Xallow-kotlin-package")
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
            kotlin.srcDir(androidSources)
            val (listed, root) = ported to androidSources
            kotlin.include { it.isDirectory || !it.file.startsWith(root) || it.path in listed }
            dependencies {
                val compose = libs.versions.composeMultiplatform.get()
                implementation("org.jetbrains.compose.runtime:runtime:$compose")
                implementation("org.jetbrains.compose.foundation:foundation:$compose")
                implementation("org.jetbrains.compose.material3:material3:$compose")
                implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation("io.ktor:ktor-client-darwin:${libs.versions.ktor.get()}")
                implementation("com.squareup.okio:okio:3.19.0")
                implementation("io.coil-kt.coil3:coil-compose:3.7.0")
                implementation("io.coil-kt.coil3:coil-network-ktor3:3.7.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
                implementation("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
                implementation("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
                implementation("org.jetbrains.kotlinx:kotlinx-collections-immutable:0.4.0")
                implementation(libs.reorderable)
                implementation(libs.material.kolor)
                implementation("org.jetbrains.kotlinx:atomicfu:0.29.0")
            }
        }
        iosTest.dependencies { implementation(kotlin("test")) }
    }
}
