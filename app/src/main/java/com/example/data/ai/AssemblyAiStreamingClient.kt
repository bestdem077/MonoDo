package com.example.data.ai

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Real-time AssemblyAI Universal Streaming v3 WebSocket voice dictation client.
 * Captures 16 kHz 16-bit mono PCM audio from the device microphone and streams binary audio frames
 * directly to wss://streaming.assemblyai.com/v3/ws using the user's own AssemblyAI API key.
 *
 * Caller MUST verify Manifest.permission.RECORD_AUDIO has been granted before calling start().
 */
class AssemblyAiStreamingClient {

    private val wsClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS) // Required for persistent WebSockets
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private val isActiveSession = AtomicBoolean(false)
    private val isStopping = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null

    @Volatile
    private var recordingJob: Job? = null

    @Volatile
    private var activeApiKey: String = ""

    @Volatile
    private var lastFinalizedTurnOrder: Int = -1

    @Volatile
    private var pendingTurnOrder: Int = -1

    @Volatile
    private var pendingTurnText: String = ""

    @Volatile
    private var activeOnFinalTurn: ((String) -> Unit)? = null

    @Volatile
    private var activeOnStopped: (() -> Unit)? = null

    fun start(
        config: AssemblyAiConfig,
        scope: CoroutineScope,
        onConnected: () -> Unit,
        onPartialTranscript: (String) -> Unit,
        onFinalTurn: (String) -> Unit,
        onError: (String) -> Unit,
        onStopped: () -> Unit
    ) {
        val cleanKey = config.apiKey.trim()
        if (cleanKey.isBlank()) {
            onError("AssemblyAI API key is missing. Add it in Settings → AI & Voice.")
            return
        }

        // Stop any stale session first
        if (isActiveSession.get()) {
            stop()
        }

        isActiveSession.set(true)
        isStopping.set(false)
        activeApiKey = cleanKey
        lastFinalizedTurnOrder = -1
        pendingTurnOrder = -1
        pendingTurnText = ""
        activeOnFinalTurn = onFinalTurn
        activeOnStopped = onStopped

        val wsUrl = buildStreamingUrl(config)
        val request = Request.Builder()
            .url(wsUrl)
            // AssemblyAI v3 Streaming expects raw API key in Authorization header (no "Bearer " prefix)
            .header("Authorization", cleanKey)
            .build()

        val listener = object : WebSocketListener() {
            override fun onOpen(ws: WebSocket, response: Response) {
                if (!isActiveSession.get() || isStopping.get()) {
                    ws.close(1000, "Session cancelled")
                    return
                }
                onConnected()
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
                handleServerMessage(
                    rawJson = text,
                    onPartialTranscript = onPartialTranscript,
                    onFinalTurn = onFinalTurn,
                    onError = { err ->
                        val safe = AiEndpointValidator.redactSecrets(err, listOf(activeApiKey))
                        cleanupInternal(notifyStopped = false)
                        onError(safe)
                    },
                    onTerminated = {
                        flushPendingTurnIfNeeded()
                        cleanupInternal(notifyStopped = true)
                    }
                )
            }

            override fun onClosing(ws: WebSocket, code: Int, reason: String) {
                ws.close(1000, null)
                if (!isStopping.get()) {
                    flushPendingTurnIfNeeded()
                    if (code != 1000 && reason.isNotBlank()) {
                        val safe = AiEndpointValidator.redactSecrets(reason, listOf(activeApiKey))
                        cleanupInternal(notifyStopped = false)
                        onError("Voice stream closed ($code): $safe")
                    } else {
                        cleanupInternal(notifyStopped = true)
                    }
                }
            }

            override fun onClosed(ws: WebSocket, code: Int, reason: String) {
                if (isActiveSession.get()) {
                    flushPendingTurnIfNeeded()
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
                    401, 403 -> "AssemblyAI rejected your API key (HTTP $httpCode). Verify it in Settings → AI & Voice."
                    400 -> "AssemblyAI rejected the stream configuration (HTTP 400). Try another Speech Model or Language."
                    429 -> "AssemblyAI rate limit reached (HTTP 429). Try again shortly."
                    else -> t.message ?: "Unable to connect to AssemblyAI voice streaming."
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
        flushPendingTurnIfNeeded()

        recordingJob?.cancel()
        recordingJob = null

        val ws = webSocket
        webSocket = null
        if (ws != null) {
            runCatching { ws.send("""{"type":"Terminate"}""") }
            runCatching { ws.close(1000, "User stopped dictation") }
        }

        isActiveSession.set(false)
        val callback = activeOnStopped
        activeOnStopped = null
        activeOnFinalTurn = null
        callback?.invoke()
    }

    private fun cleanupInternal(notifyStopped: Boolean) {
        val wasActive = isActiveSession.getAndSet(false)
        isStopping.set(true)

        recordingJob?.cancel()
        recordingJob = null

        val ws = webSocket
        webSocket = null
        if (ws != null) {
            runCatching { ws.close(1000, "Cleanup") }
        }

        val callback = activeOnStopped
        activeOnStopped = null
        activeOnFinalTurn = null
        if (notifyStopped && wasActive) {
            callback?.invoke()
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

    private fun handleServerMessage(
        rawJson: String,
        onPartialTranscript: (String) -> Unit,
        onFinalTurn: (String) -> Unit,
        onError: (String) -> Unit,
        onTerminated: () -> Unit
    ) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val type = obj.optString("type", "")

        if (obj.has("error") && !obj.isNull("error")) {
            val err = obj.optString("error", "").ifBlank { "AssemblyAI streaming error." }
            onError(err)
            return
        }

        when (type) {
            "Begin" -> {
                // Streaming session established cleanly
            }
            "Turn" -> {
                val transcript = obj.optString("transcript", "").trim()
                val turnOrder = obj.optInt("turn_order", -1)
                val isFormatted = obj.optBoolean("turn_is_formatted", false)
                val endOfTurn = obj.optBoolean("end_of_turn", false)

                // If a previous unformatted end-of-turn was waiting and a newer turn started, flush it first
                if (pendingTurnText.isNotBlank() && turnOrder > pendingTurnOrder && pendingTurnOrder > lastFinalizedTurnOrder) {
                    val toFlush = pendingTurnText
                    lastFinalizedTurnOrder = pendingTurnOrder
                    pendingTurnText = ""
                    pendingTurnOrder = -1
                    onFinalTurn(toFlush)
                }

                if (isFormatted && transcript.isNotBlank()) {
                    if (turnOrder < 0 || turnOrder > lastFinalizedTurnOrder) {
                        lastFinalizedTurnOrder = if (turnOrder >= 0) turnOrder else lastFinalizedTurnOrder + 1
                        pendingTurnText = ""
                        pendingTurnOrder = -1
                        onPartialTranscript("")
                        onFinalTurn(transcript)
                    }
                } else {
                    if (endOfTurn && transcript.isNotBlank()) {
                        pendingTurnOrder = if (turnOrder >= 0) turnOrder else lastFinalizedTurnOrder + 1
                        pendingTurnText = transcript
                    }
                    onPartialTranscript(transcript)
                }
            }
            "Termination" -> {
                onTerminated()
            }
        }
    }

    private fun flushPendingTurnIfNeeded() {
        val text = pendingTurnText.trim()
        val order = pendingTurnOrder
        if (text.isNotBlank() && order > lastFinalizedTurnOrder) {
            lastFinalizedTurnOrder = order
            pendingTurnText = ""
            pendingTurnOrder = -1
            activeOnFinalTurn?.invoke(text)
        }
    }

    companion object {
        const val SAMPLE_RATE_HZ = 16_000
        // 100 ms of 16 kHz, 16-bit mono PCM audio = 1600 samples * 2 bytes = 3200 bytes
        private const val CHUNK_BYTES = 3_200

        /**
         * Builds the AssemblyAI v3 Streaming WebSocket URL from user settings.
         * Pure helper so JVM unit tests can validate query parameter construction.
         */
        fun buildStreamingUrl(config: AssemblyAiConfig): String {
            val speechModel = config.speechModel.trim().ifBlank { AiCatalog.DEFAULT_SPEECH_MODEL }
            val languageCode = config.languageCode.trim().lowercase(Locale.US).ifBlank { "hi" }
            val prompt = config.prompt.trim()

            val params = mutableListOf(
                "sample_rate" to SAMPLE_RATE_HZ.toString(),
                "speech_model" to speechModel,
                "mode" to "balanced"
            )

            if (languageCode == "auto") {
                params.add("language_detection" to "true")
            } else {
                params.add("language_code" to languageCode)
            }

            if (prompt.isNotBlank()) {
                params.add("prompt" to prompt)
            }

            val query = params.joinToString("&") { (k, v) ->
                "${encodeQueryParam(k)}=${encodeQueryParam(v)}"
            }
            return "${AiCatalog.ASSEMBLY_AI_WS_BASE}?$query"
        }

        private fun encodeQueryParam(value: String): String {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20")
        }
    }
}
