package com.sakbuddy.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.hardware.camera2.CameraManager;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONObject;

public class BuddyService extends Service {
    static volatile boolean running = false;
    private static volatile String lastPkg = null;
    private static volatile boolean assistOnly = false;
    private static volatile boolean warmed = false;
    private volatile boolean vadOn = false;
    private static final String TTS_URL = "https://adn-academy-api.onrender.com/api/tts";
    private static final String[] SUB_WORDS = {"adnan", "adnaan", "अदनान", "दनान", "अदनां", "عدنان", "دنان"};
    private static final String[] WARM = {"जी बोलिए, मैं क्या कर सकता हूँ?", "हो गया।", "ठीक है, रद्द कर दिया।", "हाँ या नहीं बोलिए।"};
    private static final int WAKE = 1, CMD = 2, NONE = 0;
    private static final String[] WAKE_WORDS = {"adnan", "अदनान", "अदनां", "अदनन", "عدنان", "anwar", "अनवर", "अनवार", "انور", "buddy", "बडी", "बड्डी", "बैडी", "बुड्डी", "सैक", "sak", "بڈی", "بیڈی"};

    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private int mode = NONE;
    private WindowManager wm;
    private WebView web;
    private boolean overlayOn = false, muted = false;
    private AudioManager am;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private String pendingTts = null;

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public void onCreate() {
        super.onCreate();
        am = (AudioManager) getSystemService(AUDIO_SERVICE);
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    private void js(final String code) {
        h.post(new Runnable() { public void run() { if (web != null) web.evaluateJavascript(code, null); } });
    }

    private Notification notif() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel c = new NotificationChannel("buddy", "Adnan Anwar", NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
        Intent stop = new Intent(this, BuddyService.class).setAction("STOP");
        PendingIntent pi = PendingIntent.getService(this, 1, stop, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent show = new Intent(this, BuddyService.class).setAction("SHOW");
        PendingIntent pshow = PendingIntent.getService(this, 2, show, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, "buddy") : new Notification.Builder(this);
        b.setContentTitle("अदनान अनवर सुन रहा है").setContentText("'अदनान' बोलिए — मैं स्क्रीन पर आ जाऊँगा")
         .setSmallIcon(android.R.drawable.ic_btn_speak_now).setOngoing(true)
         .setContentIntent(pshow)
         .addAction(new Notification.Action.Builder(android.R.drawable.ic_btn_speak_now, "बुलाओ", pshow).build())
         .addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "बंद करो", pi).build());
        return b.build();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if ("STOP".equals(a)) { stopSelf(); return START_NOT_STICKY; }
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, notif(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            else startForeground(1, notif());
        } catch (Exception e) { stopSelf(); return START_NOT_STICKY; }
        running = true;
        prewarm();
        if ("SHOW".equals(a)) { assistOnly = intent != null && intent.getBooleanExtra("assist", false); if (!overlayOn) wake(); }
        else { assistOnly = false; if (!overlayOn) startWake(); }
        return START_STICKY;
    }

