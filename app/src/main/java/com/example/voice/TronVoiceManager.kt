package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "TronVoiceManager"

class TronVoiceManager(private val appContext: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isMuted = MutableStateFlow(false)
    val isMuted: StateFlow<Boolean> = _isMuted.asStateFlow()

    private val _isAlwaysListening = MutableStateFlow(true)
    val isAlwaysListening: StateFlow<Boolean> = _isAlwaysListening.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceAvailable = MutableStateFlow(true)
    val voiceAvailable: StateFlow<Boolean> = _voiceAvailable.asStateFlow()

    private val _activeVoiceName = MutableStateFlow("David (Male)")
    val activeVoiceName: StateFlow<String> = _activeVoiceName.asStateFlow()

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var pendingSpeech: String? = null
    private var isReleased = false
    private var hasPermission = false
    private var consecutiveHardErrors = 0

    private var onCommandCallback: ((String) -> Unit)? = null
    private var onFatalErrorCallback: ((String) -> Unit)? = null

    private val restartRunnable = Runnable {
        if (!isReleased && _isAlwaysListening.value && hasPermission && !_isSpeaking.value) {
            startSingleListenSession()
        }
    }

    init {
        initTts()
    }

    private fun initTts() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        selectMaleDavidVoice(engine)
                    }
                    engine?.setSpeechRate(0.98f)
                    engine?.setPitch(0.84f)
                    engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                            mainHandler.post { pauseRecognizerForSpeech() }
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                            scheduleRestartIfAlwaysOn(450L)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                            scheduleRestartIfAlwaysOn(550L)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                            scheduleRestartIfAlwaysOn(550L)
                        }
                    })
                    _isTtsReady.value = true
                    val queued = pendingSpeech
                    pendingSpeech = null
                    if (!queued.isNullOrBlank() && !_isMuted.value) {
                        speakInternal(queued, flush = true)
                    }
                } else {
                    Log.w(TAG, "TTS initialization returned status=$status")
                }
            }
        }.onFailure {
            Log.w(TAG, "TTS unavailable on device: ${it.message}")
        }
    }

    private fun selectMaleDavidVoice(engine: TextToSpeech) {
        runCatching {
            engine.language = Locale.US
            val voices: Set<Voice> = engine.voices ?: emptySet()
            if (voices.isEmpty()) {
                _activeVoiceName.value = "David (Male)"
                return
            }

            // 1. Exact/substring match for "David"
            val exactDavid = voices.firstOrNull { v ->
                val name = v.name.lowercase(Locale.US)
                name.contains("david") && v.locale.language.equals("en", ignoreCase = true)
            } ?: voices.firstOrNull { v ->
                v.name.lowercase(Locale.US).contains("david")
            }

            // 2. Fallback to well-known Android English male TTS voices (avoiding female tags)
            val maleTokens = listOf("male", "-tpd", "-iom", "-iol", "-iob", "-sfg", "-tpc", "-enr", "rjs", "en-us-x-tpd", "en-us-x-iom")
            val knownMale = exactDavid ?: voices.firstOrNull { v ->
                val name = v.name.lowercase(Locale.US)
                val isEnglish = v.locale.language.equals("en", ignoreCase = true)
                val isFemale = name.contains("female") || name.contains("samantha") || name.contains("zira")
                isEnglish && !isFemale && maleTokens.any { token -> name.contains(token) }
            }

            if (knownMale != null) {
                engine.voice = knownMale
                _activeVoiceName.value = if (knownMale.name.lowercase(Locale.US).contains("david")) {
                    "David (${knownMale.name})"
                } else {
                    "David • Male"
                }
                Log.i(TAG, "Selected male TTS voice: ${knownMale.name}")
            } else {
                _activeVoiceName.value = "David (Tuned Male)"
                Log.i(TAG, "No named David voice installed; using male-tuned pitch on default voice.")
            }
        }.onFailure {
            _activeVoiceName.value = "David (Male)"
            Log.w(TAG, "Voice selection skipped: ${it.message}")
        }
    }

    fun configureAlwaysOn(
        permissionGranted: Boolean,
        onFinalCommand: (String) -> Unit,
        onFatalError: (String) -> Unit,
    ) {
        hasPermission = permissionGranted
        onCommandCallback = onFinalCommand
        onFatalErrorCallback = onFatalError

        val available = SpeechRecognizer.isRecognitionAvailable(appContext)
        _voiceAvailable.value = available
        if (!available) {
            if (permissionGranted) {
                onFatalError("Hands-free voice recognizer is not installed on this device.")
            }
            return
        }

        if (_isAlwaysListening.value && hasPermission && !_isSpeaking.value) {
            scheduleRestartIfAlwaysOn(250L)
        }
    }

    fun setAlwaysListening(enabled: Boolean) {
        _isAlwaysListening.value = enabled
        mainHandler.removeCallbacks(restartRunnable)
        if (enabled) {
            consecutiveHardErrors = 0
            if (hasPermission && !_isSpeaking.value) {
                scheduleRestartIfAlwaysOn(200L)
            }
        } else {
            destroyRecognizer()
        }
    }

    fun toggleMute(): Boolean {
        val nextMuted = !_isMuted.value
        _isMuted.value = nextMuted
        if (nextMuted) {
            stopSpeaking()
        }
        return nextMuted
    }

    fun speak(rawText: String, flush: Boolean = true) {
        if (_isMuted.value) return
        val cleaned = cleanForSpeech(rawText)
        if (cleaned.isBlank()) return
        if (!_isTtsReady.value) {
            pendingSpeech = cleaned
            return
        }
        mainHandler.post {
            pauseRecognizerForSpeech()
            speakInternal(cleaned, flush)
        }
    }

    private fun speakInternal(text: String, flush: Boolean) {
        runCatching {
            val mode = if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val id = "tron_${UUID.randomUUID()}"
            _isSpeaking.value = true
            tts?.speak(text, mode, null, id)
        }.onFailure {
            Log.w(TAG, "TTS speak failed: ${it.message}")
            _isSpeaking.value = false
            scheduleRestartIfAlwaysOn(450L)
        }
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        _isSpeaking.value = false
        scheduleRestartIfAlwaysOn(350L)
    }

    private fun pauseRecognizerForSpeech() {
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
    }

    private fun scheduleRestartIfAlwaysOn(delayMs: Long) {
        if (isReleased) return
        mainHandler.removeCallbacks(restartRunnable)
        if (_isAlwaysListening.value && hasPermission && _voiceAvailable.value && !_isSpeaking.value) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun startSingleListenSession() {
        if (isReleased || !_isAlwaysListening.value || !hasPermission || _isSpeaking.value) return
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _voiceAvailable.value = false
            return
        }

        destroyRecognizer()
        _partialTranscript.value = ""

        runCatching {
            val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {
                    _isListening.value = true
                    consecutiveHardErrors = 0
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _isListening.value = false
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _partialTranscript.value = ""

                    // Silently retry during ambient silence or transient busy states so the user
                    // never sees annoying "unable to catch sound" popups in always-on mode.
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> {
                            scheduleRestartIfAlwaysOn(400L)
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT,
                        -> {
                            scheduleRestartIfAlwaysOn(1_100L)
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            hasPermission = false
                            _isAlwaysListening.value = false
                            onFatalErrorCallback?.invoke("Microphone permission needed for always-on listening.")
                        }
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        SpeechRecognizer.ERROR_AUDIO,
                        -> {
                            consecutiveHardErrors++
                            val backoff = (1_500L * consecutiveHardErrors.coerceAtMost(4))
                            scheduleRestartIfAlwaysOn(backoff)
                        }
                        else -> {
                            scheduleRestartIfAlwaysOn(1_400L)
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    consecutiveHardErrors = 0
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    _partialTranscript.value = ""
                    if (spoken.isNotBlank()) {
                        onCommandCallback?.invoke(spoken)
                    }
                    // Quietly keep listening after handling speech
                    scheduleRestartIfAlwaysOn(700L)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotBlank()) {
                        _partialTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }
            sr.startListening(intent)
            _isListening.value = true
        }.onFailure {
            _isListening.value = false
            scheduleRestartIfAlwaysOn(2_000L)
        }
    }

    private fun destroyRecognizer() {
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        _isListening.value = false
        _partialTranscript.value = ""
    }

    fun release() {
        isReleased = true
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        _isTtsReady.value = false
    }

    private fun cleanForSpeech(input: String): String {
        return input
            .replace(Regex("[*#`_~>]+"), " ")
            .replace(Regex("https?://\\S+"), "Exness link")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(420)
    }
}
