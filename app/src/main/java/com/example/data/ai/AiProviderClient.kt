package com.example.data.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Unified Bring-Your-Own-Key (BYOK) LLM client supporting:
 * 1. Google Gemini REST API (generativelanguage.googleapis.com/v1beta)
 * 2. OpenRouter API (openrouter.ai/api/v1)
 * 3. Custom OpenAI-compatible Endpoints (OpenAI, Groq, DeepSeek, Ollama, LM Studio, etc.)
 */
class AiProviderClient {

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchModels(
        provider: AiProviderType,
        config: ProviderCredentialConfig
    ): Result<List<AiModelOption>> = withContext(Dispatchers.IO) {
        try {
            val models = when (provider) {
                AiProviderType.GEMINI -> fetchGeminiModels(config.apiKey.trim())
                AiProviderType.OPENROUTER -> fetchOpenRouterModels(config.apiKey.trim())
                AiProviderType.CUSTOM -> fetchCustomEndpointModels(config.baseUrl.trim(), config.apiKey.trim())
            }
            if (models.isEmpty()) {
                Result.failure(IllegalStateException("No compatible models were returned by ${provider.displayName}. You can still type a custom Model ID manually."))
            } else {
                Result.success(models)
            }
        } catch (e: Exception) {
            val safeMsg = AiEndpointValidator.redactSecrets(
                e.message ?: "Failed to fetch models",
                listOf(config.apiKey)
            )
            Result.failure(IOException(safeMsg, e))
        }
    }

    suspend fun testConnection(
        provider: AiProviderType,
        config: ProviderCredentialConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        val fetched = fetchModels(provider, config)
        if (fetched.isSuccess) {
            val list = fetched.getOrNull().orEmpty()
            val selectedHint = config.modelId.trim()
            val matchNote = if (selectedHint.isNotBlank() && list.any { it.id == selectedHint }) {
                " · Model \"$selectedHint\" verified"
            } else {
                ""
            }
            Result.success("Connected to ${provider.displayName} (${list.size} models available)$matchNote")
        } else {
            Result.failure(fetched.exceptionOrNull() ?: IOException("Connection failed"))
        }
    }

