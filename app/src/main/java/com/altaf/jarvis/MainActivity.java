package com.altaf.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.net.Uri;
import android.provider.Settings;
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

        @JavascriptInterface public void openYoutubeSearch(String query) {
            runOnUiThread(() -> {
                String q = query == null ? "" : query.trim();
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q)));
                intent.setPackage("com.google.android.youtube");
                try { startActivity(intent); }
                catch (Exception e) {
                    intent.setPackage(null);
                    try { startActivity(intent); } catch (Exception ignored) { sendJs("window.onNativeActionResult && window.onNativeActionResult('YouTube could not be opened');"); }
                }
            });
        }
        @JavascriptInterface public void openWhatsApp(String phone, String message) {
            runOnUiThread(() -> {
                String number = phone == null ? "" : phone.replaceAll("[^0-9]", "");
                String text = message == null ? "" : message;
                if (number.length() < 10 || number.length() > 15 || text.trim().isEmpty()) {
                    sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp needs a valid phone number and message');");
                    return;
                }
                Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + number + "?text=" + Uri.encode(text)));
                try { startActivity(intent); }
                catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp could not be opened');"); }
            });
        }
        @JavascriptInterface public void openApp(String appName) {
            runOnUiThread(() -> {
                String key = appName == null ? "" : appName.toLowerCase().trim();
                String packageName = null;
                String fallback = null;
                switch (key) {
                    case "youtube": packageName = "com.google.android.youtube"; fallback = "https://www.youtube.com"; break;
                    case "whatsapp": packageName = "com.whatsapp"; fallback = "https://www.whatsapp.com"; break;
                    case "chrome": packageName = "com.android.chrome"; fallback = "https://www.google.com"; break;
                    case "maps": packageName = "com.google.android.apps.maps"; fallback = "https://maps.google.com"; break;
                    case "camera": packageName = "com.android.camera"; break;
                    case "gmail": packageName = "com.google.android.gm"; fallback = "https://mail.google.com"; break;
                    case "instagram": packageName = "com.instagram.android"; fallback = "https://www.instagram.com"; break;
                    case "facebook": packageName = "com.facebook.katana"; fallback = "https://www.facebook.com"; break;
                    case "playstore": packageName = "com.android.vending"; fallback = "https://play.google.com/store"; break;
                    case "settings": startActivity(new Intent(Settings.ACTION_SETTINGS)); return;
                    case "phone": startActivity(new Intent(Intent.ACTION_DIAL)); return;
                    case "messages": startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING)); return;
                    default: sendJs("window.onNativeActionResult && window.onNativeActionResult('This app is not in the allowed quick-launch list yet');"); return;
                }
                try {
                    Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
                    if (launch != null) startActivity(launch);
                    else if (fallback != null) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback)));
                    else sendJs("window.onNativeActionResult && window.onNativeActionResult('App is not installed');");
                } catch (Exception e) {
                    if (fallback != null) {
                        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(fallback))); }
                        catch (Exception ignored) { sendJs("window.onNativeActionResult && window.onNativeActionResult('Could not open app');"); }
                    } else sendJs("window.onNativeActionResult && window.onNativeActionResult('Could not open app');");
                }
            });
        }
        @JavascriptInterface public void openSystemSettings(String section) {
            runOnUiThread(() -> {
                String key = section == null ? "" : section.toLowerCase().trim();
                Intent intent;
                if ("wifi".equals(key)) intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
                else if ("bluetooth".equals(key)) intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                else if ("display".equals(key)) intent = new Intent(Settings.ACTION_DISPLAY_SETTINGS);
                else if ("sound".equals(key)) intent = new Intent(Settings.ACTION_SOUND_SETTINGS);
                else if ("battery".equals(key)) intent = new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS);
                else intent = new Intent(Settings.ACTION_SETTINGS);
                try { startActivity(intent); }
                catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('Could not open system settings');"); }
            });
        }
        @JavascriptInterface public void dialNumber(String phone) {
            runOnUiThread(() -> {
                String number = phone == null ? "" : phone.replaceAll("[^0-9+]", "");
                if (number.isEmpty()) return;
                try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)))); }
                catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('Dialer could not be opened');"); }
            });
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
