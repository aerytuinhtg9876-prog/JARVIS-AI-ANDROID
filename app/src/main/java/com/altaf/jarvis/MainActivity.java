package com.altaf.jarvis;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.NoiseSuppressor;
import android.media.audiofx.AutomaticGainControl;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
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
    private TextToSpeech jarvisTts;
    private AudioRecord audioRecord;
    private AudioTrack audioTrack;
    private AudioManager audioManager;
    private AcousticEchoCanceler echoCanceler;
    private NoiseSuppressor noiseSuppressor;
    private AutomaticGainControl gainControl;
    private int previousAudioMode = AudioManager.MODE_NORMAL;
    private boolean previousSpeakerphone = false;
    private Thread recordingThread;
    private final AtomicBoolean recording = new AtomicBoolean(false);
    private boolean waitingForPermission = false;

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        jarvisTts = new TextToSpeech(this, status -> { if (status == TextToSpeech.SUCCESS && jarvisTts != null) jarvisTts.setLanguage(new Locale("hi", "IN")); });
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
        @JavascriptInterface public boolean saveGeminiApiKey(String key) {
            if (key == null || key.trim().isEmpty()) return false;
            SharedPreferences prefs = getSharedPreferences("jarvis_private_settings", MODE_PRIVATE);
            return prefs.edit().putString("gemini_api_key", key.trim()).commit();
        }
        @JavascriptInterface public String getGeminiApiKey() {
            SharedPreferences prefs = getSharedPreferences("jarvis_private_settings", MODE_PRIVATE);
            return prefs.getString("gemini_api_key", "");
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
                if (webView != null) webView.postDelayed(() -> JarvisAccessibilityService.clickFirstYouTubeVideo(), 2200);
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
        @JavascriptInterface public void speak(String text) {
            runOnUiThread(() -> {
                if (jarvisTts != null && text != null && !text.trim().isEmpty())
                    jarvisTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis-status");
            });
        }
        @JavascriptInterface public void openAccessibilitySettings() {
            runOnUiThread(() -> { try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('Accessibility settings could not be opened');"); } });
        }
        @JavascriptInterface public void openOverlaySettings() {
            runOnUiThread(() -> { try { Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())); startActivity(i); } catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('Overlay settings could not be opened');"); } });
        }
        @JavascriptInterface public void requestContactsPermission() {
            runOnUiThread(() -> { if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 42); });
        }
        @JavascriptInterface public String getPhoneControlStatus() {
            boolean contacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
            boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
            boolean overlay = android.os.Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(MainActivity.this);
            boolean accessibility = JarvisAccessibilityService.isEnabled();
            return "{\"accessibility\":"+accessibility+",\"overlay\":"+overlay+",\"contacts\":"+contacts+",\"mic\":"+mic+"}";
        }
        @JavascriptInterface public void tapScreen(float x, float y) {
            runOnUiThread(() -> {
                boolean ok = JarvisAccessibilityService.tap(x, y);
                sendJs("window.onNativeActionResult && window.onNativeActionResult(" + (ok ? "'Tap gesture sent'" : "'Gesture नहीं चला। Accessibility permission और Android version जाँचें।'") + ");");
            });
        }
        @JavascriptInterface public void performPhoneAction(String action) {
            runOnUiThread(() -> {
                String a = action == null ? "" : action.toLowerCase().trim();
                boolean ok;
                switch (a) {
                    case "back": ok = JarvisAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); break;
                    case "home": ok = JarvisAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); break;
                    case "recents": ok = JarvisAccessibilityService.global(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS); break;
                    case "scroll": ok = JarvisAccessibilityService.scroll(true); break;
                    case "scroll up": ok = JarvisAccessibilityService.scroll(false); break;
                    default: ok = JarvisAccessibilityService.clickText(action); break;
                }
                sendJs("window.onNativeActionResult && window.onNativeActionResult(" + (ok ? "'Action completed'" : "'Phone Control चालू नहीं है या स्क्रीन पर कंट्रोल नहीं मिला। Accessibility permission जाँचें।'") + ");");
            });
        }
        @JavascriptInterface public void sendWhatsAppToContact(String contactName, String message) {
            runOnUiThread(() -> {
                String name = contactName == null ? "" : contactName.trim();
                String body = message == null ? "" : message.trim();
                if (name.isEmpty() || body.isEmpty()) { sendJs("window.onNativeActionResult && window.onNativeActionResult('नाम और संदेश दोनों चाहिए।');"); return; }
                if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 42);
                    sendJs("window.onNativeActionResult && window.onNativeActionResult('Contacts permission दें, फिर कमांड दोहराएँ।');"); return;
                }
                String number = null;
                android.database.Cursor c = null;
                try {
                    c = getContentResolver().query(android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                        new String[]{android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER},
                        android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " LIKE ?",
                        new String[]{"%" + name + "%"}, null);
                    if (c != null && c.moveToFirst()) number = c.getString(0);
                } catch (Exception ignored) { } finally { if (c != null) c.close(); }
                if (number != null) {
                    String digits = number.replaceAll("[^0-9]", "");
                    if (digits.length() == 10) digits = "91" + digits;
                    try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + digits + "?text=" + Uri.encode(body)))); sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp खुल गया है। संदेश जाँचकर Send दबाएँ।');"); }
                    catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp नहीं खुल पाया।');"); }
                } else if (JarvisAccessibilityService.prepareWhatsAppMessage(name, body)) {
                    try { startActivity(getPackageManager().getLaunchIntentForPackage("com.whatsapp")); sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp में संपर्क खोजने की कोशिश हो रही है। संदेश भेजने से पहले जाँचें।');"); }
                    catch (Exception e) { sendJs("window.onNativeActionResult && window.onNativeActionResult('WhatsApp इंस्टॉल नहीं है या खुल नहीं पाया।');"); }
                } else sendJs("window.onNativeActionResult && window.onNativeActionResult('संपर्क नहीं मिला। Contacts में नंबर सेव करें और Accessibility चालू करें।');");
            });
        }
        @JavascriptInterface public void launchInstalledApp(String appName) {
            runOnUiThread(() -> {
                String wanted = appName == null ? "" : appName.trim().toLowerCase();
                android.content.Intent main = new android.content.Intent(android.content.Intent.ACTION_MAIN, null);
                main.addCategory(android.content.Intent.CATEGORY_LAUNCHER);
                for (android.content.pm.ResolveInfo info : getPackageManager().queryIntentActivities(main, 0)) {
                    CharSequence label = info.loadLabel(getPackageManager());
                    if (label != null && label.toString().toLowerCase().contains(wanted)) {
                        try { startActivity(getPackageManager().getLaunchIntentForPackage(info.activityInfo.packageName)); return; } catch (Exception ignored) { }
                    }
                }
                sendJs("window.onNativeActionResult && window.onNativeActionResult('इस नाम का इंस्टॉल्ड ऐप नहीं मिला।');");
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
            previousAudioMode = audioManager.getMode();
            previousSpeakerphone = audioManager.isSpeakerphoneOn();
            audioManager.setMode(AudioManager.MODE_IN_COMMUNICATION);
            audioManager.setSpeakerphoneOn(true);
            audioRecord = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, INPUT_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096));
            if (audioRecord.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("AudioRecord initialization failed");
            int sessionId = audioRecord.getAudioSessionId();
            try { if (AcousticEchoCanceler.isAvailable()) { echoCanceler = AcousticEchoCanceler.create(sessionId); if (echoCanceler != null) echoCanceler.setEnabled(true); } } catch (Exception ignored) { }
            try { if (NoiseSuppressor.isAvailable()) { noiseSuppressor = NoiseSuppressor.create(sessionId); if (noiseSuppressor != null) noiseSuppressor.setEnabled(true); } } catch (Exception ignored) { }
            try { if (AutomaticGainControl.isAvailable()) { gainControl = AutomaticGainControl.create(sessionId); if (gainControl != null) gainControl.setEnabled(true); } } catch (Exception ignored) { }
            audioRecord.startRecording();
            if (audioRecord.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IllegalStateException("Microphone did not enter recording state");
            recording.set(true);
            sendJs("window.onNativeMicReady && window.onNativeMicReady();");
            recordingThread = new Thread(() -> {
                byte[] buffer = new byte[1280]; // 40 ms of mono PCM16 at 16 kHz
                while (recording.get()) {
                    int count = audioRecord.read(buffer, 0, buffer.length, AudioRecord.READ_BLOCKING);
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
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(OUTPUT_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(Math.max(min, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM).build();
    }

    private void stopAudioCapture() {
        recording.set(false);
        AudioRecord recorder = audioRecord;
        Thread reader = recordingThread;
        audioRecord = null;
        recordingThread = null;
        try {
            if (recorder != null && recorder.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) recorder.stop();
        } catch (Exception ignored) { }
        if (reader != null && reader != Thread.currentThread()) {
            try { reader.join(250); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        try { if (recorder != null) recorder.release(); } catch (Exception ignored) { }
        try { if (echoCanceler != null) echoCanceler.release(); } catch (Exception ignored) { }
        try { if (noiseSuppressor != null) noiseSuppressor.release(); } catch (Exception ignored) { }
        try { if (gainControl != null) gainControl.release(); } catch (Exception ignored) { }
        echoCanceler = null; noiseSuppressor = null; gainControl = null;
        try {
            if (audioManager != null) {
                audioManager.setSpeakerphoneOn(previousSpeakerphone);
                audioManager.setMode(previousAudioMode);
            }
        } catch (Exception ignored) { }
    }

    private void sendJs(String script) {
        runOnUiThread(() -> { if (webView != null) webView.evaluateJavascript(script, null); });
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 42) { sendJs("window.refreshPhonePermissions && window.refreshPhonePermissions();"); return; }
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
        if (jarvisTts != null) { jarvisTts.stop(); jarvisTts.shutdown(); jarvisTts = null; }
        if (webView != null) { webView.removeJavascriptInterface("AndroidAudio"); webView.destroy(); }
        super.onDestroy();
    }
}
