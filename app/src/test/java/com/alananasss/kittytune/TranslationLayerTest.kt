package com.alananasss.kittytune

import com.alananasss.kittytune.data.translation.AiModelCatalog
import com.alananasss.kittytune.data.translation.DeepLKeylessProfile
import com.alananasss.kittytune.data.translation.Formality
import com.alananasss.kittytune.data.translation.LyricsToTranslate
import com.alananasss.kittytune.data.translation.LyricsTranslation
import com.alananasss.kittytune.data.translation.LyricsTranslationStatus
import com.alananasss.kittytune.data.translation.LyricsTranslationStatus.Stage
import com.alananasss.kittytune.data.translation.OpenRouterSignIn
import com.alananasss.kittytune.data.translation.TranslationAsk
import com.alananasss.kittytune.data.translation.TranslationCache
import com.alananasss.kittytune.data.translation.TranslationClient
import com.alananasss.kittytune.data.translation.TranslationConfig
import com.alananasss.kittytune.data.translation.TranslationEngine
import com.alananasss.kittytune.data.translation.TranslationException
import com.alananasss.kittytune.data.translation.TranslationFailure
import com.alananasss.kittytune.data.translation.TranslationHttp
import com.alananasss.kittytune.data.translation.TranslationKind
import com.alananasss.kittytune.data.translation.TranslationLanguages
import com.alananasss.kittytune.data.translation.TranslationProvider
import com.alananasss.kittytune.data.translation.encodeTranslationOrder
import com.alananasss.kittytune.data.translation.decodeTranslationOrder
import com.alananasss.kittytune.data.translation.TranslationStyle
import com.alananasss.kittytune.data.translation.TranslationTrigger
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

/** The translation layer against a made-up network: nothing here reaches a real service. The same file in both apps. */
class TranslationLayerTest {

    private class Answer(val status: Int, val body: String, val headers: Map<String, String> = emptyMap())

    private class Sent(val url: String, val request: Request, val body: String) {
        val json: JsonObject get() = JsonParser.parseString(body).asJsonObject
        val google: String get() = (request.body as FormBody).value(0)
    }

    private val sent = CopyOnWriteArrayList<Sent>()
    private var service: suspend (Sent) -> Answer = { Answer(500, "") }
    private var config = TranslationConfig()
    private var clock = 1_000_000L

