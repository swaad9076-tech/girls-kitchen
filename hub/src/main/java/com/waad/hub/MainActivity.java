package com.waad.hub;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.Locale;

public class MainActivity extends Activity {

    private static final int REQ_MIC = 71;
    private static final int REQ_NOTIF = 73;
    private static final int REQ_SPEECH = 74;
    private static final int REQ_MEDIA = 72;
    private PermissionRequest pendingMedia;

    private static volatile boolean appFg = false;
    private WebView web;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private final Locale ttsLocale = new Locale("ar");
    private MediaRecorder rec;
    private String recPath;
    private SoundPool sp;
    private final java.util.HashMap<String, Integer> sndIds = new java.util.HashMap<>();
    private MediaPlayer ringPlayer;
    private static final String[] SOUNDS = {
        "ring", "ring_video", "answer", "answer_video", "decline",
        "busy", "end", "rec_start", "rec_pause", "rec_cancel", "rec_send", "msg"
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        web = new WebView(this);
        web.setBackgroundColor(0xFFF4FBF8);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 21) {
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        }
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(new Runnable() {
                    public void run() {
                        String[] res = request.getResources();
                        boolean cam = false, mic = false;
                        for (String r : res) {
                            if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) cam = true;
                            if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r)) mic = true;
                        }
                        java.util.List<String> need = new java.util.ArrayList<>();
                        if (cam && !hasPermission(Manifest.permission.CAMERA)) need.add(Manifest.permission.CAMERA);
                        if (mic && !hasPermission(Manifest.permission.RECORD_AUDIO)) need.add(Manifest.permission.RECORD_AUDIO);
                        if (need.isEmpty()) {
                            request.grant(res);
                        } else {
                            pendingMedia = request;
                            requestPermissions(need.toArray(new String[0]), REQ_MEDIA);
                        }
                    }
                });
            }
        });

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                    openExternal(url);
                    return true;
                }
                return false;
            }
        });
        web.addJavascriptInterface(new Bridge(), "Native");
        setContentView(web);
        web.loadUrl("file:///android_asset/index.html");

        initSounds();

        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS || tts == null) return;
            try {
                int avail = tts.isLanguageAvailable(ttsLocale);
                if (avail >= TextToSpeech.LANG_AVAILABLE) {
                    tts.setLanguage(ttsLocale);
                } else {
                    tts.setLanguage(Locale.getDefault());
                }
                tts.setSpeechRate(0.95f);
                tts.setPitch(1.0f);
                ttsReady = true;
            } catch (Exception ignored) { }
        });
    }

    private void openExternal(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception ignored) { }
    }

    private boolean hasPermission(String perm) {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean hasMicPermission() {
        if (Build.VERSION.SDK_INT < 23) return true;
        return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    private void stopRecorderQuietly() {
        if (rec != null) {
            try { rec.stop(); } catch (Exception ignored) { }
            try { rec.release(); } catch (Exception ignored) { }
            rec = null;
        }
    }

    private void initSounds() {
        try {
            AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
            sp = new SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attrs).build();
            for (String name : SOUNDS) {
                int id = getResources().getIdentifier(name, "raw", getPackageName());
                if (id != 0) sndIds.put(name, sp.load(this, id, 1));
            }
        } catch (Exception ignored) { }
    }

    private void stopRingQuietly() {
        if (ringPlayer != null) {
            try { if (ringPlayer.isPlaying()) ringPlayer.stop(); } catch (Exception ignored) { }
            try { ringPlayer.release(); } catch (Exception ignored) { }
            ringPlayer = null;
        }
    }

    public class Bridge {

        @JavascriptInterface
        public String ttsInfo() {
            try {
                String eng = tts != null ? tts.getDefaultEngine() : "";
                int av = tts != null ? tts.isLanguageAvailable(new Locale("ar")) : -2;
                boolean ar = av >= TextToSpeech.LANG_AVAILABLE;
                return "{\"engine\":" + org.json.JSONObject.quote(eng == null ? "" : eng)
                        + ",\"ar\":" + ar + ",\"ready\":" + ttsReady + "}";
            } catch (Exception e) {
                return "{\"engine\":\"\",\"ar\":false,\"ready\":false}";
            }
        }

        @JavascriptInterface
        public void ttsSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent("com.android.settings.TTS_SETTINGS"));
                } catch (Exception e) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                    } catch (Exception ignored) { }
                }
            });
        }

        @JavascriptInterface
        public void dictate() {
            runOnUiThread(() -> {
                try {
                    Intent i = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                    i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                    i.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ar-EG");
                    i.putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "اتكلمي، أنا بسمعك");
                    startActivityForResult(i, REQ_SPEECH);
                } catch (Exception e) {
                    giveSpeech("", "مفيش محرك سماع على الموبايل");
                }
            });
        }

        @JavascriptInterface
        public void keepAlive(boolean on) {
            if (on) {
                askNotifPermission();
                KeepService.start(MainActivity.this);
            } else {
                KeepService.stop(MainActivity.this);
            }
        }

        @JavascriptInterface
        public boolean appForeground() { return appFg; }

        @JavascriptInterface
        public boolean notifAllowed() {
            if (Build.VERSION.SDK_INT < 33) return true;
            return checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == PackageManager.PERMISSION_GRANTED;
        }

        @JavascriptInterface
        public void msgNotify(String who, String text) {
            KeepService.showMessage(MainActivity.this, who, text);
        }

        @JavascriptInterface
        public void speak(String text) {
            speakWith(text, TextToSpeech.QUEUE_FLUSH);
        }

        @JavascriptInterface
        public void speakAdd(String text) {
            speakWith(text, TextToSpeech.QUEUE_ADD);
        }

        private void speakWith(String text, int mode) {
            if (!ttsReady || tts == null || text == null) return;
            String t = text.trim();
            if (t.isEmpty()) return;
            try {
                tts.speak(t, mode, null, "t" + System.nanoTime());
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void stopSpeaking() {
            if (tts != null) { try { tts.stop(); } catch (Exception ignored) { } }
        }

        @JavascriptInterface
        public boolean ttsAvailable() { return ttsReady; }

        @JavascriptInterface
        public void vibrate(int ms) {
            try {
                Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
                if (v != null && v.hasVibrator()) v.vibrate(Math.max(10, Math.min(800, ms)));
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public boolean screenReader() {
            try {
                android.view.accessibility.AccessibilityManager am =
                    (android.view.accessibility.AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
                if (am == null || !am.isEnabled()) return false;
                return am.isTouchExplorationEnabled();
            } catch (Exception e) {
                return false;
            }
        }

        @JavascriptInterface
        public void openUrl(String url) {
            if (url == null) return;
            String u = url.trim();
            if (!u.startsWith("http://") && !u.startsWith("https://")) return;
            openExternal(u);
        }

        @JavascriptInterface
        public void callAudio(boolean on) {
            try {
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return;
                if (on) {
                    am.setMode(AudioManager.MODE_IN_COMMUNICATION);
                    am.setSpeakerphoneOn(true);
                } else {
                    am.setSpeakerphoneOn(false);
                    am.setMode(AudioManager.MODE_NORMAL);
                }
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public boolean micAllowed() { return hasMicPermission(); }

        @JavascriptInterface
        public void requestMic() {
            if (Build.VERSION.SDK_INT >= 23 && !hasMicPermission()) {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            }
        }

        @JavascriptInterface
        public boolean startRec() {
            if (!hasMicPermission()) { requestMic(); return false; }
            stopRecorderQuietly();
            try {
                File f = new File(getCacheDir(), "v_" + System.currentTimeMillis() + ".m4a");
                recPath = f.getAbsolutePath();
                rec = new MediaRecorder();
                rec.setAudioSource(MediaRecorder.AudioSource.MIC);
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                rec.setAudioEncodingBitRate(32000);
                rec.setAudioSamplingRate(22050);
                rec.setOutputFile(recPath);
                rec.prepare();
                rec.start();
                return true;
            } catch (Exception e) {
                stopRecorderQuietly();
                return false;
            }
        }

        @JavascriptInterface
        public String stopRec() {
            String path = recPath;
            recPath = null;
            stopRecorderQuietly();
            if (path == null) return "";
            File f = new File(path);
            if (!f.exists() || f.length() == 0) { try { f.delete(); } catch (Exception ignored) { } return ""; }
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                FileInputStream in = new FileInputStream(f);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                in.close();
                byte[] data = out.toByteArray();
                return Base64.encodeToString(data, Base64.NO_WRAP);
            } catch (Exception e) {
                return "";
            } finally {
                try { f.delete(); } catch (Exception ignored) { }
            }
        }

        @JavascriptInterface
        public boolean recording() { return rec != null; }

        @JavascriptInterface
        public void playSound(String name) {
            if (name == null || sp == null) return;
            Integer id = sndIds.get(name);
            if (id == null || id == 0) return;
            try {
                sp.play(id, 1f, 1f, 1, 0, 1f);
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void loopSound(String name) {
            stopRingQuietly();
            int id = getResources().getIdentifier(String.valueOf(name), "raw", getPackageName());
            if (id == 0) return;
            try {
                ringPlayer = MediaPlayer.create(MainActivity.this, id);
                if (ringPlayer == null) return;
                ringPlayer.setLooping(true);
                ringPlayer.setVolume(1f, 1f);
                ringPlayer.start();
            } catch (Exception ignored) { }
        }

        @JavascriptInterface
        public void stopSound() {
            stopRingQuietly();
        }

        @JavascriptInterface
        public boolean pauseRec() {
            if (rec == null) return false;
            try { rec.pause(); return true; } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public boolean resumeRec() {
            if (rec == null) return false;
            try { rec.resume(); return true; } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public void cancelRec() {
            String path = recPath;
            recPath = null;
            stopRecorderQuietly();
            if (path != null) {
                try { new File(path).delete(); } catch (Exception ignored) { }
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (web != null && requestCode == REQ_MIC) {
            boolean ok = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            web.evaluateJavascript("window.onMicResult && window.onMicResult(" + ok + ")", null);
        }
        if (requestCode == REQ_MEDIA) {
            boolean ok = grantResults.length > 0;
            for (int r : grantResults) if (r != PackageManager.PERMISSION_GRANTED) ok = false;
            if (pendingMedia != null) {
                try {
                    if (ok) pendingMedia.grant(pendingMedia.getResources());
                    else pendingMedia.deny();
                } catch (Exception ignored) { }
                pendingMedia = null;
            }
        }
    }

    private void giveSpeech(String text, String err) {
        try {
            String js = "window.onDictate && window.onDictate(" + org.json.JSONObject.quote(text)
                    + "," + org.json.JSONObject.quote(err) + ")";
            web.evaluateJavascript(js, null);
        } catch (Exception ignored) { }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SPEECH) return;
        if (resultCode != RESULT_OK || data == null) { giveSpeech("", ""); return; }
        java.util.ArrayList<String> r = data.getStringArrayListExtra(
                android.speech.RecognizerIntent.EXTRA_RESULTS);
        giveSpeech(r != null && !r.isEmpty() ? r.get(0) : "", "");
    }

    @Override
    public void onBackPressed() {
        if (web == null) { super.onBackPressed(); return; }
        web.evaluateJavascript("(window.appBack ? appBack() : false)", value -> {
            if (!"true".equals(value)) moveTaskToBack(true);
        });
    }

    private void askNotifPermission() {
        try {
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(() -> requestPermissions(
                        new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIF));
            }
        } catch (Exception ignored) { }
    }

    @Override
    protected void onResume() {
        appFg = true;
        super.onResume();
    }

    @Override
    protected void onPause() {
        appFg = false;
        stopRecorderQuietly();
        stopRingQuietly();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        stopRecorderQuietly();
        if (tts != null) { try { tts.stop(); tts.shutdown(); } catch (Exception ignored) { } }
        if (web != null) { try { web.destroy(); } catch (Exception ignored) { } }
        super.onDestroy();
    }
}
