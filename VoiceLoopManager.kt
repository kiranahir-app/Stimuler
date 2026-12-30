package com.example.speakingcoach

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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

enum class LoopState { IDLE, LISTENING, THINKING, SPEAKING }

class VoiceLoopManager(
    private val context: Context,
    private val apiKey: String,
    private val onStateChange: (LoopState) -> Unit,
    private val onTranscript: (String) -> Unit,
    private val onFeedback: (CoachResponse) -> Unit,
    private val onError: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val coachClient = OpenRouterCoachClient(apiKey)

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isLoopActive = false

    private val recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
    }

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        // Automatically restart listening after AI finishes speaking
                        if (isLoopActive) {
                            mainHandler.post { startListeningInternal() }
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        if (isLoopActive) {
                            mainHandler.post { startListeningInternal() }
                        }
                    }
                })
            }
        }
    }

    fun startLoop() {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition is not available on this device.")
            return
        }
        isLoopActive = true
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(createRecognitionListener())
            }
        }
        startListeningInternal()
    }

    fun stopLoop() {
        isLoopActive = false
        speechRecognizer?.stopListening()
        speechRecognizer?.cancel()
        tts?.stop()
        onStateChange(LoopState.IDLE)
    }

    private fun startListeningInternal() {
        if (!isLoopActive) return
        onStateChange(LoopState.LISTENING)
        speechRecognizer?.startListening(recognizerIntent)
    }

    private fun createRecognitionListener() = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {
            onStateChange(LoopState.THINKING)
        }

        override fun onError(error: Int) {
            if (!isLoopActive) return
            // Gently retry on silence/no-match instead of crashing the loop
            if (error == SpeechRecognizer.ERROR_NO_MATCH ||
                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
            ) {
                mainHandler.postDelayed({ startListeningInternal() }, 400)
            } else {
                onError("Mic error code: $error")
                onStateChange(LoopState.IDLE)
                isLoopActive = false
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!partial.isNullOrBlank()) {
                onTranscript(partial)
            }
        }

        override fun onResults(results: Bundle?) {
            val finalText = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
                .trim()

            if (finalText.isBlank()) {
                if (isLoopActive) startListeningInternal()
                return
            }

            onTranscript(finalText)
            sendToCoach(finalText)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private fun sendToCoach(transcript: String) {
        onStateChange(LoopState.THINKING)
        scope.launch {
            coachClient.evaluateSpeech(transcript)
                .onSuccess { feedback ->
                    onFeedback(feedback)
                    speakReply(feedback.reply)
                }
                .onFailure { err ->
                    onError(err.message ?: "Network error")
                    if (isLoopActive) {
                        mainHandler.postDelayed({ startListeningInternal() }, 1000)
                    }
                }
        }
    }

    private fun speakReply(text: String) {
        onStateChange(LoopState.SPEAKING)
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "COACH_REPLY")
    }

    fun release() {
        stopLoop()
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.shutdown()
        tts = null
        scope.cancel()
    }
}