    private val http = TranslationHttp {
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val seen = Sent(request.url.toString(), request, request.body?.let { Buffer().also(it::writeTo).readUtf8() }.orEmpty())
            sent += seen
            val answer = runBlocking { service(seen) }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(answer.status).message("fake")
                .apply { answer.headers.forEach { (name, value) -> header(name, value) } }
                .body(answer.body.toResponseBody("application/json".toMediaType())).build()
        }.build()
    }
    private val dir: File = Files.createTempDirectory("translations").toFile().apply { deleteOnExit() }
    private val keyless = DeepLKeylessProfile(
        instanceId = "00000000-0000-4000-8000-000000000001",
        sessionId = "00000000-0000-4000-8000-000000000002",
        osVersion = "16",
        deviceModel = "Pixel 9 Pro",
        cpuAbi = "aarch64",
    )
    private fun newEngine() = TranslationEngine(
        TranslationClient(http, now = { clock }, pause = {}, keylessProfile = { keyless }),
        TranslationCache { dir },
        { config },
        { clock },
    )
    private val engine = newEngine()

    // Google's answer: the translated text cut into segments that do not follow the lines.
    private fun googleAnswer(text: String): Answer {
        val cut = text.length / 2
        val segments = JsonArray().apply {
            listOf(text.take(cut), text.drop(cut)).filter { it.isNotEmpty() }.forEach { part -> add(JsonArray().apply { add(part); add("original") }) }
        }
        return Answer(200, JsonArray().apply { add(segments); add("ru") }.toString())
    }

    private fun google(translate: (String) -> String = { "en $it" }): suspend (Sent) -> Answer =
        { googleAnswer(it.google.split("\n").joinToString("\n") { line -> translate(line) }) }

    private fun openAiAnswer(lines: List<String>): Answer {
        val content = JsonObject().apply { add("lines", JsonArray().apply { lines.forEach { add(it) } }) }.toString()
        return Answer(200, """{"choices":[{"finish_reason":"stop","message":{"content":${JsonParser.parseString(com.google.gson.Gson().toJson(content))}}}]}""")
    }

    private fun askedLines(prompt: String): List<String> =
        JsonParser.parseString(prompt.substring(prompt.indexOf("{\"lines\""))).asJsonObject.getAsJsonArray("lines").map { it.asString }

    private fun userMessage(sent: Sent) = sent.json.getAsJsonArray("messages").last().asJsonObject.get("content").asString

    private suspend fun lyrics(
        lines: List<String>, target: String = "en", ask: TranslationAsk? = null, source: Map<String, String> = emptyMap(), own: Boolean = false,
        engine: TranslationEngine = this.engine,
    ): Pair<Map<String, String>, LyricsTranslationStatus> {
        var last: Pair<Map<String, String>, LyricsTranslationStatus>? = null
        LyricsTranslation.run(LyricsToTranslate(lines, source, own), target, ask, engine) { shown, status -> last = shown to status }
        return last!!
    }

    private val russian = listOf("Привет, как дела", "Я иду домой один", "Ночь такая длинная")

    // --- Issue #215 ---------------------------------------------------------------------------------------------------

    @Test
    fun `a refused song says why, is not remembered as translated, and is there on the next try`() = runBlocking {
        service = { Answer(429, "<html>Sorry</html>") }
        val (shown, refused) = lyrics(russian)
        assertTrue(shown.isEmpty())
        assertEquals(Stage.FAILED, refused.stage)
        assertEquals(TranslationFailure.RATE_LIMIT, refused.failure)

        service = google()
        // The app was restarted, or the song played again later.
        val (now, done) = lyrics(russian, engine = newEngine())
        assertEquals(Stage.DONE, done.stage)
        assertEquals("en Привет, как дела", now["Привет, как дела"])
    }

    @Test
    fun `a service that said to wait is left alone until then, unless the user asks`() = runBlocking {
        service = { Answer(429, "", mapOf("Retry-After" to "60")) }
        lyrics(russian)
        assertEquals("a refusal is not repeated", 1, sent.size)
        lyrics(listOf("Другая песня совсем"))
        assertEquals("another song waits as well", 1, sent.size)

        service = google()
        assertEquals(Stage.DONE, lyrics(russian, ask = TranslationAsk.RETRY).second.stage)
        clock += 61_000
        assertEquals(Stage.DONE, lyrics(listOf("Другая песня совсем")).second.stage)
    }

    @Test
    fun `a whole song is one request, and romanising it is one more`() = runBlocking {
        val song = (1..60).map { "Строка номер ${"а".repeat(it)}" }
        service = google()
        assertEquals(Stage.DONE, lyrics(song).second.stage)
        assertEquals(1, sent.size)
        sent.clear()
        service = { Answer(200, """[[["","",null,"${it.google.split(" | ").indices.joinToString(" | ") { i -> "r$i" }}"]]]""") }
        val read = engine.romanize(song + "Already Latin")
        assertEquals(60, read.lines.size)
        assertEquals("r0", read.lines[song[0]])
        assertTrue("${sent.size} requests", sent.size <= 2)
    }

    @Test
    fun `lines the service merged are asked again instead of paired up wrongly`() = runBlocking {
        service = { sent ->
            val lines = sent.google.split("\n")
            if (lines.size > 1) googleAnswer("merged into one") else googleAnswer("en ${lines[0]}")
        }
        val (shown, status) = lyrics(russian)
        assertEquals(Stage.DONE, status.stage)
        russian.forEach { assertEquals("en $it", shown[it]) }
    }

    @Test
    fun `what arrived before a refusal is kept, and only the rest is asked for`() = runBlocking {
        val song = (1..60).map { "Строка $it " + "слово ".repeat(20).trim() }
        var requests = 0
        service = { if (++requests == 2) Answer(429, "") else google()(it) }
        val (shown, status) = lyrics(song)
        assertEquals(Stage.PARTIAL, status.stage)
        assertTrue(shown.size in 1 until 60)
        assertEquals(60, status.wanted)

        sent.clear()
        val (all, done) = lyrics(song, ask = TranslationAsk.RETRY)
        assertEquals(Stage.DONE, done.stage)
        assertEquals(60, all.size)
        assertEquals(60 - shown.size, sent.sumOf { it.google.split("\n").size })
    }

    @Test
    fun `the button translates again, and a refusal then loses nothing`() = runBlocking {
        service = google { "old $it" }
        lyrics(russian)
        service = google { "new $it" }
        assertEquals("known, so not asked again", "old ${russian[0]}", lyrics(russian).first[russian[0]])
        assertEquals("new ${russian[0]}", lyrics(russian, ask = TranslationAsk.AGAIN).first[russian[0]])
        service = { Answer(429, "") }
        val (shown, status) = lyrics(russian, ask = TranslationAsk.AGAIN)
        assertEquals("new ${russian[0]}", shown[russian[0]])
        assertEquals(TranslationFailure.RATE_LIMIT, status.failure)
    }

    @Test
    fun `asked by hand, even lines taken for the reader's own are translated and stay so`() = runBlocking {
        val song = listOf("the night is mine and you are my love", "oh yeah")
        service = google { "same $it" }
        assertEquals(Stage.NOTHING, lyrics(song).second.stage)
        assertEquals(0, sent.size)
        assertEquals(2, lyrics(song, ask = TranslationAsk.AGAIN).first.size)
        assertEquals("remembered for this song", 2, lyrics(song).first.size)
    }

    @Test
    fun `set to manual, nothing leaves until the button is pressed`() = runBlocking {
        config = TranslationConfig(trigger = TranslationTrigger.MANUAL)
        service = google()
        assertEquals(Stage.WAITING, lyrics(russian).second.stage)
        assertEquals(0, sent.size)
        assertEquals(Stage.DONE, lyrics(russian, ask = TranslationAsk.RETRY).second.stage)
        assertEquals("shown by itself next time", Stage.DONE, lyrics(russian).second.stage)
        assertEquals(1, sent.size)
    }

    // --- What came with the lyrics --------------------------------------------------------------------------------------

    @Test
    fun `lines the source did not translate are completed by the service`() = runBlocking {
        service = google()
        val (shown, status) = lyrics(russian, source = mapOf(russian[0] to "Hello, how are you"))
        assertEquals("Hello, how are you", shown[russian[0]])
        assertEquals("en ${russian[1]}", shown[russian[1]])
        assertEquals(1, status.fromSource)
        assertFalse(status.allFromSource)
    }

    @Test
    fun `a source translation in another language is not shown, unless it is the listener's own`() = runBlocking {
        val chinese = russian.associateWith { "你好世界朋友" }
        service = google()
        assertEquals("en ${russian[0]}", lyrics(russian, source = chinese).first[russian[0]])
        assertEquals("你好世界朋友", lyrics(russian, source = chinese, own = true).first[russian[0]])
        config = TranslationConfig(preferSource = false)
        assertEquals("en ${russian[0]}", lyrics(russian, source = russian.associateWith { "From the source" }).first[russian[0]])
    }

    // --- Changing a setting ---------------------------------------------------------------------------------------------

    @Test
    fun `another service, model, prompt or language never shows the old one's words`() = runBlocking {
        service = google()
        lyrics(russian)
        val ai = TranslationConfig("OpenAI", apiKey = "k", endpoint = "https://api.openai.com/v1/chat/completions", model = "one")
        val variants = listOf(
            ai, ai.copy(model = "two"), ai.copy(prompt = "Rhyme. {lineCount}"), ai.copy(style = TranslationStyle.PRONUNCIATION),
            TranslationConfig("CustomOpenAI", endpoint = "https://home.example/v1/chat/completions"),
        )
        variants.forEachIndexed { index, variant ->
            config = variant
            service = { openAiAnswer(askedLines(userMessage(it)).map { line -> "v$index $line" }) }
            assertEquals("v$index ${russian[0]}", lyrics(russian).first[russian[0]])
        }
        config = TranslationConfig()
        service = google { "de $it" }
        assertEquals("de ${russian[0]}", lyrics(russian, target = "de").first[russian[0]])
        sent.clear()
        assertEquals("back to the first, it is still known", "en ${russian[0]}", lyrics(russian).first[russian[0]])
        assertEquals(0, sent.size)
    }

    @Test
    fun `asked twice at once, it is sent once`() = runBlocking {
        service = { delay(100); google()(it) }
        val both = listOf(async { lyrics(russian) }, async { lyrics(russian) }).awaitAll()
        both.forEach { assertEquals(Stage.DONE, it.second.stage) }
        assertEquals(1, sent.size)
    }

    // --- Services -------------------------------------------------------------------------------------------------------

    @Test
    fun `a missing key or address is said before anything is sent`() = runBlocking {
        config = TranslationConfig(TranslationProvider.DEEPL)
        assertEquals(TranslationFailure.MISSING_KEY, engine.translate(listOf("Привет"), "en").failure)
        config = TranslationConfig("OpenAI", endpoint = "https://api.openai.com/v1/chat/completions")
        assertEquals(TranslationFailure.MISSING_KEY, engine.translate(listOf("Привет"), "en").failure)
        config = TranslationConfig("CustomOpenAI")
        assertEquals(TranslationFailure.BAD_ENDPOINT, engine.translate(listOf("Привет"), "en").failure)
        assertEquals(0, sent.size)
    }

    @Test
    fun `a comment keeps its lines`() = runBlocking {
        service = google()
        val comment = "Привет\nКак дела"
        assertEquals("en Привет\nen Как дела", engine.translate(listOf(comment), "en").lines[comment])
    }

    @Test
    fun `DeepL gets its own codes, address and key, and its refusals have their own reasons`() = runBlocking {
        config = TranslationConfig(TranslationProvider.DEEPL, apiKey = "abc:fx")
        service = { Answer(200, """{"translations":[{"text":"Olá"}]}""") }
        assertEquals("Olá", engine.translate(listOf("Привет"), "pt-BR").lines["Привет"])
        assertTrue(sent[0].url.startsWith("https://api-free.deepl.com/"))
        assertEquals("DeepL-Auth-Key abc:fx", sent[0].request.header("Authorization"))
        assertEquals("PT-BR", sent[0].json.get("target_lang").asString)

        val reasons = mapOf(403 to TranslationFailure.AUTHENTICATION, 456 to TranslationFailure.CREDIT_LIMIT, 429 to TranslationFailure.RATE_LIMIT)
        reasons.forEach { (status, failure) ->
            service = { Answer(status, "{}") }
            assertEquals(failure, engine.translate(listOf("Текст $status"), "en", ask = TranslationAsk.RETRY).failure)
        }
        service = { Answer(400, """{"message":"Value for 'target_lang' not supported."}""") }
        assertEquals(TranslationFailure.LANGUAGE_UNSUPPORTED, engine.translate(listOf("Текст"), "xx", ask = TranslationAsk.RETRY).failure)
    }

    @Test
    fun `DeepL without a key uses the Android app's anonymous one-shot request`() = runBlocking {
        config = TranslationConfig(TranslationProvider.DEEPL_FREE)
        service = { Answer(200, """{"translations":[{"text":"Hello"}]}""") }
        assertEquals("Hello", engine.translate(listOf("Привет"), "en").lines["Привет"])
        val request = sent[0].request
        assertEquals("https://oneshot-free.www.deepl.com/v1/translate", sent[0].url)
        assertNull("an anonymous native request has no auth header", request.header("Authorization"))
        assertNull("the browser-extension origin is gone", request.header("Origin"))
        assertEquals("DeepL/26.51(294) Android 16 (Pixel 9 Pro;aarch64)", request.header("User-Agent"))
        assertEquals("Android", request.header("x-app-os-name"))
        assertEquals("16", request.header("x-app-os-version"))
        assertEquals("26.51", request.header("x-app-version"))
        assertEquals("294", request.header("x-app-build"))
        assertEquals("Pixel 9 Pro", request.header("x-app-device"))
        assertEquals("00000000-0000-4000-8000-000000000001", request.header("X-Instance"))
        assertEquals("00000000-0000-4000-8000-000000000001", request.header("Client-Id"))
        assertEquals("00000000-0000-4000-8000-000000000001", request.header("x-app-instance-id"))
        assertEquals("00000000-0000-4000-8000-000000000002", request.header("x-app-session-id"))
        assertEquals("*/*", request.header("Accept"))
        assertEquals("en-US", sent[0].json.get("target_lang").asString)
        assertEquals("translate", sent[0].json.get("usage_type").asString)
        assertFalse("mobile identity travels in the headers, not the JSON", sent[0].json.has("app_information"))
        assertFalse(sent[0].json.has("preserve_formatting"))
        assertFalse(sent[0].json.has("formality"))

        service = { Answer(200, """{"translations":[{"text":"World"}]}""") }
        assertEquals("World", engine.translate(listOf("Мир"), "en").lines["Мир"])
        assertEquals("the install id is reused", request.header("x-app-instance-id"), sent[1].request.header("x-app-instance-id"))
        assertEquals("the session id is reused", request.header("x-app-session-id"), sent[1].request.header("x-app-session-id"))

        service = { Answer(403, "") }
        assertEquals(TranslationFailure.RATE_LIMIT, engine.translate(listOf("Другое"), "en").failure)
    }

    @Test
    fun `DeepL without a key speaks the mobile app's language and formality codes`() = runBlocking {
        config = TranslationConfig(TranslationProvider.DEEPL_FREE, formality = Formality.MORE)
        service = { Answer(200, """{"translations":[{"text":"ok"}]}""") }

        engine.translate(listOf("Привет"), "pt-BR")
        assertEquals("pt-BR", sent[0].json.get("target_lang").asString)
        assertEquals("formal", sent[0].json.get("formality").asString)

        config = config.copy(formality = Formality.LESS)
        engine.translate(listOf("Привет"), "pt-BR")
        assertEquals("formal and informal do not share a cache entry", 2, sent.size)
        assertEquals("informal", sent[1].json.get("formality").asString)

        config = config.copy(formality = Formality.DEFAULT)
        engine.translate(listOf("Привет"), "zh-CN")
        assertEquals("zh-Hans", sent[2].json.get("target_lang").asString)
        assertFalse(sent[2].json.has("formality"))

        engine.translate(listOf("Привет"), "en-GB")
        assertEquals("en-GB", sent[3].json.get("target_lang").asString)
        assertEquals("es-419", TranslationLanguages.deepLKeyless("es-419"))
        assertEquals("he", TranslationLanguages.deepLKeyless("iw"))
        assertEquals("nb", TranslationLanguages.deepLKeyless("no"))
    }

    @Test
    fun `DeepL without a key splits an overlong text at sentence boundaries and rebuilds it`() = runBlocking {
        val sentence = "The night is long and full of stars."
        val long = List(80) { sentence }.joinToString("\n")
        config = TranslationConfig(TranslationProvider.DEEPL_FREE)
        service = { request ->
            val parts = request.json.getAsJsonArray("text").map { it.asString }
            Answer(200, JsonObject().apply {
                add("translations", JsonArray().apply {
                    parts.forEach { part -> add(JsonObject().apply { addProperty("text", part.uppercase()) }) }
                })
            }.toString())
        }

        val out = engine.translate(listOf(long), "en")
        val requested = sent.flatMap { request -> request.json.getAsJsonArray("text").map { it.asString } }
        assertTrue("an overlong text needs more than one request", sent.size >= 2)
        assertTrue("every request stays below the anonymous cap", requested.all { it.length <= 1_400 })
        assertTrue("whole sentences are kept together", requested.dropLast(1).all { it.endsWith(".") })
        assertEquals("the newlines and every translated sentence are rebuilt in order", long.uppercase(), out.lines[long])
    }

    @Test
    fun `DeepL without a key never splits a surrogate pair in an overlong text`() = runBlocking {
        val long = "a" + "😀".repeat(900) + "z"
        config = TranslationConfig(TranslationProvider.DEEPL_FREE)
        service = { request ->
            val parts = request.json.getAsJsonArray("text").map { it.asString }
            Answer(200, JsonObject().apply {
                add("translations", JsonArray().apply {
                    parts.forEach { part -> add(JsonObject().apply { addProperty("text", part) }) }
                })
            }.toString())
        }

        val out = engine.translate(listOf(long), "en")
        val requested = sent.flatMap { request -> request.json.getAsJsonArray("text").map { it.asString } }
        assertTrue(requested.size >= 2)
        assertTrue(requested.all { it.length <= 1_400 })
        assertTrue(requested.none { it.isNotEmpty() && Character.isHighSurrogate(it.last()) })
        assertTrue(requested.none { it.isNotEmpty() && Character.isLowSurrogate(it.first()) })
        assertEquals("the emoji survive the round trip", long, out.lines[long])
    }

    @Test
    fun `Yandex signs its own device id and reports its own refusals`() = runBlocking {
        config = TranslationConfig(TranslationProvider.YANDEX)
        service = { Answer(200, """{"code":200,"lang":"ru-fr","text":["Salut","Je rentre"]}""") }
        val out = engine.translate(listOf("Привет", "Я иду"), "fr")
        assertEquals("Salut", out.lines["Привет"])
        assertTrue(sent[0].url.contains("srv=android&id="))
        assertEquals("fr", (sent[0].request.body as FormBody).let { form -> (0 until form.size).first { form.name(it) == "lang" }.let(form::value) })

        service = { Answer(200, """{"code":429,"message":"blocked"}""") }
        assertEquals(TranslationFailure.RATE_LIMIT, engine.translate(listOf("Текст"), "fr", ask = TranslationAsk.RETRY).failure)
    }

    @Test
    fun `Microsoft signs each request with the app key and reads the array back`() = runBlocking {
        config = TranslationConfig(TranslationProvider.MICROSOFT)
        service = { sent ->
            val n = JsonParser.parseString(sent.body).asJsonArray.size()
            Answer(200, com.google.gson.JsonArray().apply {
                repeat(n) { add(JsonObject().apply { add("translations", JsonArray().apply { add(JsonObject().apply { addProperty("text", "x$it") }) }) }) }
            }.toString())
        }
        val out = engine.translate(listOf("Привет", "Я иду"), "fr")
        assertEquals("x0", out.lines["Привет"])
        val signature = sent[0].request.header("X-Mt-Signature")!!
        assertTrue(signature.startsWith("MSTranslatorAndroidApp::"))
        assertEquals("the key itself never travels", 4, signature.split("::").size)
        assertTrue(sent[0].url.contains("to=fr"))

        service = { Answer(401, """{"error":{"message":"invalid credentials"}}""") }
        assertEquals(TranslationFailure.AUTHENTICATION, engine.translate(listOf("Текст"), "fr", ask = TranslationAsk.RETRY).failure)
    }

    @Test
    fun `the OpenAI format steps down when a field is refused`() = runBlocking {
        config = TranslationConfig("CustomOpenAI", endpoint = "https://home.example/v1/chat/completions", model = "m")
        service = {
            if (it.json.has("response_format")) Answer(400, """{"error":{"message":"response_format is not supported"}}""")
            else openAiAnswer(listOf("Hello"))
        }
        assertEquals("Hello", engine.translate(listOf("Привет"), "en").lines["Привет"])
        assertNull("no key, no header", sent[0].request.header("Authorization"))
    }

    @Test
    fun `only Perplexity gets its attribution header`() = runBlocking {
        service = { openAiAnswer(listOf("Hello")) }
        config = TranslationConfig("Perplexity", apiKey = "k", endpoint = "https://api.perplexity.ai/chat/completions", model = "sonar")
        engine.translate(listOf("Привет"), "en")
        assertEquals("kittytune", sent.last().request.header("X-Pplx-Integration"))
        config = TranslationConfig("CustomOpenAI", endpoint = "https://api.perplexity.ai.example/v1/chat/completions", model = "m")
        engine.translate(listOf("Спасибо"), "en")
        assertEquals("api.perplexity.ai.example", sent.last().request.url.host)
        assertNull(sent.last().request.header("X-Pplx-Integration"))
    }

    @Test
    fun `AI API gets its own key and the smallest effort its model takes`() = runBlocking {
        val provider = TranslationProvider.find("AIAPINetwork")
        config = TranslationConfig(provider.id, apiKey = "k", endpoint = provider.endpoint)
        service = { openAiAnswer(listOf("Hello")) }
        assertEquals("Hello", engine.translate(listOf("Привет"), "en").lines["Привет"])
        assertEquals("https://api.aiapi.network/v1/chat/completions", sent[0].url)
        assertEquals("Bearer k", sent[0].request.header("Authorization"))
        assertEquals("glm-5.3-flash", sent[0].json.get("model").asString)
        assertEquals("low", sent[0].json.get("reasoning_effort").asString)
        assertFalse(sent[0].json.has("reasoning"))
    }

    @Test
    fun `the Anthropic format steps down from a forced tool`() = runBlocking {
        config = TranslationConfig("Anthropic", apiKey = "k", endpoint = "https://api.anthropic.com/v1/messages")
        service = {
            if (it.json.has("tool_choice")) Answer(400, """{"type":"error","error":{"type":"invalid_request_error","message":"tool_choice forces tool use"}}""")
            else Answer(200, """{"stop_reason":"end_turn","content":[{"type":"thinking","thinking":"hm"},{"type":"text","text":"{\"lines\":[\"Hello\"]}"}]}""")
        }
        assertEquals("Hello", engine.translate(listOf("Привет"), "en").lines["Привет"])
        assertEquals("k", sent[0].request.header("x-api-key"))
        assertNotNull(sent[0].request.header("anthropic-version"))
        assertTrue(sent.none { it.json.has("temperature") })
    }

    @Test
    fun `the Gemini format puts the model in the address and the key in a header`() = runBlocking {
        config = TranslationConfig("Gemini", apiKey = "k", endpoint = TranslationProvider.find("Gemini").endpoint, model = "gemini-x")
        service = { Answer(200, """{"candidates":[{"finishReason":"STOP","content":{"parts":[{"text":"{\"lines\":[\"Hello\"]}"}]}}]}""") }
        assertEquals("Hello", engine.translate(listOf("Привет"), "en").lines["Привет"])
        assertTrue(sent[0].url.endsWith("/models/gemini-x:generateContent"))
        assertEquals("k", sent[0].request.header("x-goog-api-key"))
    }

    @Test
    fun `a busy free model gives way to another free one and never to a paid one`() = runBlocking {
        val kilo = TranslationProvider.find("Kilo")
        config = TranslationConfig("Kilo", endpoint = kilo.endpoint)
        assertTrue(config.isReady)
        val first = kilo.defaultModel
        service = {
            if (it.json.get("model").asString == first) Answer(503, """{"error":{"message":"overloaded"}}""") else openAiAnswer(listOf("Hello"))
        }
        val free = kilo.curatedModels.filter { it.info.free }
        val outcome = engine.translate(listOf("Привет"), "en")
        assertTrue(sent.all { kilo.isFreeModel(it.json.get("model").asString) })
        if (free.size > 1) assertEquals("Hello", outcome.lines["Привет"]) else assertEquals(TranslationFailure.MODEL_BUSY, outcome.failure)
    }

    @Test
    fun `an AI answer with the wrong number of lines is asked again, then refused`() = runBlocking {
        config = TranslationConfig("OpenAI", apiKey = "k", endpoint = "https://api.openai.com/v1/chat/completions")
        service = { openAiAnswer(listOf("only one")) }
        val outcome = engine.translate(russian, "en", TranslationKind.LYRICS)
        assertEquals(TranslationFailure.INVALID_RESPONSE, outcome.failure)
        assertTrue(outcome.lines.isEmpty())
        assertEquals(2, sent.size)
    }

    @Test
    fun `the reasons AI services give are told apart`() = runBlocking {
        config = TranslationConfig("OpenRouter", apiKey = "k", endpoint = "https://openrouter.ai/api/v1/chat/completions", model = "paid/model")
        val cases = listOf(
            Answer(401, "{}") to TranslationFailure.AUTHENTICATION,
            Answer(402, "{}") to TranslationFailure.CREDIT_LIMIT,
            Answer(403, "{}") to TranslationFailure.ACCESS_DENIED,
            Answer(404, """{"error":{"message":"No endpoints found matching your data policy"}}""") to TranslationFailure.DATA_POLICY,
            Answer(404, "{}") to TranslationFailure.MODEL_UNAVAILABLE,
            Answer(429, """{"error":{"message":"Rate limit exceeded: free-models-per-day"}}""") to TranslationFailure.DAILY_LIMIT,
            Answer(200, """{"error":{"code":429,"message":"Provider returned error","metadata":{"provider_name":"x"}}}""") to TranslationFailure.MODEL_BUSY,
            Answer(429, """{"error":{"type":"insufficient_quota"}}""") to TranslationFailure.CREDIT_LIMIT,
        )
        cases.forEach { (answer, failure) ->
            service = { answer }
            assertEquals(answer.body, failure, engine.translate(listOf("Привет"), "en", ask = TranslationAsk.RETRY).failure)
        }
    }

    @Test
    fun `a key never follows a redirect and never shows in a log`() = runBlocking {
        config = TranslationConfig("OpenAI", apiKey = "very-secret", endpoint = "https://api.openai.com/v1/chat/completions")
        service = { Answer(302, "", mapOf("Location" to "https://evil.example/")) }
        assertNotNull(engine.translate(listOf("Привет"), "en").failure)
        assertTrue(sent.none { "evil" in it.url })
        assertFalse("very-secret" in config.toString())
    }

    // --- Models and sign-in ---------------------------------------------------------------------------------------------

    @Test
    fun `the model list has prices and keeps the hand-picked ones first`() = runBlocking {
        val openAi = TranslationProvider.find("OpenAI")
        val best = openAi.defaultModel
        service = {
            if ("models.dev" in it.url) Answer(200, """{"other":{"models":{}},"openai":{"models":{"aaa":{"cost":{"input":2,"output":3}}}}}""")
            else Answer(200, """{"data":[{"id":"aaa"},{"id":"text-embedding-3"},{"id":"$best"}]}""")
        }
        val models = AiModelCatalog(http).models(TranslationConfig("OpenAI", apiKey = "k", endpoint = openAi.endpoint))
        assertEquals(listOf(best, "aaa"), models.map { it.id })
        assertEquals(2.0, models[1].inputUsdPerMTok!!, 0.0)
        assertEquals("https://api.openai.com/v1/models", sent[0].url)
    }

    @Test
    fun `signing in to OpenRouter trades the pasted code for a key, for ten minutes`() = runBlocking {
        val signIn = OpenRouterSignIn(http, now = { clock })
        val start = signIn.start()
        val secret = start.pending.substringAfter(':')
        assertTrue(start.url.contains("code_challenge=${OpenRouterSignIn.challenge(secret)}"))
        assertFalse("the secret stays here", secret in start.url)
        // The example of RFC 7636.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", OpenRouterSignIn.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))

        service = { Answer(200, """{"key":"sk-or-1"}""") }
        assertEquals("sk-or-1", signIn.exchange(start.pending, " code "))
        assertEquals("code", sent[0].json.get("code").asString)
        assertEquals(secret, sent[0].json.get("code_verifier").asString)

        clock += 11 * 60_000
        try {
            signIn.exchange(start.pending, "code")
            fail("an old sign-in must be refused")
        } catch (error: TranslationException) {
            assertEquals(TranslationFailure.AUTHENTICATION, error.failure)
        }
    }

    // --- Languages --------------------------------------------------------------------------------------------------------

    @Test
    fun `regional spellings reach each service as it wants them`() = runBlocking {
        service = google()
        engine.translate(listOf("Привет"), "zh-TW")
        assertTrue(sent[0].url.contains("tl=zh-TW"))
        val codes = TranslationLanguages.choices("fr").map { it.first }
        assertEquals("fr", codes.first())
        assertTrue(codes.containsAll(listOf("zh-CN", "zh-TW", "pt-BR", "pt-PT", "ru", "vi")))
        assertTrue(TranslationLanguages.isSelected("zh-CN", "zh"))
        assertFalse(TranslationLanguages.isSelected("zh-TW", "zh"))
    }

    // --- The automatic choice -------------------------------------------------------------------------------------------

    private fun route(vararg ids: String, style: TranslationStyle = TranslationStyle.MEANING): TranslationConfig {
        val steps = ids.map { id ->
            val provider = TranslationProvider.find(id)
            TranslationConfig(id, apiKey = if (provider.takesKey) "k" else "", endpoint = provider.endpoint, model = "m", style = style)
        }
        return steps.first().copy(route = steps)
    }

    private val Sent.isGoogle get() = "translate.googleapis.com" in url
    private val Sent.isDeepL get() = "deepl.com" in url

    private fun deepLAnswer(sent: Sent, translate: (String) -> String): Answer = Answer(200, JsonObject().apply {
        add("translations", JsonArray().apply {
            sent.json.getAsJsonArray("text").forEach { add(JsonObject().apply { addProperty("text", translate(it.asString)) }) }
        })
    }.toString())

    @Test
    fun `when the first service fails the next one translates, and is named`() = runBlocking {
        config = route(TranslationProvider.DEEPL_FREE, TranslationProvider.GOOGLE)
        service = { if (it.isDeepL) Answer(500, "") else google()(it) }
        val (shown, status) = lyrics(russian)
        assertEquals(Stage.DONE, status.stage)
        assertNull(status.failure)
        assertEquals("en ${russian[0]}", shown[russian[0]])
        assertEquals("Google Translate", status.serviceLabel)
        assertEquals("the next service is the second try", 1, sent.count { it.isDeepL })
    }

    @Test
    fun `a service that failed goes last for a while, then first again`() = runBlocking {
        config = route(TranslationProvider.DEEPL_FREE, TranslationProvider.GOOGLE)
        service = { if (it.isDeepL) Answer(500, "") else google()(it) }
        lyrics(russian)
        sent.clear()
        lyrics(listOf("Другая песня совсем"))
        assertEquals(listOf(true), sent.map { it.isGoogle })

        sent.clear()
        clock += 3 * 60_000
        service = { if (it.isDeepL) deepLAnswer(it) { text -> "deep $text" } else Answer(500, "") }
        assertEquals("deep Третья песня здесь", lyrics(listOf("Третья песня здесь")).first["Третья песня здесь"])
        assertEquals(listOf(true), sent.map { it.isDeepL })
    }

    @Test
    fun `the next service only finishes what the first one left, and both are remembered`() = runBlocking {
        val song = (1..60).map { "Строка $it " + "слово ".repeat(20).trim() }
        config = route(TranslationProvider.GOOGLE, TranslationProvider.DEEPL_FREE)
        var asked = 0
        service = { if (it.isDeepL) deepLAnswer(it) { text -> "deep $text" } else if (++asked == 1) google()(it) else Answer(429, "") }
        val (shown, status) = lyrics(song)
        assertEquals(Stage.DONE, status.stage)
        assertEquals(60, shown.size)
        val byGoogle = shown.values.count { it.startsWith("en ") }
        assertTrue(byGoogle in 1 until 60)
        assertEquals(60 - byGoogle, sent.filter { it.isDeepL }.sumOf { it.json.getAsJsonArray("text").size() })
        assertEquals("Google Translate + DeepL (no key)", status.serviceLabel)

        sent.clear()
        val (again, known) = lyrics(song, engine = newEngine())
        assertEquals(shown, again)
        assertEquals(status.serviceLabel, known.serviceLabel)
        assertEquals("all of it was remembered", 0, sent.size)
    }

    @Test
    fun `asked to do it again, an old answer of the first service does not pass for a new one`() = runBlocking {
        config = route(TranslationProvider.GOOGLE, TranslationProvider.DEEPL_FREE)
        service = google { "old $it" }
        lyrics(russian)
        service = { if (it.isDeepL) deepLAnswer(it) { text -> "new $text" } else Answer(429, "") }
        val (shown, status) = lyrics(russian, ask = TranslationAsk.AGAIN)
        assertNull(status.failure)
        assertEquals("new ${russian[0]}", shown[russian[0]])
    }

    @Test
    fun `when every service fails it says so, and one service alone never asks another`() = runBlocking {
        config = route(TranslationProvider.DEEPL_FREE, TranslationProvider.GOOGLE)
        service = { if (it.isDeepL) Answer(500, "") else Answer(429, "") }
        val (_, status) = lyrics(russian)
        assertEquals(Stage.FAILED, status.stage)
        assertEquals(TranslationFailure.ALL_FAILED, status.failure)

        sent.clear()
        config = TranslationConfig(TranslationProvider.DEEPL_FREE)
        lyrics(russian, engine = newEngine())
        assertTrue(sent.isNotEmpty() && sent.all { it.isDeepL })
    }

    @Test
    fun `the pronunciation is only asked of services that can write it`() = runBlocking {
        config = route(TranslationProvider.GOOGLE, "Groq", style = TranslationStyle.PRONUNCIATION)
        service = { openAiAnswer(askedLines(userMessage(it)).map { line -> "sounds $line" }) }
        assertEquals("sounds ${russian[0]}", lyrics(russian).first[russian[0]])
        assertTrue(sent.none { it.isGoogle })
    }

    @Test
    fun `the order survives being stored, without services this version does not have`() {
        val steps = listOf(TranslationProvider.DEEPL_FREE to true, TranslationProvider.YANDEX to false, "Groq" to true)
        assertEquals(steps, decodeTranslationOrder(encodeTranslationOrder(steps)))
        assertEquals(listOf(TranslationProvider.GOOGLE to true), decodeTranslationOrder("Gone, Google,-Google,,-"))
        assertTrue(decodeTranslationOrder(null).isEmpty())
    }
}
