package org.simpmusic.aiservice

import com.aallam.openai.api.chat.ChatCompletion
import com.aallam.openai.api.chat.ChatResponseFormat
import com.aallam.openai.api.chat.JsonSchema
import com.aallam.openai.api.chat.chatCompletionRequest
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.api.model.ModelId
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.data.model.taste.TasteException
import com.maxrave.domain.data.model.taste.TasteInput
import com.maxrave.domain.data.model.taste.TasteReading
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.getEngine
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Duration.Companion.minutes

class AiService(
    private val aiHost: AIHost = AIHost.GEMINI,
    private val apiKey: String,
    private val customModelId: String? = null,
    private val customBaseUrl: String? = null,
    private val customHeaders: Map<String, String>? = null,
) {
    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
            explicitNulls = false
        }
    private val openAI: OpenAI by lazy {
        // 上游 presetHost 架构(9 家预设供应商各带库端点),Zhipu 的端点以
        // AIHost.ZHIPU 的 presetHost 形式并进同一机制;2 分钟 socket 超时
        // 是 2026-10-29 实测定案,推理模型整首歌歌词思考超 30s 库默认必炸
        val presetHost = aiHost.presetHost
        if (presetHost != null && apiKey.isEmpty()) {
            // Only Kilo gets here (AiClient builds no service without a key otherwise). Its free
            // models take anonymous calls, i.e. no Authorization header at all, while the library
            // always sends "Bearer <token>" and Kilo refuses an empty one as invalid_token.
            OpenAI(
                OpenAIConfig(
                    token = apiKey,
                    timeout = REQUEST_TIMEOUT,
                    host = presetHost,
                    engine = getEngine().create(),
                    httpClientConfig = { install(DropEmptyBearer) },
                ),
            )
        } else if (presetHost != null) {
            OpenAI(OpenAIConfig(token = apiKey, timeout = REQUEST_TIMEOUT, host = presetHost, engine = getEngine().create()))
        } else {
            val baseUrl = customBaseUrl ?: "https://api.openai.com/v1/"
            val config =
                OpenAIConfig(
                    token = apiKey,
                    timeout = REQUEST_TIMEOUT,
                    host = OpenAIHost(baseUrl = baseUrl),
                    headers = customHeaders ?: emptyMap(),
                    engine = getEngine().create(),
                )
            OpenAI(config)
        }
    }

    // A preset provider has no default model: Settings marks its model ID as required, and a
    // request without one is reported as setup the user still has to finish.
    private val model by lazy {
        if (!customModelId.isNullOrEmpty()) {
            ModelId(customModelId)
        } else {
            // fork:有实测默认档的供应商(GEMINI/OPENAI/DEEPSEEK/ZHIPU/KIMI_CODE/CUSTOM_OPENAI,
            // 2026-10-29 用户定案"各家默认=最新线里最便宜的一档")给默认;上游新增的
            // 预设供应商无默认——保持上游语义,Settings 要求手选模型后才可用
            aiHost.defaultModelId.takeIf { it.isNotEmpty() }?.let { ModelId(it) }
                ?: throw TasteException(TasteException.Kind.NOT_CONFIGURED, message = "No model ID set for ${aiHost.name}")
        }
    }

    /**
     * Plain-text completion — the generic door for callers that are not lyrics translation
     * (e.g. download tag enrichment: genre/language guesses from song metadata). Returns the
     * message text as-is; the caller parses what it asked for.
     */
    suspend fun complete(
        systemPrompt: String,
        userPrompt: String,
    ): String {
        val request =
            chatCompletionRequest {
                this.model = this@AiService.model
                messages {
                    system { content = systemPrompt }
                    user { content = userPrompt }
                }
            }
        val completion: ChatCompletion = openAI.chatCompletion(request)
        return completion.choices
            .firstOrNull()
            ?.message
            ?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: throw IllegalStateException("No response from AI")
    }

    /**
     * The provider's model IDs, sorted, from its OpenAI-style `GET /models`. Throws when the provider
     * The provider's model IDs, sorted, from its OpenAI-style `GET /models` (Anthropic: its own List
     * Models API, [anthropicModels]). Throws when the provider
     * has no such endpoint or answers in another shape; Settings then asks for the ID by hand.
     * Gemini names its models `models/gemini-…` while requests use the bare ID, so the prefix goes.
     */
    suspend fun listModels(): List<String> =
        when (aiHost) {
            AIHost.ANTHROPIC -> anthropicModels()
            else -> openAI.models().map { if (aiHost == AIHost.GEMINI) it.id.id.removePrefix("models/") else it.id.id }
        }.distinct().sorted()

    /**
     * Anthropic documents no OpenAI-style `/models`: its own List Models API takes the key as
     * `x-api-key` with an `anthropic-version`, and answers `data[].id`. `limit` goes up to 1000, so
     * one page holds every model.
     */
    private suspend fun anthropicModels(): List<String> {
        val client = HttpClient(getEngine())
        try {
            val response =
                client.get("https://api.anthropic.com/v1/models") {
                    parameter("limit", 1000)
                    header("x-api-key", apiKey)
                    header("anthropic-version", ANTHROPIC_VERSION)
                }
            check(response.status.isSuccess()) { "Anthropic model list: HTTP ${response.status.value}" }
            return json
                .parseToJsonElement(response.bodyAsText())
                .jsonObject["data"]
                ?.jsonArray
                .orEmpty()
                .mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }
        } finally {
            client.close()
        }
    }

    /**
     * One reading of the listener's taste from [input].
     *
     * Sent without a `responseFormat`, unlike [translateLyrics]: providers reached through the
     * custom OpenAI-compatible path do not all accept `json_schema` (issue #2297 traced DeepSeek's
     * chat endpoint to `json_object` only), and a refused format fails the whole request. The
     * prompt asks for a bare JSON object instead, and [parseTasteReading] reads it leniently.
     */
    suspend fun describeTaste(input: TasteInput): TasteReading {
        val request =
            chatCompletionRequest {
                this.model = this@AiService.model
                messages {
                    system {
                        content = TASTE_SYSTEM_PROMPT
                    }
                    user {
                        content {
                            text(input.toPromptData())
                        }
                    }
                }
            }
        val raw =
            openAI
                .chatCompletion(request)
                .choices
                .firstOrNull()
                ?.message
                ?.content
                ?: throw TasteException(TasteException.Kind.TEMPORARY, message = "Empty response from AI")
        return parseTasteReading(raw)
            ?: throw TasteException(TasteException.Kind.TEMPORARY, message = "Unreadable response from AI")
    }

    suspend fun translateLyrics(
        inputLyrics: Lyrics,
        targetLanguage: String,
    ): Lyrics {
        val lines = inputLyrics.lines ?: throw IllegalStateException("No lyrics lines to translate")

        // Build key-value map: index -> words (only non-empty lines)
        val indexToWords = mutableMapOf<String, String>()
        lines.forEachIndexed { index, line ->
            val words = line.words.trim()
            if (words.isNotEmpty() && words != "♫") {
                indexToWords[index.toString()] = words
            }
        }

        if (indexToWords.isEmpty()) {
            throw IllegalStateException("No translatable lyrics lines found")
        }

        val inputJson = json.encodeToString(MapSerializer(String.serializer(), String.serializer()), indexToWords)

        val request =
            chatCompletionRequest {
                this.model = this@AiService.model
                // 裸发,不带 responseFormat——与 describeTaste 同款(2026-10-28 定案):
                // 自定义 OpenAI 兼容端点普遍不收 json_schema(DeepSeek 实测回
                // "This response_format type is unavailable now",用户日志连续 6 天
                // 每首歌词都撞),格式约束由 system prompt 承担,下方解析本就按
                // fence/裸 JSON 两形容错,不需要 schema 兜底。上游 2.7.0 的
                // responseFormat=translationFormat 分供应商路由方案不采纳(fork 侧
                // CUSTOM_OPENAI 用户面更广,裸发路径已全供应商实测可用)
                messages {
                    system {
                        content =
                            "You are a song lyrics translation assistant.\n" +
                            "\n" +
                            "TASK:\n" +
                            "- You will receive a JSON object where keys are line indices and values are lyrics text.\n" +
                            "- FIRST, detect the dominant language of the input lyrics.\n" +
                            "- If the detected language is the SAME as the target language code, return an EMPTY \"translations\" object. Do NOT translate. Do NOT paraphrase.\n" +
                            "- Otherwise, translate ONLY the values to the target language.\n" +
                            "- When translating: keep ALL keys exactly the same, output MUST have the EXACT same number of entries as the input, do NOT merge/split/add/remove any entries, and preserve the song's meaning, tone, and emotion.\n" +
                            "\n" +
                            "OUTPUT:\n" +
                            translationOutputInstructions
                    }
                    user {
                        content {
                            text("Target language: $targetLanguage")
                        }
                        content {
                            text("Input lyrics: $inputJson")
                        }
                    }
                }
            }
        val completion: ChatCompletion = openAI.chatCompletion(request)
        val jsonContent =
            completion.choices
                .firstOrNull()
                ?.message
                ?.content ?: throw IllegalStateException("No response from AI")
        val jsonData =
            Regex(
                "```json\\s*([\\s\\S]*?)```",
            ).find(jsonContent)
                ?.groups
                ?.firstOrNull()
                ?.value ?: jsonContent
        val cleanedJson = jsonData.replace("```json", "").replace("```", "")
        val translatedMap = parseTranslations(cleanedJson)
        if (translatedMap.isEmpty()) {
            throw IllegalStateException(
                "Input lyrics are already in the target language ($targetLanguage). Translation aborted.",
            )
        }

        // Map translated text back to original lines, preserving all timestamps
        val translatedLines = lines.mapIndexed { index, originalLine ->
            val translatedWords = translatedMap[index.toString()]
            if (translatedWords != null) {
                Line(
                    startTimeMs = originalLine.startTimeMs,
                    endTimeMs = originalLine.endTimeMs,
                    words = translatedWords,
                    syllables = null,
                )
            } else {
                // Non-translatable line (empty or ♫): keep original
                Line(
                    startTimeMs = originalLine.startTimeMs,
                    endTimeMs = originalLine.endTimeMs,
                    words = originalLine.words,
                    syllables = originalLine.syllables,
                )
            }
        }

        return Lyrics(
            error = false,
            lines = translatedLines,
            syncType = inputLyrics.syncType,
        )
    }

    /**
     * The output format each provider accepts, per its own documentation (checked 2026-11-23), so
     * the reply is always JSON that [parseTranslations] can read. Anthropic's OpenAI layer takes only
     * `json_schema` with `strict: true`, and strict schemas cannot have open keys, so it gets the
     * key/value list. DeepSeek takes only `json_object`; Groq, Mistral, xAI, Fireworks, Cerebras
     * and OpenRouter document it for every model, while `json_schema` is per model on most of
     * them. Together documents `json_schema` only; the custom endpoint keeps the format it had.
     * Kilo takes `json_object`, and refuses the open `json_schema` (no `properties`) with a 400.
     */
    private val translationFormat: ChatResponseFormat
        get() =
            when (aiHost) {
                AIHost.GEMINI, AIHost.OPENAI, AIHost.CUSTOM_OPENAI, AIHost.TOGETHER -> {
                    ChatResponseFormat.jsonSchema(aiResponseJsonSchema)
                }

                AIHost.ANTHROPIC -> {
                    ChatResponseFormat.jsonSchema(strictResponseJsonSchema)
                }

                AIHost.DEEPSEEK, AIHost.GROQ, AIHost.MISTRAL, AIHost.XAI, AIHost.FIREWORKS,
                AIHost.CEREBRAS, AIHost.OPENROUTER, AIHost.KILO, AIHost.KIMI_CODE,
                -> {
                    ChatResponseFormat.JsonObject
                }

                // fork:智谱 OpenAI 兼容层,与 DeepSeek 同取 json_object(严格 schema 支持未考证)
                AIHost.ZHIPU -> {
                    ChatResponseFormat.JsonObject
                }
            }

    /**
     * The OUTPUT part of the translation prompt, matching [translationFormat]. DeepSeek's JSON mode
     * asks for an example of the reply in the prompt, Together asks for the schema itself in the
     * system prompt, and the strict schema returns a list rather than a map, so its prompt says so.
     */
    private val translationOutputInstructions: String
        get() =
            "- A JSON object with the \"translations\" field containing the same keys mapped to translated values " +
                "(or an empty object when the input is already in the target language).\n" +
                "- Example: {\"translations\": {\"0\": \"First line\", \"2\": \"Third line\"}}"

    /**
     * The `translations` of a reply as line index → text: an object of them (the open schema and
     * `json_object`), or the list of key/value pairs the strict schema asks for.
     */
    private fun parseTranslations(raw: String): Map<String, String> =
        when (val translations = (json.parseToJsonElement(raw) as? JsonObject)?.get("translations")) {
            is JsonObject -> {
                translations.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.content?.let { key to it } }.toMap()
            }

            is JsonArray -> {
                translations
                    .mapNotNull { item ->
                        val pair = item as? JsonObject ?: return@mapNotNull null
                        val key = (pair["key"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                        val value = (pair["value"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                        key to value
                    }.toMap()
            }

            else -> {
                emptyMap()
            }
        }

    companion object {
        /**
         * How long a request may go without a byte coming back. The library's default is 30 s,
         * which a model that thinks before answering — or a router in front of one — exceeds on an
         * open-ended prompt like the taste reading, and the request then dies with
         * "Socket timeout has expired" while the provider is still working on it.
         */
        private val REQUEST_TIMEOUT = Timeout(socket = 2.minutes)

        private const val ANTHROPIC_VERSION = "2023-06-01"

        private val translationJsonSchema: JsonObject =
            buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("translations") {
                        put("type", "object")
                        putJsonObject("additionalProperties") {
                            put("type", "string")
                        }
                    }
                }
                putJsonArray("required") {
                    add("translations")
                }
            }
        private val aiResponseJsonSchema =
            JsonSchema(
                name = "ai_translation_schema",
                schema = translationJsonSchema,
                strict = false,
            )

        /** The same reply for a strict schema: every object closed, so the open map becomes a list. */
        private val strictResponseJsonSchema =
            JsonSchema(
                name = "ai_translation_schema",
                schema =
                    buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties") {
                            putJsonObject("translations") {
                                put("type", "array")
                                putJsonObject("items") {
                                    put("type", "object")
                                    putJsonObject("properties") {
                                        putJsonObject("key") { put("type", "string") }
                                        putJsonObject("value") { put("type", "string") }
                                    }
                                    putJsonArray("required") {
                                        add("key")
                                        add("value")
                                    }
                                    put("additionalProperties", false)
                                }
                            }
                        }
                        putJsonArray("required") { add("translations") }
                        put("additionalProperties", false)
                    },
                strict = true,
            )
    }
}