    // ---------- speech recognition
    private void mute() {
        if (true) return;
        try { if (!muted && !am.isMusicActive()) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0); muted = true; } } catch (Exception e) { }
    }
    private void unmute() {
        try { if (muted) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0); muted = false; } } catch (Exception e) { }
    }

    private boolean isWake(ArrayList<String> list) {
        if (list == null) return false;
        for (String s : list) {
            String low = s.toLowerCase(Locale.ROOT);
            for (String w : SUB_WORDS) if (low.contains(w)) return true;
            String[] toks = low.split("[\\s,.!?]+");
            for (String t : toks) for (String w : WAKE_WORDS) if (t.equals(w)) return true;
        }
        return false;
    }

    private final RecognitionListener rl = new RecognitionListener() {
        public void onReadyForSpeech(Bundle b) { h.postDelayed(new Runnable() { public void run() { unmute(); } }, 350); }
        public void onBeginningOfSpeech() { }
        public void onRmsChanged(float v) { }
        public void onBufferReceived(byte[] b) { }
        public void onEndOfSpeech() { }
        public void onEvent(int t, Bundle b) { }
        public void onPartialResults(Bundle b) {
            if (mode == WAKE && isWake(b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))) {
                mode = NONE;
                try { sr.cancel(); } catch (Exception e) { }
                wake();
            }
        }
        public void onResults(Bundle b) {
            ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            if (mode == WAKE) {
                if (isWake(r)) { mode = NONE; wake(); } else restartWake(300);
            } else if (mode == CMD) {
                mode = NONE;
                if (r != null && !r.isEmpty()) js("window.onVoice&&onVoice(" + JSONObject.quote(r.get(0)) + ")");
                else js("window.onVoiceErr&&onVoiceErr('empty')");
            }
        }
        public void onError(int e) {
            unmute();
            if (mode == CMD) { mode = NONE; js("window.onVoiceErr&&onVoiceErr('" + e + "')"); return; }
            if (mode != WAKE) return;
            if (e == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) { stopSelf(); return; }
            if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY || e == SpeechRecognizer.ERROR_CLIENT) { destroyRec(); restartWake(1500); }
            else restartWake(400);
        }
    };

    private void destroyRec() { try { if (sr != null) { sr.cancel(); sr.destroy(); } } catch (Exception e) { } sr = null; }

    private void startRec(String lang, boolean wakeMode) {
        try {
            if (sr == null) { sr = SpeechRecognizer.createSpeechRecognizer(this); sr.setRecognitionListener(rl); }
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
            i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, getPackageName());
            mode = wakeMode ? WAKE : CMD;
            if (wakeMode) mute();
            sr.startListening(i);
        } catch (Exception e) {
            mode = NONE;
            unmute();
            if (wakeMode) restartWake(2500); else js("window.onVoiceErr&&onVoiceErr('x')");
        }
    }

    private void startWake() {
        if (!running || overlayOn) return;
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED && startVad()) return;
        startRec("hi-IN", true);
    }

    // idle listening: one steady AudioRecord (no beeps, no on/off blinking). Recognizer starts only when someone speaks.
    private boolean startVad() {
        if (vadOn) return true;
        try {
            final int rate = 16000;
            int min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            if (min <= 0) return false;
            final AudioRecord rec = new AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096) * 2);
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); return false; }
            rec.startRecording();
            vadOn = true;
            mode = NONE;
            new Thread(new Runnable() { public void run() {
                short[] buf = new short[320];
                double floor = 150; int hot = 0;
                while (vadOn) {
                    int n = rec.read(buf, 0, buf.length);
                    if (n < 0) break;
                    if (n == 0) continue;
                    double s = 0;
                    for (int k = 0; k < n; k++) s += buf[k] * (double) buf[k];
                    double rms = Math.sqrt(s / n);
                    if (rms < floor * 2.2) { floor = floor * 0.98 + rms * 0.02; if (floor < 80) floor = 80; hot = 0; }
                    else if (rms > Math.max(320, floor * 2.5)) { if (++hot >= 2) break; }
                    else hot = 0;
                }
                try { rec.stop(); } catch (Exception e) { }
                rec.release();
                final boolean trig = vadOn;
                vadOn = false;
                if (trig) h.post(new Runnable() { public void run() { if (running && !overlayOn && mode != CMD) startRec("hi-IN", true); } });
            } }).start();
            return true;
        } catch (Exception e) { vadOn = false; return false; }
    }
    private void restartWake(long ms) { h.postDelayed(new Runnable() { public void run() { if (running && !overlayOn && mode != CMD && !assistOnly) startWake(); } }, ms); }

    private boolean protectedPkg(String pn) {
        return pn == null || pn.equals(getPackageName()) || pn.startsWith("com.google.android.gms") || pn.startsWith("com.google.android.googlequicksearchbox")
            || pn.startsWith("com.google.android.tts") || pn.startsWith("com.android.") || pn.startsWith("android") || pn.contains("inputmethod")
            || pn.contains("launcher") || pn.contains("systemui") || pn.contains("assistant") || pn.contains("webview") || pn.contains("vending");
    }

    private File ttsCache(String json) {
        try {
            JSONObject o = new JSONObject(json);
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] d = md.digest((o.optString("lang") + "|" + o.optString("text")).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            File dir = new File(getCacheDir(), "tts"); dir.mkdirs();
            return new File(dir, sb.toString());
        } catch (Exception e) { return null; }
    }

    private String[] httpPost(String url, String json, boolean bin) {
        try {
            File cf = bin ? ttsCache(json) : null;
            if (cf != null && cf.exists()) {
                FileInputStream fi = new FileInputStream(cf); ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
                while ((n = fi.read(b)) > 0) bo.write(b, 0, n);
                fi.close();
                String all = bo.toString("UTF-8"); int nl = all.indexOf('\n');
                if (nl > 0) return new String[]{all.substring(nl + 1), all.substring(0, nl)};
            }
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(20000); c.setReadTimeout(bin ? 30000 : 80000);
            c.setRequestMethod("POST"); c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json");
            OutputStream os = c.getOutputStream(); os.write(json.getBytes("UTF-8")); os.close();
            int code = c.getResponseCode();
            if (code >= 400) return new String[]{null, ""};
            InputStream in = c.getInputStream(); ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n;
            while ((n = in.read(b)) > 0) bo.write(b, 0, n);
            String ct = c.getContentType(); if (ct == null) ct = bin ? "audio/mpeg" : "application/json";
            ct = ct.replace("\n", " ");
            String out = bin ? Base64.encodeToString(bo.toByteArray(), Base64.NO_WRAP) : bo.toString("UTF-8");
            if (bin && cf != null && out.length() > 200) { FileOutputStream fo = new FileOutputStream(cf); fo.write((ct + "\n" + out).getBytes("UTF-8")); fo.close(); }
            return new String[]{out, ct};
        } catch (Exception e) { return new String[]{null, ""}; }
    }

    private void prewarm() {
        if (warmed) return;
        warmed = true;
        new Thread(new Runnable() { public void run() {
            for (String t : WARM) {
                try { httpPost(TTS_URL, new JSONObject().put("text", t).put("lang", "hi").toString(), true); } catch (Exception e) { }
            }
        } }).start();
    }

    // ---------- overlay with the avatar
    private void wake() {
        if (overlayOn) return;
        if (!Settings.canDrawOverlays(this)) { restartWake(1000); return; }
        overlayOn = true;
        vadOn = false;
        unmute();
        h.post(new Runnable() { public void run() { showOverlay(); } });
    }

    private void showOverlay() {
        try {
            web = new WebView(getApplicationContext());
            WebSettings s = web.getSettings();
            s.setJavaScriptEnabled(true);
            s.setDomStorageEnabled(true);
            s.setAllowFileAccess(true);
            s.setMediaPlaybackRequiresUserGesture(false);
            s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            web.setBackgroundColor(0);
            web.addJavascriptInterface(new Bridge(), "Buddy");
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) { js("window.onWake&&onWake()"); }
            });
            DisplayMetrics dm = getResources().getDisplayMetrics();
            int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, (int) (dm.heightPixels * 0.62), type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.BOTTOM;
            wm.addView(web, lp);
            web.loadUrl("file:///android_asset/www/avatar.html");
        } catch (Exception e) {
            web = null;
            overlayOn = false;
            restartWake(2000);
        }
    }

    private void removeOverlay() {
        try { if (web != null) { wm.removeView(web); web.destroy(); } } catch (Exception e) { }
        web = null;
        overlayOn = false;
        try { if (tts != null) tts.stop(); } catch (Exception e) { }
    }

    private void speak(final String text) {
        if (tts == null) {
            pendingTts = text;
            tts = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
                public void onInit(int status) {
                    if (status != TextToSpeech.SUCCESS) { js("window.onTtsDone&&onTtsDone()"); return; }
                    int r = tts.setLanguage(new Locale("hi", "IN"));
                    if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) tts.setLanguage(Locale.getDefault());
                    tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                        public void onStart(String id) { js("Avatar.level(null);Avatar.speaking(true)"); }
                        public void onDone(String id) { js("Avatar.speaking(false);window.onTtsDone&&onTtsDone()"); }
                        public void onError(String id) { js("Avatar.speaking(false);window.onTtsDone&&onTtsDone()"); }
                    });
                    ttsReady = true;
                    if (pendingTts != null) { tts.speak(pendingTts, TextToSpeech.QUEUE_FLUSH, null, "u"); pendingTts = null; }
                }
            });
            return;
        }
        if (!ttsReady) { pendingTts = text; return; }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u");
    }

    public class Bridge {
        @JavascriptInterface public void listen(final String lang) {
            h.post(new Runnable() { public void run() { destroyRec(); startRec(lang, false); } });
        }
        @JavascriptInterface public void tts(final String text) {
            h.post(new Runnable() { public void run() { speak(text); } });
        }
        @JavascriptInterface public void hide() {
            h.post(new Runnable() { public void run() { destroyRec(); removeOverlay(); if (assistOnly) stopSelf(); else restartWake(600); } });
        }
        @JavascriptInterface public void net(final String id, final String url, final String json, final boolean bin) {
            new Thread(new Runnable() { public void run() {
                String[] r = httpPost(url, json, bin);
                js("window.onNet&&onNet(" + JSONObject.quote(id) + "," + (r[0] != null) + "," + JSONObject.quote(r[0] == null ? "" : r[0]) + "," + JSONObject.quote(r[1]) + ")");
            } }).start();
        }
        @JavascriptInterface public String act(final String type, final String a, final String b) {
            try {
                Intent i = null;
                if (type.equals("close")) {
                    String pk = null; String w = a.toLowerCase().trim();
                    if (w.length() == 0) pk = lastPkg;
                    else {
                        Intent q = new Intent(Intent.ACTION_MAIN); q.addCategory(Intent.CATEGORY_LAUNCHER);
                        ResolveInfo best = null;
                        for (ResolveInfo r : getPackageManager().queryIntentActivities(q, 0)) {
                            if (protectedPkg(r.activityInfo.packageName)) continue;
                            String lb = String.valueOf(r.loadLabel(getPackageManager())).toLowerCase();
                            if (lb.equals(w)) { best = r; break; }
                            if (best == null && w.length() >= 3 && lb.contains(w)) best = r;
                        }
                        if (best != null) pk = best.activityInfo.packageName;
                    }
                    if (pk != null && protectedPkg(pk)) return "यह ऐप बंद नहीं कर सकता";
                    if (pk == null) return "कौन सा ऐप बंद करूँ, नाम बताइए";
                    final String kp = pk;
                    Intent hm = new Intent(Intent.ACTION_MAIN); hm.addCategory(Intent.CATEGORY_HOME); hm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(hm);
                    h.postDelayed(new Runnable() { public void run() { try { ((android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE)).killBackgroundProcesses(kp); } catch (Exception e) { } } }, 900);
                    return "ok";
                }
                if (type.equals("open")) {
                    Intent q = new Intent(Intent.ACTION_MAIN); q.addCategory(Intent.CATEGORY_LAUNCHER);
                    List<ResolveInfo> L = getPackageManager().queryIntentActivities(q, 0);
                    String w = a.toLowerCase().trim(); ResolveInfo best = null;
                    for (ResolveInfo r : L) { String lb = String.valueOf(r.loadLabel(getPackageManager())).toLowerCase(); if (lb.equals(w)) { best = r; break; } if (best == null && lb.contains(w)) best = r; }
                    if (best == null) return "ऐप नहीं मिला: " + a;
                    lastPkg = best.activityInfo.packageName;
                    i = getPackageManager().getLaunchIntentForPackage(best.activityInfo.packageName);
                    if (i == null) return "ऐप नहीं खुल सका";
                } else if (type.equals("call")) { i = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + a));
                } else if (type.equals("sms")) { i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + a)); i.putExtra("sms_body", b);
                } else if (type.equals("wa")) { i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + a + "?text=" + Uri.encode(b)));
                } else if (type.equals("web")) { i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a)));
                } else if (type.equals("yt")) { i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(a)));
                } else if (type.equals("map")) { i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(a)));
                } else if (type.equals("alarm")) { i = new Intent(AlarmClock.ACTION_SET_ALARM); i.putExtra(AlarmClock.EXTRA_HOUR, Integer.parseInt(a)); i.putExtra(AlarmClock.EXTRA_MINUTES, Integer.parseInt(b));
                } else if (type.equals("settings")) { i = new Intent(a.equals("wifi") ? Settings.ACTION_WIFI_SETTINGS : a.equals("bt") ? Settings.ACTION_BLUETOOTH_SETTINGS : Settings.ACTION_SETTINGS);
                } else if (type.equals("camera")) { i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                } else if (type.equals("torch")) {
                    CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
                    cm.setTorchMode(cm.getCameraIdList()[0], a.equals("on")); return "ok";
                } else if (type.equals("vol")) {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, a.equals("up") ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return "ok";
                } else return "यह काम अभी नहीं आता";
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                return "ok";
            } catch (Exception e) { return "नहीं हो सका: " + e.getClass().getSimpleName(); }
        }
    }

    @Override
    public void onDestroy() {
        running = false;
        vadOn = false;
        mode = NONE;
        h.removeCallbacksAndMessages(null);
        removeOverlay();
        destroyRec();
        unmute();
        try { if (tts != null) tts.shutdown(); } catch (Exception e) { }
        super.onDestroy();
    }
}
