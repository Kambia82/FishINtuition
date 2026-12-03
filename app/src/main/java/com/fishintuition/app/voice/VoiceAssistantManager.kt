package com.fishintuition.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.fishintuition.core.model.CustomVoiceTrigger
import com.fishintuition.core.model.DefaultVoiceTriggers
import com.fishintuition.core.model.VoiceActionIntent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

class VoiceAssistantManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var isTtsReady = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _lastRecognizedQuery = MutableStateFlow<String?>(null)
    val lastRecognizedQuery: StateFlow<String?> = _lastRecognizedQuery.asStateFlow()

    private val _lastSpokenResponse = MutableStateFlow<String?>(null)
    val lastSpokenResponse: StateFlow<String?> = _lastSpokenResponse.asStateFlow()

    private val _activeCadenceCoachText = MutableStateFlow<String?>(null)
    val activeCadenceCoachText: StateFlow<String?> = _activeCadenceCoachText.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null

    init {
        tts = TextToSpeech(context.applicationContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.setLanguage(Locale.US)
            tts?.setSpeechRate(0.95f) // Natural, calm instructional tone
            tts?.setPitch(1.0f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                }
            })
            isTtsReady = true
            Log.d("VoiceAssistant", "TextToSpeech successfully initialized")
        } else {
            Log.e("VoiceAssistant", "TextToSpeech initialization failed with status $status")
        }
    }

    fun speak(text: String) {
        _lastSpokenResponse.value = text
        if (isTtsReady) {
            _isSpeaking.value = true
            val params = Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "FishINtuition_${System.currentTimeMillis()}")
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, "FishINtuition_${System.currentTimeMillis()}")
        } else {
            Log.w("VoiceAssistant", "TTS not ready yet: $text")
        }
    }

    fun stopSpeaking() {
        tts?.stop()
        _isSpeaking.value = false
    }

    fun startListening(
        promptSuggestion: String = "What are they biting?",
        onCommandRecognized: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            Log.w("VoiceAssistant", "Speech recognition not available on this device")
            return
        }

        stopSpeaking()

        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                    }

                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {
                        _isListening.value = false
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        Log.d("VoiceAssistant", "Speech recognizer error code: $error")
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        if (!matches.isNullOrEmpty()) {
                            val recognized = matches[0]
                            _lastRecognizedQuery.value = recognized
                            onCommandRecognized(recognized)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "FishINtuition listening... Ask '$promptSuggestion' or shout 'Fish on!'")
            }

            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("VoiceAssistant", "Error starting speech recognizer", e)
            _isListening.value = false
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.e("VoiceAssistant", "Error stopping recognizer", e)
        }
        _isListening.value = false
    }

    /**
     * Matches user spoken query against the angler's configured custom voice triggers.
     */
    fun processCustomVoiceCommand(
        query: String,
        targetSpeciesName: String,
        waterName: String,
        recommendedLure: String?,
        alternateLure: String? = null,
        topTackleMatched: String?,
        waterTemp: Int?,
        barometer: Double?,
        pressureTrend: String?,
        customTriggers: List<CustomVoiceTrigger> = DefaultVoiceTriggers.createDefaults(),
        onLogCatchRequested: () -> Unit,
        onSpeciesChangeRequested: (String) -> Unit
    ) {
        _lastRecognizedQuery.value = query
        val normalized = query.lowercase(Locale.ROOT)

        fun matches(intent: VoiceActionIntent): Boolean {
            val phrases = customTriggers.find { it.intent == intent }?.triggerPhrases ?: intent.defaultPhrases
            return phrases.any { phrase ->
                val clean = phrase.lowercase(Locale.ROOT).trimEnd('?', '!', '.', ' ')
                normalized.contains(clean)
            }
        }

        when {
            // 1. What are they biting / Lure & presentation recommendation
            matches(VoiceActionIntent.LURE_RECOMMENDATION) -> {
                val response = when {
                    topTackleMatched != null -> "From your tackle box, try your $topTackleMatched for $targetSpeciesName."
                    recommendedLure != null -> "For $targetSpeciesName, start with a $recommendedLure."
                    else -> "Your plan is still loading. Check the lure card on screen."
                }
                speak(response)
            }

            // 2. Tough bite / Nothing is biting
            matches(VoiceActionIntent.NOTHING_BITING) -> {
                val response = "Slow down your retrieve cadence by half immediately. Count four seconds between rod twitches and let the bait dead-stick on the bottom. If still quiet, downsize your lure profile by one size."
                _activeCadenceCoachText.value = "Slow crawl 2 ft... PAUSE 4 SECONDS... subtle twitch... PAUSE..."
                speak(response)
            }

            // 3. Change cadence / retrieve rhythm
            matches(VoiceActionIntent.CHANGE_CADENCE) -> {
                val response = "Switch to an erratic burn-and-kill rhythm. Turn the reel handle 3 fast rotations, then pause for a 2-count. Fish often bite right as it stops."
                _activeCadenceCoachText.value = "Burn 3 cranks >> KILL & PAUSE 2 SEC >> Repeat"
                speak(response)
            }

            // 4. Fish on! / Log catch
            matches(VoiceActionIntent.LOG_CATCH) -> {
                speak("Fish on! Opening your catch log.")
                onLogCatchRequested()
            }

            // 5. Read back the conditions the angler set
            matches(VoiceActionIntent.CHECK_CONDITIONS) -> {
                // Only says what the angler has set; the app has no live weather yet.
                val parts = listOfNotNull(
                    waterTemp?.let { "water temperature $it degrees" },
                    barometer?.let { "pressure $it inches" },
                    pressureTrend?.let { "pressure $it" }
                )
                val response = if (parts.isEmpty()) {
                    "You haven't set any conditions for $waterName yet. Tap the conditions button to add what you see."
                } else {
                    "Conditions you set for $waterName: ${parts.joinToString(", ")}."
                }
                speak(response)
            }

            // 6. Check digital tackle box
            matches(VoiceActionIntent.CHECK_TACKLE_BOX) -> {
                val response = if (topTackleMatched != null) {
                    "Your best matching gear in your tackle box right now is your $topTackleMatched, ready to cast."
                } else {
                    "Nothing in your tackle box matches this plan yet. Add your lures in the Tackle Box tab."
                }
                speak(response)
            }

            // 7. Backup Plan B
            matches(VoiceActionIntent.BACKUP_PLAN) -> {
                val response = if (alternateLure != null) {
                    "Plan B: switch to a $alternateLure. If they stopped chasing, a slower lure often helps."
                } else {
                    "Plan B: slow down and try a smaller lure."
                }
                speak(response)
            }

            // Species Quick Voice Switching
            normalized.contains("walleye") -> onSpeciesChangeRequested("walleye")
            normalized.contains("smallmouth") -> onSpeciesChangeRequested("smallmouth_bass")
            normalized.contains("largemouth") -> onSpeciesChangeRequested("largemouth_bass")
            normalized.contains("trout") -> onSpeciesChangeRequested("rainbow_trout")
            normalized.contains("crappie") -> onSpeciesChangeRequested("black_crappie")
            normalized.contains("redfish") -> onSpeciesChangeRequested("redfish")
            normalized.contains("snook") -> onSpeciesChangeRequested("snook")
            normalized.contains("catfish") -> onSpeciesChangeRequested("channel_catfish")
            normalized.contains("pike") -> onSpeciesChangeRequested("northern_pike")

            else -> {
                val response = "FishINtuition is listening. You can ask: 'What are they biting?', 'Nothing is biting', 'Change cadence', 'Check conditions', or shout 'Fish on!' to log your catch."
                speak(response)
            }
        }
    }

    fun release() {
        try {
            speechRecognizer?.destroy()
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.e("VoiceAssistant", "Error shutting down VoiceAssistantManager", e)
        }
    }
}
