package com.example.data.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DeepgramTranscriptEvent(
    val transcript: String,
    val isFinal: Boolean,
    val speechFinal: Boolean
)

/**
 * Real-time Deepgram Nova-3 WebSocket voice dictation client.
 * Captures 16 kHz, 16-bit, mono PCM audio (encoding=linear16) from the device microphone and
 * streams binary frames directly to wss://api.deepgram.com/v1/listen with:
 * - Authorization: Token <USER_API_KEY>
 * - model=nova-3
 * - language=hi-Latn (Hinglish) | multi | en-IN | hi | en
 * - interim_results=true, smart_format=true, punctuate=true, endpointing=300
 * - Periodic KeepAlive frames every 8s and graceful CloseStream flush on stop.
 *
 * Caller MUST verify Manifest.permission.RECORD_AUDIO has been granted before calling start().
 */
class DeepgramStreamingClient {

    private val wsClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for persistent WebSockets
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val isActiveSession = AtomicBoolean(false)
    private val isStopping = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var recordingJob: Job? = null

    @Volatile
    private var keepAliveJob: Job? = null

    @Volatile
    private var activeApiKey: String = ""

    @Volatile
    private var activeOnStopped: (() -> Unit)? = null

    /**
     * Validates a user-entered Deepgram API key against Deepgram's /v1/projects endpoint
     * (never logs or exposes the API key in error strings).
     */
    suspend fun testConnection(rawApiKey: String): Result<String> = withContext(Dispatchers.IO) {
        val cleanKey = rawApiKey.trim()
        if (cleanKey.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter your Deepgram API key first."))
        }
        val request = Request.Builder()
            .url(AiCatalog.DEEPGRAM_PROJECTS_URL)
            .header("Authorization", "Token $cleanKey")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                when {
                    response.isSuccessful -> {
                        Result.success("Deepgram API key verified · Ready for Nova-3 live dictation")
                    }
                    response.code == 401 || response.code == 403 -> {
                        Result.failure(IOException("Deepgram rejected this API key (HTTP ${response.code}). Check your key in Deepgram Console."))
                    }
                    else -> {
                        val parsedErr = runCatching {
                            val obj = JSONObject(body)
                            obj.optString("err_msg", obj.optString("message", ""))
                        }.getOrNull().orEmpty()
                        val msg = if (parsedErr.isNotBlank()) {
                            "Deepgram (${response.code}): $parsedErr"
                        } else {
                            "Deepgram connection check failed (HTTP ${response.code})."
                        }
                        Result.failure(IOException(AiEndpointValidator.redactSecrets(msg, listOf(cleanKey))))
                    }
                }
            }
        } catch (e: Exception) {
            val safe = AiEndpointValidator.redactSecrets(
                e.message ?: "Unable to reach Deepgram servers.",
                listOf(cleanKey)
            )
            Result.failure(IOException(safe, e))
        }
    }

    fun start(
        config: DeepgramConfig,
        scope: CoroutineScope,
        onConnected: () -> Unit,
        onPartialTranscript: (String) -> Unit,
        onFinalSegment: (String) -> Unit,
        onError: (String) -> Unit,
        onStopped: () -> Unit
    ) {
        val cleanKey = config.apiKey.trim()
        if (cleanKey.isBlank()) {
            onError("Deepgram API key is missing. Add it in Settings → AI & Voice.")
            return
        }

        if (isActiveSession.get()) {
            stop()
        }

        isActiveSession.set(true)
        isStopping.set(false)
        activeApiKey = cleanKey
        activeOnStopped = onStopped

        val wsUrl = buildStreamingUrl(config)
        val request = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Token $cleanKey")
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (!isActiveSession.get() || isStopping.get()) {
                    ws.close(1000, "Session cancelled")
                    return
                }
                onConnected()
                startKeepAliveLoop(ws, scope)
                startAudioCapture(
                    ws = ws,
                    scope = scope,
                    onError = { err ->
                        val safe = AiEndpointValidator.redactSecrets(err, listOf(activeApiKey))
                        cleanupInternal(notifyStopped = false)
                        onError(safe)
                    }
                )
            }

            override fun onMessage(ws: WebSocket, text: String) {
                if (!isActiveSession.get()) return
                val errorFromServer = parseServerError(text)
                if (errorFromServer != null) {
                    val safe = AiEndpointValidator.redactSecrets(errorFromServer, listOf(activeApiKey))
                    cleanupInternal(notifyStopped = false)
                    onError(safe)
                    return
                }

                val event = parseResultsMessage(text) ?: return
                if (event.isFinal) {
                    onPartialTranscript("")
                    if (event.transcript.isNotBlank()) {
                        onFinalSegment(event.transcript)
                    }
                } else {
                    onPartialTranscript(event.transcript)
                }
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
                if (!isStopping.get()) {
                    if (code != 1000 && reason.isNotBlank()) {
                        val safe = AiEndpointValidator.redactSecrets(reason, listOf(activeApiKey))
                        cleanupInternal(notifyStopped = false)
                        onError("Deepgram voice stream closed ($code): $safe")
                    } else {
                        cleanupInternal(notifyStopped = true)
                    }
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (isActiveSession.get()) {
                    cleanupInternal(notifyStopped = true)
                }
            }

            override fun onFailure(ws: WebSocket, t: Throwable, response: Response?) {
                if (isStopping.get()) {
                    cleanupInternal(notifyStopped = true)
                    return
                }
                val httpCode = response?.code
                val baseMsg = when (httpCode) {
                    401, 403 -> "Deepgram rejected your API key (HTTP $httpCode). Verify it in Settings → AI & Voice."
                    400 -> "Deepgram rejected the stream parameters (HTTP 400). Try switching Voice Language (e.g. Multi-Language)."
                    402 -> "Deepgram account balance or quota reached (HTTP 402)."
                    429 -> "Deepgram rate limit reached (HTTP 429). Try again shortly."
                    else -> t.message ?: "Unable to connect to Deepgram live streaming."
                }
                val safeMsg = AiEndpointValidator.redactSecrets(baseMsg, listOf(activeApiKey))
                cleanupInternal(notifyStopped = false)
                onError(safeMsg)
            }
        }

        webSocket = wsClient.newWebSocket(request, listener)
    }

    fun stop() {
        if (!isActiveSession.get() && webSocket == null && recordingJob == null) return
        isStopping.set(true)

        recordingJob?.cancel()
        recordingJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null

        val ws = webSocket
        webSocket = null
        if (ws != null) {
            runCatching { ws.send("""{"type":"CloseStream"}""") }
            runCatching { ws.close(1000, "User stopped dictation") }
        }

        isActiveSession.set(false)
        val callback = activeOnStopped
        activeOnStopped = null
        callback?.invoke()
    }

    private fun cleanupInternal(notifyStopped: Boolean) {
        val wasActive = isActiveSession.getAndSet(false)
        isStopping.set(true)

        recordingJob?.cancel()
        recordingJob = null
        keepAliveJob?.cancel()
        keepAliveJob = null

        val ws = webSocket
        webSocket = null
        if (ws != null) {
            runCatching { ws.close(1000, "Cleanup") }
        }

        val callback = activeOnStopped
        activeOnStopped = null
        if (notifyStopped && wasActive) {
            callback?.invoke()
        }
    }

    private fun startKeepAliveLoop(ws: WebSocket, scope: CoroutineScope) {
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch(Dispatchers.IO) {
            while (isActive && isActiveSession.get() && !isStopping.get()) {
                delay(KEEP_ALIVE_INTERVAL_MS)
                if (isActiveSession.get() && !isStopping.get()) {
                    runCatching { ws.send("""{"type":"KeepAlive"}""") }
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startAudioCapture(
        ws: WebSocket,
        scope: CoroutineScope,
        onError: (String) -> Unit
    ) {
        recordingJob?.cancel()
        recordingJob = scope.launch(Dispatchers.IO) {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE_HZ,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) {
                onError("Microphone audio format is not supported on this device.")
                return@launch
            }
            val bufferSize = maxOf(minBuffer * 2, CHUNK_BYTES * 2)
            var audioRecord: AudioRecord? = null

            try {
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE_HZ,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
                    onError("Could not initialize the microphone. Check audio permission.")
                    return@launch
                }

                audioRecord.startRecording()
                val chunk = ByteArray(CHUNK_BYTES)

                while (isActive && isActiveSession.get() && !isStopping.get()) {
                    val bytesRead = audioRecord.read(chunk, 0, chunk.size)
                    if (bytesRead > 0) {
                        val sent = ws.send(chunk.toByteString(0, bytesRead))
                        if (!sent && !isStopping.get()) {
                            break
                        }
                    } else if (bytesRead < 0) {
                        if (!isStopping.get()) {
                            onError("Microphone read interrupted (code $bytesRead).")
                        }
                        break
                    }
                }
            } catch (sec: SecurityException) {
                onError("Microphone permission is required for voice dictation.")
            } catch (e: Exception) {
                if (!isStopping.get()) {
                    onError(e.message ?: "Microphone capture error.")
                }
            } finally {
                runCatching {
                    if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        audioRecord.stop()
                    }
                }
                runCatching { audioRecord?.release() }
            }
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        // 100 ms of 16 kHz, 16-bit mono PCM audio = 1600 samples * 2 bytes = 3200 bytes
        private const val CHUNK_BYTES = 3_200
        private const val KEEP_ALIVE_INTERVAL_MS = 8_000L

        /**
         * Builds the Deepgram v1 Live Streaming WebSocket URL configured for Nova-3
         * with linear16 16kHz mono PCM, live interim words, Smart Format, punctuation, and endpointing.
         * Never embeds the API key in the URL (sent via Authorization: Token header).
         */
        fun buildStreamingUrl(config: DeepgramConfig): String {
            val language = AiCatalog.normalizeDeepgramLanguage(config.languageCode)
            val params = listOf(
                "model" to AiCatalog.DEEPGRAM_MODEL,
                "language" to language,
                "encoding" to "linear16",
                "sample_rate" to SAMPLE_RATE_HZ.toString(),
                "channels" to "1",
                "interim_results" to "true",
                "smart_format" to "true",
                "punctuate" to "true",
                "endpointing" to "300"
            )
            val query = params.joinToString("&") { (k, v) ->
                "${encodeQueryParam(k)}=${encodeQueryParam(v)}"
            }
            return "${AiCatalog.DEEPGRAM_WS_BASE}?$query"
        }

        /**
         * Parses a Deepgram WebSocket JSON message of type "Results" into a DeepgramTranscriptEvent.
         */
        fun parseResultsMessage(rawJson: String): DeepgramTranscriptEvent? {
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            if (obj.optString("type", "") != "Results") return null

            val channel = obj.optJSONObject("channel") ?: return null
            val alternatives = channel.optJSONArray("alternatives") ?: return null
            val firstAlt = alternatives.optJSONObject(0) ?: return null
            val transcript = firstAlt.optString("transcript", "").trim()
            val isFinal = obj.optBoolean("is_final", false)
            val speechFinal = obj.optBoolean("speech_final", false)

            return DeepgramTranscriptEvent(
                transcript = transcript,
                isFinal = isFinal,
                speechFinal = speechFinal
            )
        }

        internal fun parseServerError(rawJson: String): String? {
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val type = obj.optString("type", "")
            if (type.equals("Error", ignoreCase = true)) {
                return obj.optString("description", obj.optString("message", "Deepgram streaming error."))
                    .ifBlank { "Deepgram streaming error." }
            }
            val errMsg = obj.optString("err_msg", "").trim()
            if (errMsg.isNotBlank()) return errMsg
            return null
        }

        private fun encodeQueryParam(value: String): String {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }
    }
}
