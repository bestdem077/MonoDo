package com.example.data.ai

import com.example.data.model.TaskPriority
import com.example.data.model.TaskRecurrence
import java.net.URI
import java.util.Locale
import java.util.UUID

enum class AiProviderType(
    val displayName: String,
    val shortName: String,
    val defaultModelHint: String
) {
    GEMINI("Google Gemini", "Gemini", "gemini-2.5-flash"),
    OPENROUTER("OpenRouter", "OpenRouter", "openai/gpt-4o-mini"),
    CUSTOM("Custom Endpoint", "Custom", "gpt-4o-mini")
}

data class ProviderCredentialConfig(
    val apiKey: String = "",
    val modelId: String = "",
    val baseUrl: String = ""
)

data class AssemblyAiSpeechModelOption(
    val id: String,
    val label: String,
    val badge: String? = null
)

data class AssemblyAiLanguageOption(
    val code: String,
    val label: String
)

data class AssemblyAiConfig(
    val apiKey: String = "",
    val speechModel: String = AiCatalog.DEFAULT_SPEECH_MODEL,
    val languageCode: String = "hi",
    val prompt: String = AiCatalog.DEFAULT_HINGLISH_PROMPT
)

data class AiAssistantSettings(
    val activeProvider: AiProviderType = AiProviderType.GEMINI,
    val gemini: ProviderCredentialConfig = ProviderCredentialConfig(),
    val openRouter: ProviderCredentialConfig = ProviderCredentialConfig(),
    val custom: ProviderCredentialConfig = ProviderCredentialConfig(),
    val assemblyAi: AssemblyAiConfig = AssemblyAiConfig()
) {
    fun configFor(provider: AiProviderType): ProviderCredentialConfig = when (provider) {
        AiProviderType.GEMINI -> gemini
        AiProviderType.OPENROUTER -> openRouter
        AiProviderType.CUSTOM -> custom
    }

    fun isProviderConfigured(provider: AiProviderType): Boolean {
        val cfg = configFor(provider)
        val hasModel = cfg.modelId.isNotBlank()
        return when (provider) {
            AiProviderType.GEMINI, AiProviderType.OPENROUTER -> cfg.apiKey.isNotBlank() && hasModel
            AiProviderType.CUSTOM -> AiEndpointValidator.normalizeBaseUrl(cfg.baseUrl) != null && hasModel
        }
    }

    fun isActiveProviderReady(): Boolean = isProviderConfigured(activeProvider)

    fun isAssemblyAiReady(): Boolean = assemblyAi.apiKey.isNotBlank() && assemblyAi.speechModel.isNotBlank()
}

data class AiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String = ""
)

data class AiTaskDraft(
    val draftId: String = UUID.randomUUID().toString(),
    val isSelected: Boolean = true,
    val title: String,
    val description: String = "",
    val category: String = "Personal",
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val dueDateMillis: Long? = null,
    val reminderAtMillis: Long? = null,
    val recurrence: TaskRecurrence = TaskRecurrence.NONE,
    val subtasks: List<String> = emptyList()
)

sealed interface AiTaskGenerationState {
    data object Idle : AiTaskGenerationState
    data class Generating(val providerName: String, val modelId: String) : AiTaskGenerationState
    data class Preview(
        val drafts: List<AiTaskDraft>,
        val assistantSummary: String = ""
    ) : AiTaskGenerationState
    data class Error(val message: String) : AiTaskGenerationState
}

sealed interface VoiceDictationState {
    data object Idle : VoiceDictationState
    data object Connecting : VoiceDictationState
    data class Listening(
        val elapsedSeconds: Int = 0,
        val interimTranscript: String = ""
    ) : VoiceDictationState
    data class Error(val message: String) : VoiceDictationState
}

object AiCatalog {
    const val DEFAULT_SPEECH_MODEL = "assemblyai-stt-3-7-realtime"
    const val DEFAULT_HINGLISH_PROMPT = "Hindi to hinglish roman script"
    const val ASSEMBLY_AI_WS_BASE = "wss://streaming.assemblyai.com/v3/ws"

    val SPEECH_MODELS: List<AssemblyAiSpeechModelOption> = listOf(
        AssemblyAiSpeechModelOption(
            id = "assemblyai-stt-3-7-realtime",
            label = "AssemblyAI STT 3.7 Realtime",
            badge = "NEW"
        ),
        AssemblyAiSpeechModelOption(
            id = "assemblyai-stt-3-7-realtime-agent",
            label = "AssemblyAI STT 3.7 Realtime Agent",
            badge = "NEW"
        ),
        AssemblyAiSpeechModelOption(
            id = "universal-3-6-pro",
            label = "Universal 3.6 Pro"
        )
    )

