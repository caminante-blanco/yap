package ai.moonshine.voice;

import android.media.AudioFormat;
import android.media.MediaRecorder;
import android.media.AudioRecord;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Reads a stream of audio data from the microphone on a separate thread, processing it into
 * a list of MicCaptureChunks that can be accessed via consumeChunks()
 */
public class MicCaptureProcessor implements Runnable {
    protected ReentrantLock mutex = new ReentrantLock();
    protected final List<float[]> audioChunks = new CopyOnWriteArrayList<>();
    private final int bufferSize = 512;
    private AudioLevelListener levelListener;

    public void setLevelListener(AudioLevelListener listener) {
        this.levelListener = listener;
    }

    public float[] consumeAudio() {
        mutex.lock();
        List<float[]> chunks = new ArrayList<>(audioChunks);
        audioChunks.clear();
        mutex.unlock();
        int totalLength = 0;
        for (float[] chunk : chunks) {
            totalLength += chunk.length;
        }
        float[] audio = new float[totalLength];
        int offset = 0;
        for (float[] chunk : chunks) {
            System.arraycopy(chunk, 0, audio, offset, chunk.length);
            offset += chunk.length;
        }
        return audio;
    }

    @Override
    public void run() {
        final int sampleRate = 16000;
        final int channelConfig = AudioFormat.CHANNEL_IN_MONO;
        final int audioFormat = AudioFormat.ENCODING_PCM_16BIT;
        final int minBufferSize = AudioRecord.getMinBufferSize(sampleRate, channelConfig, audioFormat);
        
        Log.d("MicCaptureProcessor", "Initializing AudioRecord: sampleRate=" + sampleRate + ", minBufferSize=" + minBufferSize);

        AudioRecord audioRecord = null;
        try {
            audioRecord = new AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION, // Use VOICE_RECOGNITION for IME
                    sampleRate,
                    channelConfig,
                    audioFormat,
                    Math.max(minBufferSize, bufferSize * 4));
            
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) {
                Log.e("MicCaptureProcessor", "AudioRecord initialization FAILED. State: " + audioRecord.getState());
                return;
            }
            Log.d("MicCaptureProcessor", "AudioRecord initialized successfully");
        } catch (SecurityException e) {
            Log.e("MicCaptureProcessor", "SecurityException: Mic permission missing: " + e.getMessage());
            return;
        }

        try {
            audioRecord.startRecording();
            if (audioRecord.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                Log.e("MicCaptureProcessor", "startRecording() called but recording state is: " + audioRecord.getRecordingState());
            } else {
                Log.d("MicCaptureProcessor", "Recording started successfully");
            }
        } catch (IllegalStateException e) {
            Log.e("MicCaptureProcessor", "Failed to start recording: " + e.getMessage());
            return;
        }

        long lastLogTime = 0;
        long totalSamplesCaptured = 0;

        while (!Thread.currentThread().isInterrupted()) {
            byte[] audioBuffer = new byte[bufferSize];
            int read = audioRecord.read(audioBuffer, 0, audioBuffer.length);

            if (read > 0) {
                mutex.lock();
                int numShorts = read / 2;
                float[] pcmAudio = new float[numShorts];
                double sumSq = 0;
                for (int i = 0; i < numShorts; i++) {
                    short pcmSample = (short) ((audioBuffer[2 * i + 1] << 8) | (audioBuffer[2 * i] & 0xff));
                    pcmAudio[i] = pcmSample / 32768.0f;
                    sumSq += pcmAudio[i] * pcmAudio[i];
                }
                audioChunks.add(pcmAudio);
                totalSamplesCaptured += numShorts;
                
                if (levelListener != null) {
                    double rms = Math.sqrt(sumSq / numShorts);
                    levelListener.onAudioLevel((float) Math.min(1.0, rms * 10.0));
                }
                
                mutex.unlock();

                long now = System.currentTimeMillis();
                if (now - lastLogTime > 1000) {
                    double rms = Math.sqrt(sumSq / numShorts);
                    Log.d("MicCaptureProcessor", "Active: Total samples=" + totalSamplesCaptured + ", Current RMS=" + rms + ", Last read=" + read);
                    lastLogTime = now;
                }
            } else if (read < 0) {
                Log.e("MicCaptureProcessor", "AudioRecord.read error: " + read);
                try { Thread.sleep(100); } catch (InterruptedException e) { break; }
            } else {
                // Read 0, just yield
                try { Thread.sleep(10); } catch (InterruptedException e) { break; }
            }
        }
        Log.d("MicCaptureProcessor", "Stopping capture loop");
        audioRecord.stop();
        audioRecord.release();
    }
}
