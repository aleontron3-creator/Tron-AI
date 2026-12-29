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
private const val MAX_SPEAK_WATCHDOG_MS = 22_000L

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

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _voiceAvailable = MutableStateFlow(true)
    val voiceAvailable: StateFlow<Boolean> = _voiceAvailable.asStateFlow()

    private val _activeVoiceName = MutableStateFlow("David (Male)")
    val activeVoiceName: StateFlow<String> = _activeVoiceName.asStateFlow()

    private val _voiceStatus = MutableStateFlow("Starting mic...")
    val voiceStatus: StateFlow<String> = _voiceStatus.asStateFlow()

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var pendingSpeech: String? = null
    private var isReleased = false
    private var hasPermission = false
    private var isAppInForeground = true
    private var isSessionActive = false
    private var consecutiveHardErrors = 0
    private var useExplicitLanguage = true

    private var onCommandCallback: ((String) -> Unit)? = null
    private var onFatalErrorCallback: ((String) -> Unit)? = null

    // Watchdog guarantees _isSpeaking never deadlocks the microphone if a TTS engine drops onDone
    private val speakWatchdogRunnable = Runnable {
        if (_isSpeaking.value) {
            Log.w(TAG, "TTS watchdog released stuck speaking flag; resuming mic.")
            _isSpeaking.value = false
            scheduleRestartIfAlwaysOn(350L)
        }
    }

    private val restartRunnable = Runnable {
        if (canListenNow() && !isSessionActive) {
            startSingleListenSession()
        }
    }

    init {
        initTts()
    }

    private fun canListenNow(): Boolean =
        !isReleased && isAppInForeground && _isAlwaysListening.value && hasPermission && _voiceAvailable.value && !_isSpeaking.value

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
                            mainHandler.post {
                                _isSpeaking.value = true
                                pauseRecognizerForSpeech()
                                mainHandler.removeCallbacks(speakWatchdogRunnable)
                                mainHandler.postDelayed(speakWatchdogRunnable, MAX_SPEAK_WATCHDOG_MS)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post { finishSpeakingAndResume(450L) }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post { finishSpeakingAndResume(500L) }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post { finishSpeakingAndResume(500L) }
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

    private fun finishSpeakingAndResume(delayMs: Long) {
        mainHandler.removeCallbacks(speakWatchdogRunnable)
        _isSpeaking.value = false
        _voiceStatus.value = if (_isAlwaysListening.value && hasPermission) "Listening..." else "Mic paused"
        scheduleRestartIfAlwaysOn(delayMs)
    }

    private fun selectMaleDavidVoice(engine: TextToSpeech) {
        runCatching {
            engine.language = Locale.US
            val voices: Set<Voice> = engine.voices ?: emptySet()
            if (voices.isEmpty()) {
                _activeVoiceName.value = "David (Male)"
                return
            }

            val exactDavid = voices.firstOrNull { v ->
                val name = v.name.lowercase(Locale.US)
                name.contains("david") && v.locale.language.equals("en", ignoreCase = true)
            } ?: voices.firstOrNull { v ->
                v.name.lowercase(Locale.US).contains("david")
            }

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
            }
        }.onFailure {
            _activeVoiceName.value = "David (Male)"
        }
    }

    fun onForegroundChanged(inForeground: Boolean) {
        mainHandler.post {
            isAppInForeground = inForeground
            if (inForeground) {
                consecutiveHardErrors = 0
                if (canListenNow() && !isSessionActive) {
                    scheduleRestartIfAlwaysOn(300L)
                }
            } else {
                mainHandler.removeCallbacks(restartRunnable)
                destroyRecognizer()
            }
        }
    }

    fun configureAlwaysOn(
        permissionGranted: Boolean,
        onFinalCommand: (String) -> Unit,
        onFatalError: (String) -> Unit,
    ) {
        mainHandler.post {
            hasPermission = permissionGranted
            onCommandCallback = onFinalCommand
            onFatalErrorCallback = onFatalError

            val available = runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }.getOrDefault(false)
            _voiceAvailable.value = available
            if (!available) {
                _voiceStatus.value = "Tap mic to use System Voice"
                if (permissionGranted) {
                    onFatalError("Background voice service unavailable. Tap the mic icon to speak using Android Voice.")
                }
                return@post
            }

            if (!permissionGranted) {
                _voiceStatus.value = "Mic permission required"
                return@post
            }

            consecutiveHardErrors = 0
            if (canListenNow() && !isSessionActive) {
                scheduleRestartIfAlwaysOn(200L)
            }
        }
    }

    fun setAlwaysListening(enabled: Boolean) {
        mainHandler.post {
            _isAlwaysListening.value = enabled
            mainHandler.removeCallbacks(restartRunnable)
            if (enabled) {
                consecutiveHardErrors = 0
                _voiceStatus.value = if (hasPermission) "Listening..." else "Mic permission required"
                if (canListenNow()) {
                    scheduleRestartIfAlwaysOn(200L)
                }
            } else {
                _voiceStatus.value = "Mic OFF"
                destroyRecognizer()
            }
        }
    }

    fun forceRestartListeningNow() {
        mainHandler.post {
            mainHandler.removeCallbacks(speakWatchdogRunnable)
            _isSpeaking.value = false
            consecutiveHardErrors = 0
            isSessionActive = false
            if (canListenNow()) {
                startSingleListenSession()
            }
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
            val engine = tts
            if (engine == null) {
                finishSpeakingAndResume(300L)
                return
            }
            _isSpeaking.value = true
            _voiceStatus.value = "David speaking..."
            mainHandler.removeCallbacks(speakWatchdogRunnable)
            mainHandler.postDelayed(speakWatchdogRunnable, MAX_SPEAK_WATCHDOG_MS)
            val result = engine.speak(text, mode, null, id)
            if (result != TextToSpeech.SUCCESS) {
                Log.w(TAG, "tts.speak() returned error=$result; releasing mic.")
                finishSpeakingAndResume(350L)
            }
        }.onFailure {
            Log.w(TAG, "TTS speak failed: ${it.message}")
            finishSpeakingAndResume(350L)
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            finishSpeakingAndResume(350L)
        }
    }

    private fun pauseRecognizerForSpeech() {
        mainHandler.removeCallbacks(restartRunnable)
        // Cancel current listen session cleanly without killing TTS or churning objects
        isSessionActive = false
        _isListening.value = false
        _audioLevel.value = 0f
        _partialTranscript.value = ""
        runCatching { recognizer?.cancel() }
    }

    private fun scheduleRestartIfAlwaysOn(delayMs: Long) {
        if (isReleased) return
        mainHandler.removeCallbacks(restartRunnable)
        if (canListenNow()) {
            mainHandler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        recognizer?.let { return it }
        return runCatching {
            val sr = SpeechRecognizer.createSpeechRecognizer(appContext)
            sr.setRecognitionListener(listener)
            recognizer = sr
            sr
        }.onFailure {
            Log.e(TAG, "Failed to create SpeechRecognizer: ${it.message}")
        }.getOrNull()
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            isSessionActive = true
            _isListening.value = true
            _voiceStatus.value = "Listening..."
            Log.d(TAG, "onReadyForSpeech")
        }

        override fun onBeginningOfSpeech() {
            isSessionActive = true
            _isListening.value = true
            consecutiveHardErrors = 0
            _voiceStatus.value = "Hearing you..."
            Log.d(TAG, "onBeginningOfSpeech")
        }

        override fun onRmsChanged(rmsdB: Float) {
            // Normalize typical speech dB (-2..12) to 0..1 for subtle live UI feedback
            val norm = ((rmsdB + 2f) / 14f).coerceIn(0f, 1f)
            _audioLevel.value = norm
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _isListening.value = false
            _audioLevel.value = 0f
            _voiceStatus.value = "Thinking..."
        }

        override fun onError(error: Int) {
            isSessionActive = false
            _isListening.value = false
            _audioLevel.value = 0f
            _partialTranscript.value = ""
            Log.d(TAG, "SpeechRecognizer onError=$error")

            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                -> {
                    // Normal silence in always-on mode — quietly re-arm with zero popup
                    _voiceStatus.value = "Listening..."
                    scheduleRestartIfAlwaysOn(350L)
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    // Recreate after a gentle pause if the engine became busy
                    destroyRecognizer()
                    scheduleRestartIfAlwaysOn(1_400L)
                }
                SpeechRecognizer.ERROR_CLIENT -> {
                    consecutiveHardErrors++
                    destroyRecognizer()
                    if (consecutiveHardErrors >= 4) {
                        _voiceStatus.value = "Tap mic to speak (System Voice)"
                        onFatalErrorCallback?.invoke("Background mic was blocked by the system. Tap the mic button to speak.")
                    }
                    scheduleRestartIfAlwaysOn(1_800L)
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    hasPermission = false
                    _isAlwaysListening.value = false
                    _voiceStatus.value = "Mic permission required"
                    onFatalErrorCallback?.invoke("Allow Microphone permission so Tron AI can hear you.")
                }
                SpeechRecognizer.ERROR_AUDIO -> {
                    consecutiveHardErrors++
                    destroyRecognizer()
                    _voiceStatus.value = if (consecutiveHardErrors >= 3) "Mic busy — tap to speak" else "Listening..."
                    scheduleRestartIfAlwaysOn(1_500L * consecutiveHardErrors.coerceAtMost(3))
                }
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                -> {
                    consecutiveHardErrors++
                    _voiceStatus.value = "Voice waiting for network..."
                    scheduleRestartIfAlwaysOn(2_000L * consecutiveHardErrors.coerceAtMost(3))
                }
                12, 13 -> {
                    // ERROR_LANGUAGE_NOT_SUPPORTED (12) / ERROR_LANGUAGE_UNAVAILABLE (13) on API 31+
                    useExplicitLanguage = false
                    _voiceStatus.value = "Listening (default language)..."
                    destroyRecognizer()
                    scheduleRestartIfAlwaysOn(600L)
                }
                else -> {
                    destroyRecognizer()
                    scheduleRestartIfAlwaysOn(1_500L)
                }
            }
        }

        override fun onResults(results: Bundle?) {
            isSessionActive = false
            _isListening.value = false
            _audioLevel.value = 0f
            consecutiveHardErrors = 0
            val spoken = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            _partialTranscript.value = ""
            Log.d(TAG, "onResults: \"$spoken\"")
            if (spoken.isNotBlank()) {
                _voiceStatus.value = "Heard: \"$spoken\""
                onCommandCallback?.invoke(spoken)
            } else {
                _voiceStatus.value = "Listening..."
            }
            scheduleRestartIfAlwaysOn(600L)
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
    }

    private fun startSingleListenSession() {
        if (!canListenNow() || isSessionActive) return
        val sr = ensureRecognizer() ?: run {
            _voiceStatus.value = "Tap mic to speak"
            scheduleRestartIfAlwaysOn(2_500L)
            return
        }

        _partialTranscript.value = ""

        runCatching {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                if (useExplicitLanguage) {
                    // Use user's actual device locale so accents and downloaded voice packs match cleanly
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            }
            sr.startListening(intent)
            isSessionActive = true
            _isListening.value = true
            _voiceStatus.value = "Listening..."
        }.onFailure {
            Log.w(TAG, "startListening failed: ${it.message}")
            isSessionActive = false
            _isListening.value = false
            destroyRecognizer()
            scheduleRestartIfAlwaysOn(1_800L)
        }
    }

    private fun destroyRecognizer() {
        isSessionActive = false
        runCatching {
            recognizer?.cancel()
            recognizer?.destroy()
        }
        recognizer = null
        _isListening.value = false
        _audioLevel.value = 0f
        _partialTranscript.value = ""
    }

    fun release() {
        isReleased = true
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.removeCallbacks(speakWatchdogRunnable)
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