    val LANGUAGES: List<AssemblyAiLanguageOption> = listOf(
        AssemblyAiLanguageOption("auto", "Automatic Language Detection"),
        AssemblyAiLanguageOption("en", "Global English"),
        AssemblyAiLanguageOption("hi", "Hindi"),
        AssemblyAiLanguageOption("mr", "Marathi"),
        AssemblyAiLanguageOption("es", "Spanish"),
        AssemblyAiLanguageOption("de", "German"),
        AssemblyAiLanguageOption("fr", "French"),
        AssemblyAiLanguageOption("pt", "Portuguese"),
        AssemblyAiLanguageOption("it", "Italian"),
        AssemblyAiLanguageOption("tr", "Turkish"),
        AssemblyAiLanguageOption("nl", "Dutch"),
        AssemblyAiLanguageOption("sv", "Swedish"),
        AssemblyAiLanguageOption("no", "Norwegian"),
        AssemblyAiLanguageOption("da", "Danish"),
        AssemblyAiLanguageOption("fi", "Finnish"),
        AssemblyAiLanguageOption("vi", "Vietnamese"),
        AssemblyAiLanguageOption("ar", "Arabic"),
        AssemblyAiLanguageOption("he", "Hebrew"),
        AssemblyAiLanguageOption("ja", "Japanese"),
        AssemblyAiLanguageOption("zh", "Chinese"),
        AssemblyAiLanguageOption("ko", "Korean"),
        AssemblyAiLanguageOption("af", "Afrikaans"),
        AssemblyAiLanguageOption("ca", "Catalan"),
        AssemblyAiLanguageOption("gl", "Galician"),
        AssemblyAiLanguageOption("yue", "Cantonese")
    )

    fun languageLabelFor(code: String): String {
        return LANGUAGES.firstOrNull { it.code.equals(code, ignoreCase = true) }?.label ?: code
    }

    fun speechModelLabelFor(id: String): String {
        return SPEECH_MODELS.firstOrNull { it.id.equals(id, ignoreCase = true) }?.label ?: id
    }
}

/**
 * Validates and normalizes user-configured Custom OpenAI-compatible Endpoint URLs.
 * Enforces HTTPS for remote hosts, allows HTTP only for explicit local/LAN self-hosted servers
 * (e.g. Ollama / LM Studio on localhost or private LAN IPs), and rejects unsafe schemes.
 */
object AiEndpointValidator {
    private val BLOCKED_SCHEMES = listOf("javascript:", "file:", "content:", "data:", "intent:", "ftp:")

    fun normalizeBaseUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank() || trimmed.contains(" ") || trimmed.contains("\n")) return null
        val lower = trimmed.lowercase(Locale.US)
        if (BLOCKED_SCHEMES.any { lower.startsWith(it) }) return null

        val candidate = when {
            lower.startsWith("https://") || lower.startsWith("http://") -> trimmed
            trimmed.contains("://") -> return null
            else -> "https://$trimmed"
        }

        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return null
            val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return null

            if (scheme == "http" && !isLocalOrLanHost(host)) {
                return null
            }
            if (scheme != "https" && scheme != "http") return null

            var normalized = uri.toASCIIString().trimEnd('/')
            if (normalized.endsWith("/chat/completions", ignoreCase = true)) {
                normalized = normalized.dropLast("/chat/completions".length)
            } else if (normalized.endsWith("/models", ignoreCase = true)) {
                normalized = normalized.dropLast("/models".length)
            }
            normalized.trimEnd('/')
        } catch (_: Exception) {
            null
        }
    }

    fun isLocalOrLanHost(host: String): Boolean {
        val h = host.lowercase(Locale.US)
        if (h == "localhost" || h == "127.0.0.1" || h == "10.0.2.2" || h.endsWith(".local")) {
            return true
        }
        val octets = h.split(".")
        if (octets.size == 4 && octets.all { it.toIntOrNull() in 0..255 }) {
            val a = octets[0].toInt()
            val b = octets[1].toInt()
            if (a == 10) return true
            if (a == 192 && b == 168) return true
            if (a == 172 && b in 16..31) return true
        }
        return false
    }

    fun redactSecrets(message: String, secrets: List<String>): String {
        var safe = message
        secrets.filter { it.length >= 6 }.forEach { secret ->
            safe = safe.replace(secret, "[REDACTED]")
        }
        return safe
    }
}