    suspend fun generateTasks(
        provider: AiProviderType,
        config: ProviderCredentialConfig,
        userPrompt: String,
        availableCategories: List<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<ParsedAiTasksResult> = withContext(Dispatchers.IO) {
        val cleanPrompt = userPrompt.trim()
        if (cleanPrompt.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Please describe or dictate your tasks first."))
        }
        val modelId = config.modelId.trim()
        if (modelId.isBlank()) {
            return@withContext Result.failure(IllegalStateException("No model selected for ${provider.displayName}. Choose or enter a model in Settings → AI & Voice."))
        }

        val systemPrompt = AiTaskPromptBuilder.buildSystemPrompt(
            availableCategories = availableCategories,
            nowMillis = nowMillis
        )

        try {
            val rawResponse = when (provider) {
                AiProviderType.GEMINI -> callGeminiGenerate(
                    apiKey = config.apiKey.trim(),
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    userPrompt = cleanPrompt
                )
                AiProviderType.OPENROUTER -> callOpenAiCompatibleChat(
                    baseUrl = OPENROUTER_BASE_URL,
                    apiKey = config.apiKey.trim(),
                    modelId = modelId,
                    systemPrompt = systemPrompt,
                    userPrompt = cleanPrompt,
                    isOpenRouter = true
                )
                AiProviderType.CUSTOM -> {
                    val normalizedBase = AiEndpointValidator.normalizeBaseUrl(config.baseUrl)
                        ?: throw IllegalArgumentException("Invalid Custom Endpoint URL. Use https:// (or http:// for localhost/LAN servers).")
                    callOpenAiCompatibleChat(
                        baseUrl = normalizedBase,
                        apiKey = config.apiKey.trim(),
                        modelId = modelId,
                        systemPrompt = systemPrompt,
                        userPrompt = cleanPrompt,
                        isOpenRouter = false
                    )
                }
            }

            val parsed = AiTaskJsonParser.parse(
                rawContent = rawResponse,
                availableCategories = availableCategories
            )
            Result.success(parsed)
        } catch (e: Exception) {
            val safeMsg = AiEndpointValidator.redactSecrets(
                e.message ?: "AI request failed",
                listOf(config.apiKey)
            )
            Result.failure(IOException(safeMsg, e))
        }
    }

    private fun fetchGeminiModels(apiKey: String): List<AiModelOption> {
        if (apiKey.isBlank()) throw IllegalArgumentException("Enter your Gemini API key first.")
        val request = Request.Builder()
            .url("$GEMINI_BASE_URL/models?pageSize=100")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractApiError(body, response.code, "Gemini"))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("models") ?: return emptyList()
            val results = mutableListOf<AiModelOption>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val methods = obj.optJSONArray("supportedGenerationMethods")
                val supportsGenerate = methods != null && (0 until methods.length()).any { idx ->
                    methods.optString(idx) == "generateContent"
                }
                if (!supportsGenerate) continue

                val rawName = obj.optString("name", "").trim()
                val id = rawName.removePrefix("models/")
                if (id.isBlank()) continue
                val displayName = obj.optString("displayName", id).trim().ifBlank { id }
                results.add(AiModelOption(id = id, displayName = displayName, subtitle = id))
            }
            return results.sortedByDescending {
                when {
                    it.id.contains("gemini-2.5-flash") -> 3
                    it.id.contains("gemini-2.5") -> 2
                    it.id.contains("gemini-2.0") -> 1
                    else -> 0
                }
            }
        }
    }

    private fun fetchOpenRouterModels(apiKey: String): List<AiModelOption> {
        if (apiKey.isBlank()) throw IllegalArgumentException("Enter your OpenRouter API key first.")
        val request = Request.Builder()
            .url("$OPENROUTER_BASE_URL/models")
            .header("Authorization", "Bearer $apiKey")
            .header("HTTP-Referer", MONODO_REFERER)
            .header("X-Title", "MonoDo")
            .get()
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractApiError(body, response.code, "OpenRouter"))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("data") ?: return emptyList()
            val results = mutableListOf<AiModelOption>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isBlank()) continue
                val name = obj.optString("name", id).trim().ifBlank { id }
                val isFree = id.endsWith(":free")
                results.add(
                    AiModelOption(
                        id = id,
                        displayName = name,
                        subtitle = if (isFree) "$id · Free" else id
                    )
                )
            }
            return results.sortedWith(
                compareByDescending<AiModelOption> { it.id.endsWith(":free") }
                    .thenBy { it.displayName.lowercase() }
            )
        }
    }

    private fun fetchCustomEndpointModels(rawBaseUrl: String, apiKey: String): List<AiModelOption> {
        val baseUrl = AiEndpointValidator.normalizeBaseUrl(rawBaseUrl)
            ?: throw IllegalArgumentException("Enter a valid Custom Endpoint URL (https://... or local http://...).")

        val builder = Request.Builder()
            .url("$baseUrl/models")
            .get()
        if (apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer $apiKey")
        }

        httpClient.newCall(builder.build()).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractApiError(body, response.code, "Custom Endpoint"))
            }
            val root = JSONObject(body)
            val arr = root.optJSONArray("data") ?: root.optJSONArray("models") ?: return emptyList()
            val results = mutableListOf<AiModelOption>()
            for (i in 0 until arr.length()) {
                val item = arr.opt(i)
                when (item) {
                    is JSONObject -> {
                        val id = item.optString("id", item.optString("name", "")).trim()
                        if (id.isNotBlank()) {
                            val label = item.optString("name", id).trim().ifBlank { id }
                            results.add(AiModelOption(id = id, displayName = label, subtitle = id))
                        }
                    }
                    is String -> {
                        if (item.isNotBlank()) {
                            results.add(AiModelOption(id = item.trim(), displayName = item.trim()))
                        }
                    }
                }
            }
            return results.distinctBy { it.id }.sortedBy { it.id.lowercase() }
        }
    }

    private fun callGeminiGenerate(
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String
    ): String {
        if (apiKey.isBlank()) throw IllegalArgumentException("Gemini API key is missing. Add it in Settings → AI & Voice.")
        val cleanModel = modelId.removePrefix("models/")

        val payload = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", systemPrompt))
                )
            )
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    put("responseMimeType", "application/json")
                }
            )
        }

        val request = Request.Builder()
            .url("$GEMINI_BASE_URL/models/$cleanModel:generateContent")
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()

        httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException(extractApiError(body, response.code, "Gemini"))
            }
            val root = JSONObject(body)
            val candidates = root.optJSONArray("candidates")
                ?: throw IOException("Gemini returned an empty response.")
            val first = candidates.optJSONObject(0)
                ?: throw IOException("Gemini returned no task candidates.")
            val parts = first.optJSONObject("content")?.optJSONArray("parts")
                ?: throw IOException("Gemini candidate did not include text output.")
            val text = buildString {
                for (i in 0 until parts.length()) {
                    val partText = parts.optJSONObject(i)?.optString("text", "").orEmpty()
                    append(partText)
                }
            }.trim()
            if (text.isBlank()) throw IOException("Gemini returned empty output.")
            return text
        }
    }

    private fun callOpenAiCompatibleChat(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        isOpenRouter: Boolean
    ): String {
        if (isOpenRouter && apiKey.isBlank()) {
            throw IllegalArgumentException("OpenRouter API key is missing. Add it in Settings → AI & Voice.")
        }

        fun executeOnce(useJsonMode: Boolean): Pair<Int, String> {
            val payload = JSONObject().apply {
                put("model", modelId)
                put("temperature", 0.2)
                put(
                    "messages",
                    JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", userPrompt))
                    }
                )
                if (useJsonMode) {
                    put("response_format", JSONObject().put("type", "json_object"))
                }
            }

            val reqBuilder = Request.Builder()
                .url("$baseUrl/chat/completions")
                .header("Content-Type", "application/json")
                .post(payload.toString().toRequestBody(jsonMediaType))

            if (apiKey.isNotBlank()) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
            if (isOpenRouter) {
                reqBuilder.header("HTTP-Referer", MONODO_REFERER)
                reqBuilder.header("X-Title", "MonoDo")
            }

            httpClient.newCall(reqBuilder.build()).execute().use { response ->
                return response.code to response.body?.string().orEmpty()
            }
        }

        var (code, body) = executeOnce(useJsonMode = true)
        // Some OpenRouter / Custom open-source models reject response_format: json_object with HTTP 400/422.
        // Retry once cleanly without response_format; our system prompt + JSON extractor still handles it!
        if (code == 400 || code == 422) {
            val retry = executeOnce(useJsonMode = false)
            code = retry.first
            body = retry.second
        }

        if (code !in 200..299) {
            val providerLabel = if (isOpenRouter) "OpenRouter" else "Custom Endpoint"
            throw IOException(extractApiError(body, code, providerLabel))
        }

        val root = JSONObject(body)
        val choices = root.optJSONArray("choices")
            ?: throw IOException("Provider returned no completion choices.")
        val firstChoice = choices.optJSONObject(0)
            ?: throw IOException("Provider returned an empty choices list.")
        val messageObj = firstChoice.optJSONObject("message")
        val contentAny = messageObj?.opt("content")
        val content = when (contentAny) {
            is String -> contentAny.trim()
            is JSONArray -> buildString {
                for (i in 0 until contentAny.length()) {
                    val part = contentAny.optJSONObject(i)
                    if (part?.optString("type") == "text") {
                        append(part.optString("text", ""))
                    }
                }
            }.trim()
            else -> ""
        }
        if (content.isBlank()) throw IOException("Provider returned empty text output.")
        return content
    }

    private fun extractApiError(body: String, httpCode: Int, providerName: String): String {
        val parsedMsg = runCatching {
            val root = JSONObject(body)
            val errObj = root.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: root.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()

        return when {
            !parsedMsg.isNullOrBlank() -> "$providerName ($httpCode): $parsedMsg"
            httpCode == 401 || httpCode == 403 -> "$providerName rejected your API key (HTTP $httpCode). Check Settings → AI & Voice."
            httpCode == 404 -> "$providerName endpoint or model not found (HTTP 404). Verify your URL & Model ID."
            httpCode == 429 -> "$providerName rate limit or quota exceeded (HTTP 429). Try again shortly."
            else -> "$providerName request failed (HTTP $httpCode)."
        }
    }

    companion object {
        private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val OPENROUTER_BASE_URL = "https://openrouter.ai/api/v1"
        private const val MONODO_REFERER = "https://github.com/bestdem077/MonoDo"
    }
}