/**
 * The AI provider. The stored setting is the entry's name in lower case ("gemini", "custom_openai",
 * "openrouter"…), so a new entry needs no mapping of its own. [presetHost] is the library's preset
 * for that provider; [CUSTOM_OPENAI] takes the base URL and headers from Settings instead, and
 * [ZHIPU] and [KIMI_CODE] carry the fork's own endpoints as their presets.
 */
enum class AIHost(
    internal val presetHost: OpenAIHost?,
    /** Fallback model when the user has not set a custom model ID; empty = Settings must pick one. */
    val defaultModelId: String,
) {
    // fork:有实测默认档的供应商给默认(2026-10-29 用户定案"各家默认=最新线里最便宜的一档",
    // 对齐各家 /models 列表:DeepSeek flash 档 ~$0.15/$0.60 off-peak,GPT-6 Luna $0.10/$0.50,
    // Gemini 最新代 lite 档,智谱 glm-4.7-flash 免费);上游 2.7.0 新增的预设供应商无实测
    // 默认档,空串=Settings 必须从该供应商 /models 列表手选后才可用(上游语义)
    GEMINI(OpenAIHost.Gemini, "gemini-3.5-flash-lite"),
    OPENAI(OpenAIHost.OpenAI, "gpt-6-luna"),
    CUSTOM_OPENAI(null, "gpt-6-luna"),
    OPENROUTER(OpenAIHost.OpenRouter, ""),
    GROQ(OpenAIHost.Groq, ""),
    DEEPSEEK(OpenAIHost.DeepSeek, "deepseek-flash"),
    MISTRAL(OpenAIHost.Mistral, ""),
    XAI(OpenAIHost.XAI, ""),
    TOGETHER(OpenAIHost.Together, ""),
    FIREWORKS(OpenAIHost.Fireworks, ""),
    CEREBRAS(OpenAIHost.Cerebras, ""),
    ANTHROPIC(OpenAIHost.Anthropic, ""),
    // companion 常量不能在条目初始化器里引用(uninitialized here),端点字面量就地内联;
    // ZHIPU_BASE_URL 留在 companion 供外部核对
    ZHIPU(OpenAIHost(baseUrl = "https://open.bigmodel.cn/api/paas/v4/"), "glm-4.7-flash"),
    // fork:Kimi Code(月之暗面的编程套餐,密钥 sk-kimi- 前缀)。OpenAI 兼容端点国内
    // api.kimi.com/coding/v1、海外 api.kimi.ai/coding/v1——2026-12-20 实测两个域名从国内和海外出口
    // 都通,取国内域名(更快),companion 常量同 ZHIPU 的原因就地内联。模型全部"仅思考模式"
    // (关思考的请求会被拒),回复带 reasoning_content,content 是最终答案;默认 kimi-for-coding
    // (K2.8 Preview,标准额度,各档会员都能调;k3.1-pro 要 Plus 及以上,k3/k3-256k 在下线)
    KIMI_CODE(OpenAIHost(baseUrl = "https://api.kimi.com/coding/v1/"), "kimi-for-coding"),
    // 上游 Kilo 免密钥网关(fork Settings 七家不含它,仅 core 内部管线/编译面需要该条目)
    KILO(OpenAIHost(baseUrl = "https://ai-gateway.kilo.ai/api/v1/"), ""),
    ;

    companion object {
        /** The entry a stored provider setting names; Gemini when it names none. */
        fun fromSetting(provider: String): AIHost = entries.firstOrNull { it.name.equals(provider, ignoreCase = true) } ?: GEMINI

        /** OpenAI-compatible endpoint of Zhipu (智谱) BigModel. */
        const val ZHIPU_BASE_URL: String = "https://open.bigmodel.cn/api/paas/v4/"

        /** OpenAI-compatible endpoint of Kimi Code (月之暗面), the mainland-China one. */
        const val KIMI_CODE_BASE_URL: String = "https://api.kimi.com/coding/v1/"
    }
}

/**
 * Removes the `Authorization: Bearer ` the library's Auth plugin adds for an empty token, so the
 * call goes out anonymous. Auth adds it while building the request; this runs later, at send.
 */
private val DropEmptyBearer =
    createClientPlugin("DropEmptyBearer") {
        on(Send) { request ->
            if (request.headers[HttpHeaders.Authorization]?.removePrefix("Bearer")?.isBlank() == true) {
                request.headers.remove(HttpHeaders.Authorization)
            }
            proceed(request)
        }
    }