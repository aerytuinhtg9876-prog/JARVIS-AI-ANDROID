package com.altaf.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends Activity {
    private static final int AUDIO_PERMISSION_REQUEST = 41;
    private static final int INPUT_RATE = 16000;
    private static final int OUTPUT_RATE = 24000;
    private WebView webView;
    private AudioRecord audioRecord;
    private AudioTrack audioTrack;
    private Thread recordingThread;
    private final AtomicBoolean recording = new AtomicBoolean(false);
    private boolean waitingForPermission = false;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(android.graphics.Color.rgb(5, 11, 21));
        getWindow().setNavigationBarColor(android.graphics.Color.rgb(5, 11, 21));
        webView = new WebView(this);
        webView.setBackgroundColor(android.graphics.Color.rgb(5, 11, 21));
        webView.getSettings().setJavaScriptEnabled(true);
        webView.getSettings().setDomStorageEnabled(true);
        webView.getSettings().setAllowFileAccess(true);
        webView.getSettings().setAllowContentAccess(false);
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new AndroidAudioBridge(), "AndroidAudio");
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    private class AndroidAudioBridge {
        @JavascriptInterface public void startRecording() {
            runOnUiThread(() -> beginAudioCapture());
        }
        @JavascriptInterface public void stopRecording() {
            stopAudioCapture();
        }
        @JavascriptInterface public void playAudio(String base64Pcm) {
            if (base64Pcm == null || base64Pcm.isEmpty()) return;
            try {
                byte[] pcm = Base64.decode(base64Pcm, Base64.DEFAULT);
                synchronized (MainActivity.this) {
                    ensureAudioTrack();
                    if (audioTrack != null && audioTrack.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) audioTrack.play();
                    if (audioTrack != null) audioTrack.write(pcm, 0, pcm.length, AudioTrack.WRITE_BLOCKING);
                }
            } catch (Exception e) {
                sendJs("window.onNativeAudioError && window.onNativeAudioError('Audio playback failed');");
            }
        }
        @JavascriptInterface public void stopPlayback() {
            synchronized (MainActivity.this) {
                if (audioTrack != null) { audioTrack.pause(); audioTrack.flush(); }
            }
        }
    }

    private void beginAudioCapture() {
        if (recording.get()) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            waitingForPermission = true;
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, AUDIO_PERMISSION_REQUEST);
            return;
        }
        int min = AudioRecord.getMinBufferSize(INPUT_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) { sendJs("window.onNativeAudioError && window.onNativeAudioError('Microphone is unavailable on this device');"); return; }
        try {
            audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, INPUT_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096));
            audioRecord.startRecording();
            recording.set(true);
            sendJs("window.onNativeMicReady && window.onNativeMicReady();");
            recordingThread = new Thread(() -> {
                byte[] buffer = new byte[2048];
                while (recording.get()) {
                    int count = audioRecord.read(buffer, 0, buffer.length);
                    if (count > 0) {
                        byte[] frame = new byte[count];
                        System.arraycopy(buffer, 0, frame, 0, count);
                        String encoded = Base64.encodeToString(frame, Base64.NO_WRAP);
                        sendJs("window.onNativeAudioChunk && window.onNativeAudioChunk('" + encoded + "');");
                    }
                }
            }, "JARVIS-Gemini-Mic");
            recordingThread.start();
        } catch (Exception e) {
            recording.set(false);
            sendJs("window.onNativeAudioError && window.onNativeAudioError('Could not start microphone capture');");
        }
    }

    private synchronized void ensureAudioTrack() {
        if (audioTrack != null && audioTrack.getState() == AudioTrack.STATE_INITIALIZED) return;
        int min = AudioTrack.getMinBufferSize(OUTPUT_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) return;
        audioTrack = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(OUTPUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(min, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
    }

    private void stopAudioCapture() {
        recording.set(false);
        try {
            if (audioRecord != null) {
                if (audioRecord.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) audioRecord.stop();
                audioRecord.release();
            }
        } catch (Exception ignored) { }
        audioRecord = null;
        recordingThread = null;
    }

    private void sendJs(String script) {
        runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript(script, null); });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == AUDIO_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED && waitingForPermission) {
                waitingForPermission = false;
                beginAudioCapture();
            } else {
                waitingForPermission = false;
                sendJs("window.onNativeAudioError && window.onNativeAudioError('Microphone permission is required');");
            }
        }
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        stopAudioCapture();
        synchronized (this) {
            if (audioTrack != null) { audioTrack.pause(); audioTrack.flush(); audioTrack.release(); audioTrack = null; }
        }
        if (webView != null) { webView.removeJavascriptInterface("AndroidAudio"); webView.destroy(); }
        super.onDestroy();
    }
}
