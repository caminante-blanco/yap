package ai.moonshine.voice;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;
import androidx.core.content.ContextCompat;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

public class MicTranscriber extends Transcriber {
  private boolean isRunning = false;
  private Context parentContext;
  private boolean isMicCaptureLoopStarted = false;
  private MicCaptureProcessor micCaptureProcessor;
  private AudioLevelListener audioLevelListener;
  private CompletableFuture<Void> isLoadedSignal = new CompletableFuture<>();
  private CompletableFuture<Void> hasMicPermissionSignal =
      new CompletableFuture<>();

  public void setAudioLevelListener(AudioLevelListener listener) {
      this.audioLevelListener = listener;
      if (micCaptureProcessor != null) {
          micCaptureProcessor.setLevelListener(listener);
      }
  }

  public MicTranscriber(Context parentContext) {
    this(parentContext, new ArrayList<>());
  }

  public MicTranscriber(Context parentContext, List<TranscriberOption> options) {
    super(options);
    this.parentContext = parentContext;
    
    if (ContextCompat.checkSelfPermission(parentContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
        Log.d("MoonshineVoice", "Mic permission already granted");
        this.hasMicPermissionSignal.complete(null);
    } else {
        Log.w("MoonshineVoice", "Mic permission NOT granted yet");
    }

    // When both isLoadedSignal and hasMicPermissionSignal are complete, run
    // startProcessing()
    CompletableFuture.allOf(isLoadedSignal, hasMicPermissionSignal)
        .thenRun(() -> {
            Log.d("MoonshineVoice", "Both loaded and permission signals complete, starting processing");
            this.startProcessing();
        });
  }

  // These load* methods are overridden to complete the CompletableFuture when
  // the transcriber is loaded, so we can continue with other post-loading
  // actions.
  public void loadFromAssets(Context parentContext,
                             String modelRootDir, int modelArch) {
    super.loadFromAssets(parentContext, modelRootDir, modelArch);
    this.isLoadedSignal.complete(null);
  }

  public void loadFromFiles(String modelRootDir, int modelArch) {
    super.loadFromFiles(modelRootDir, modelArch);
    this.isLoadedSignal.complete(null);
  }

  public void loadFromMemory(byte[] encoderModelData, byte[] decoderModelData,
                             byte[] tokenizerData, int modelArch) {
    super.loadFromMemory(encoderModelData, decoderModelData, tokenizerData,
                         modelArch);
    this.isLoadedSignal.complete(null);
  }

  public void onMicPermissionGranted() {
    this.hasMicPermissionSignal.complete(null);
  }

  private void startProcessing() {
    startMicCaptureLoop();
    startAudioProcessingLoop();
  }

  private void startAudioProcessingLoop() {
    Thread audioProcessingThread = new Thread(new Runnable() {
      @Override
      public void run() {
        Log.d("MainActivity", "Starting audio processing thread");
        audioProcessingLoop();
      }
    });
    audioProcessingThread.start();
  }

  private void startMicCaptureLoop() {
    if (isMicCaptureLoopStarted) {
      return;
    }
    isMicCaptureLoopStarted = true;
    micCaptureProcessor = new MicCaptureProcessor();
    if (audioLevelListener != null) {
        micCaptureProcessor.setLevelListener(audioLevelListener);
    }
    Thread micThread = new Thread(micCaptureProcessor);
    micThread.start();
  }

  public void stop() {
    super.stop();
    this.isRunning = false;
  }

  public void start() {
    super.start();
    this.isRunning = true;
  }

  private int[] speculativeTokens = null;
  private String currentPrompt = null;

  public void setSpeculativeTokens(int[] tokens) {
      this.speculativeTokens = tokens;
  }

  public void setPrompt(String prompt) {
      super.setPrompt(prompt);
      this.currentPrompt = prompt;
  }

  private void audioProcessingLoop() {
    Log.d("MoonshineVoice", "Entering audioProcessingLoop");
    int streamHandle = createStream();
    Log.d("MoonshineVoice", "Created stream with handle: " + streamHandle);
    
    // Don't start the stream or set isRunning=true here.
    // Wait for the user to call start().
    boolean wasRunning = false;
    
    while (!Thread.currentThread().isInterrupted()) {
      float[] audioData = micCaptureProcessor.consumeAudio();
      
      if (!this.isRunning && !wasRunning) {
        try { Thread.sleep(100); } catch (InterruptedException e) { break; }
        continue;
      }

      if (audioData.length == 0) {
        try { Thread.sleep(20); } catch (InterruptedException e) { break; }
      }

      if (this.isRunning && !wasRunning) {
        Log.d("MoonshineVoice", "Transitioning to RUNNING, starting stream");
        startStream(streamHandle);
      }
      
      if (audioData.length > 0 && (this.isRunning || wasRunning)) {
        if (speculativeTokens != null && speculativeTokens.length > 0) {
            addAudioToStreamSpeculative(streamHandle, audioData, 16000, speculativeTokens);
        } else {
            addAudioToStream(streamHandle, audioData, 16000);
        }
      }

      if (!this.isRunning && wasRunning) {
        Log.d("MoonshineVoice", "Transitioning to STOPPED, stopping stream");
        stopStream(streamHandle);
      }
      wasRunning = this.isRunning;
    }
    Log.d("MoonshineVoice", "Exiting audioProcessingLoop, freeing stream");
    stopStream(streamHandle);
    freeStream(streamHandle);
  }
}
