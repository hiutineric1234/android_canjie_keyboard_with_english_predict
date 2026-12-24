package com.cangjievoice.ime.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

enum class VoiceState {
    IDLE,
    LISTENING,
    PROCESSING,
    ERROR,
}

class VoiceTypingController(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onStateChanged(state: VoiceState)
        fun onRmsChanged(rmsdB: Float)
        fun onPartialResult(text: String)
        fun onFinalResult(text: String, sessionEnded: Boolean)
        fun onSessionEnded()
        fun onError(errorCode: Int, message: String)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var sessionActive = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(
        localeTag: String,
        switchLanguages: ArrayList<String> = arrayListOf(localeTag),
        basicMode: Boolean = false,
    ) {
        mainHandler.post {
            if (!isAvailable()) {
                listener.onStateChanged(VoiceState.ERROR)
                listener.onError(SpeechRecognizer.ERROR_SERVER, "裝置沒有語音辨識服務")
                return@post
            }

            // Completed recognizers can restart without cancel(). On a language change,
            // retire the active instance so late results cannot reach the new session.
            if (sessionActive) destroyInternal()

            val sr = recognizer ?: try {
                SpeechRecognizer.createSpeechRecognizer(context)
            } catch (_: RuntimeException) {
                listener.onStateChanged(VoiceState.ERROR)
                listener.onError(SpeechRecognizer.ERROR_SERVER, "無法連接語音辨識服務")
                return@post
            }.also { created ->
                recognizer = created
                created.setRecognitionListener(object : RecognitionListener {
                    private fun current() = recognizer === created && sessionActive

                    override fun onReadyForSpeech(params: Bundle?) {
                        if (!current()) return
                        listener.onStateChanged(VoiceState.LISTENING)
                    }

                    override fun onBeginningOfSpeech() {
                        if (!current()) return
                        listener.onStateChanged(VoiceState.LISTENING)
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (!current()) return
                        listener.onRmsChanged(rmsdB)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        if (!current()) return
                        listener.onStateChanged(VoiceState.PROCESSING)
                    }

                    override fun onError(error: Int) {
                        if (!current()) return
                        sessionActive = false
                        if (isFatalError(error)) {
                            destroyInternal()
                        }
                        listener.onStateChanged(VoiceState.ERROR)
                        listener.onError(error, mapError(error))
                    }

                    override fun onResults(results: Bundle?) {
                        if (!current()) return
                        sessionActive = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        if (best.isNotEmpty()) {
                            listener.onFinalResult(best, sessionEnded = true)
                        } else {
                            listener.onStateChanged(VoiceState.ERROR)
                            listener.onError(SpeechRecognizer.ERROR_NO_MATCH, "聽唔清楚，請再講一次")
                        }
                    }

                    override fun onSegmentResults(segmentResults: Bundle) {
                        if (!current()) return
                        val matches = segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        if (best.isNotEmpty()) {
                            listener.onFinalResult(best, sessionEnded = false)
                        }
                    }

                    override fun onEndOfSegmentedSession() {
                        if (!current()) return
                        sessionActive = false
                        listener.onSessionEnded()
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (!current()) return
                        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull()?.trim().orEmpty()
                        if (best.isNotEmpty()) {
                            listener.onPartialResult(best)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    VoiceConfig.COMPLETE_SILENCE_MS,
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    VoiceConfig.POSSIBLY_COMPLETE_SILENCE_MS,
                )
                putExtra(
                    RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                    VoiceConfig.MIN_SPEECH_LENGTH_MS,
                )
                if (!basicMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_FORMATTING,
                        RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY,
                    )
                    putExtra(
                        RecognizerIntent.EXTRA_SEGMENTED_SESSION,
                        RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    )
                }
                if (!basicMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    putExtra(
                        RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH,
                        RecognizerIntent.LANGUAGE_SWITCH_BALANCED,
                    )
                    putStringArrayListExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES,
                        switchLanguages,
                    )
                }
            }

            try {
                listener.onStateChanged(VoiceState.LISTENING)
                sessionActive = true
                sr.startListening(intent)
            } catch (_: SecurityException) {
                sessionActive = false
                listener.onStateChanged(VoiceState.ERROR)
                listener.onError(SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS, "請先允許麥克風權限")
            } catch (_: Exception) {
                sessionActive = false
                destroyInternal()
                listener.onStateChanged(VoiceState.ERROR)
                listener.onError(SpeechRecognizer.ERROR_SERVER, "無法啟動語音輸入")
            }
        }
    }

    fun cancel() {
        mainHandler.removeCallbacksAndMessages(null)
        destroyInternal()
        listener.onStateChanged(VoiceState.IDLE)
    }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        destroyInternal()
    }

    private fun destroyInternal() {
        val previous = recognizer ?: return
        recognizer = null
        val cancel = sessionActive
        sessionActive = false
        if (cancel) runCatching { previous.cancel() }
        runCatching { previous.destroy() }
    }

    private fun isFatalError(code: Int): Boolean = when (code) {
        SpeechRecognizer.ERROR_AUDIO,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
        SpeechRecognizer.ERROR_CLIENT,
        -> true
        else -> false
    }

    private fun mapError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "音訊錄製失敗"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "請先允許麥克風權限"
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "網絡連線異常"
        SpeechRecognizer.ERROR_NO_MATCH -> "聽唔清楚，請再講一次"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "沒有偵測到語音"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "辨識忙碌中"
        SpeechRecognizer.ERROR_CLIENT -> "已停止語音輸入"
        SpeechRecognizer.ERROR_SERVER -> "語音服務暫時不可用"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "裝置不支援此語言"
        else -> "語音輸入失敗 ($code)"
    }
}
