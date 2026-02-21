package com.yap

import android.inputmethodservice.InputMethodService
import android.util.Log
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.content.Context
import android.os.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.*
import androidx.savedstate.*
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import ai.moonshine.voice.*
import com.yap.text.StablePrefixEngine
import com.yap.ui.VoiceInputView
import java.util.function.Consumer

class YapIME : InputMethodService(), Consumer<TranscriptEvent>, TranscriptEvent.Visitor, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val TAG = "YapIME"
    private var transcriber: MicTranscriber? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefixEngine = StablePrefixEngine()
    private var vibrator: Vibrator? = null

    private var isRecordingState = mutableStateOf(false)
    private var audioLevelState = mutableStateOf(0f)

    // Robust Lifecycle/SavedState/ViewModel management
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "LIFECYCLE: onCreate")
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vibratorManager.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        try {
            JNI.ensureLibraryLoaded()
            val options = ArrayList<TranscriberOption>()
            options.add(TranscriberOption("vad_threshold", "0.4")) 
            options.add(TranscriberOption("transcription_interval", "0.25"))
            options.add(TranscriberOption("log_api_calls", "true"))
            
            transcriber = MicTranscriber(this, options)
            transcriber?.setAudioLevelListener { level ->
                mainHandler.post { audioLevelState.value = level }
            }
            transcriber?.loadFromAssets(this, "moonshine/small", 4)
            transcriber?.onMicPermissionGranted() 
            Log.i(TAG, "ENGINE: Loaded Small Streaming (Arch 4)")
        } catch (e: Exception) {
            Log.e(TAG, "ENGINE: Failed to initialize", e)
        }
        
        transcriber?.addListener(this)
    }

    override fun onCreateInputView(): View {
        Log.i(TAG, "LIFECYCLE: onCreateInputView")
        
        val root = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(android.graphics.Color.BLACK) // Minimal black background
        }

        // Diagnostic text to prove view is attached even if Compose fails
        val diagnosticText = TextView(this).apply {
            text = "YAP ENGINE IDLE"
            setTextColor(android.graphics.Color.DKGRAY)
            textSize = 10f
            gravity = android.view.Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(diagnosticText)

        val composeView = ComposeView(this).apply {
            // CRITICAL: Set all tree owners for Compose
            setViewTreeLifecycleOwner(this@YapIME)
            setViewTreeSavedStateRegistryOwner(this@YapIME)
            setViewTreeViewModelStoreOwner(this@YapIME)
            
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
            
            setContent {
                Log.d("YapUI", "COMPOSE: Executing VoiceInputView Content")
                VoiceInputView(
                    isRecording = isRecordingState.value,
                    audioLevel = audioLevelState.value,
                    onToggle = { 
                        Log.i(TAG, "UI: Mic Toggle Requested")
                        toggleDictation() 
                    },
                    onSwitchKeyboard = { 
                        Log.i(TAG, "UI: Keyboard Switch Requested")
                        switchToPreviousInputMethod() 
                    }
                )
            }
        }
        root.addView(composeView)
        
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        Log.i(TAG, "LIFECYCLE: Moved to RESUMED")
        
        return root
    }

    private fun toggleDictation() {
        if (isRecordingState.value) stopDictation() else startDictation()
    }

    private fun startDictation() {
        Log.i(TAG, "CONTROL: startDictation")
        isRecordingState.value = true
        prefixEngine.reset()
        
        val contextText = currentInputConnection?.getTextBeforeCursor(100, 0)?.toString() ?: ""
        if (contextText.isNotBlank()) {
            Log.d(TAG, "CONTROL: Prompting with '$contextText'")
            transcriber?.setPrompt(contextText)
        }

        vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        transcriber?.start()
    }

    private fun stopDictation() {
        Log.i(TAG, "CONTROL: stopDictation")
        isRecordingState.value = false
        transcriber?.stop()
        transcriber?.setSpeculativeTokens(null)
        vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
    }

    private fun vibrate(effect: VibrationEffect) {
        vibrator?.vibrate(effect)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        Log.d(TAG, "LIFECYCLE: onStartInputView")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        Log.d(TAG, "LIFECYCLE: onFinishInputView")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        if (isRecordingState.value) stopDictation()
    }

    override fun onDestroy() {
        super.onDestroy()
        Log.i(TAG, "LIFECYCLE: onDestroy")
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }

    override fun onLineTextChanged(event: TranscriptEvent.LineTextChanged) {
        val text = event.line.text ?: ""
        Log.v(TAG, "ENGINE: Hypothesis = \"$text\"")
        
        prefixEngine.processUpdate(text, object : StablePrefixEngine.Callback {
            override fun onCommit(commitText: String) {
                Log.i(TAG, "IME: COMMIT \"$commitText\"")
                mainHandler.post {
                    currentInputConnection?.commitText(commitText, 1)
                    vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                }
            }

            override fun onCompose(composeText: String) {
                Log.d(TAG, "IME: COMPOSE \"$composeText\"")
                mainHandler.post {
                    currentInputConnection?.setComposingText(composeText, 1)
                }
            }
        })
    }

    override fun onLineCompleted(event: TranscriptEvent.LineCompleted) {
        val text = event.line.text ?: ""
        Log.i(TAG, "ENGINE: Line Finalized = \"$text\"")
        
        mainHandler.post {
            val residual = prefixEngine.getUncommittedSuffix()
            if (residual.isNotBlank()) {
                Log.i(TAG, "IME: FINAL RESIDUAL COMMIT \"$residual\"")
                currentInputConnection?.commitText(residual.trim() + " ", 1)
            } else {
                currentInputConnection?.finishComposingText()
                currentInputConnection?.commitText(" ", 1)
            }
            prefixEngine.reset()
        }
    }

    override fun onError(event: TranscriptEvent.Error) {
        Log.e(TAG, "CRITICAL: Native Engine Error", event.cause)
        mainHandler.post { stopDictation() }
    }

    override fun accept(event: TranscriptEvent) {
        event.accept(this)
    }

    override fun onLineStarted(event: TranscriptEvent.LineStarted) {
        Log.d(TAG, "ENGINE: Line Started ID=${event.line.id}")
    }
    override fun onLineUpdated(event: TranscriptEvent.LineUpdated) {}
}
