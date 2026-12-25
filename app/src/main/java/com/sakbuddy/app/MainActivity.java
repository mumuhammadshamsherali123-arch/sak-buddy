package com.sakbuddy.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private WebView pv;
    private TextView st;

    private Button btn(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setOnClickListener(l);
        return b;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF0D1822);
        pv = new WebView(this);
        WebSettings s = pv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        pv.setBackgroundColor(0);
        pv.loadUrl("file:///android_asset/www/avatar.html");
        root.addView(pv, new LinearLayout.LayoutParams(-1, 0, 1f));
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(20, 8, 20, 16);
        sv.addView(col);
        st = new TextView(this);
        st.setTextColor(0xFFFFFFFF);
        st.setTextSize(14);
        st.setPadding(4, 4, 4, 8);
        col.addView(st);
        col.addView(btn("1) अनुमतियाँ दो (माइक, सूचना, दूसरे ऐप पर दिखना)", new View.OnClickListener() { public void onClick(View v) { perms(); } }));
        col.addView(btn("2) बैटरी की पाबंदी हटाओ (ज़रूरी, वरना बंद हो जाएगा)", new View.OnClickListener() { public void onClick(View v) { battery(); } }));
        col.addView(btn("3) चालू करो — 'अदनान' बोलने पर आएगा", new View.OnClickListener() { public void onClick(View v) { startSvc(null); } }));
        col.addView(btn("★ बिना बैटरी खर्च: मुझे डिफ़ॉल्ट असिस्टेंट बनाओ (पावर बटन दबाकर बुलाओ)", new View.OnClickListener() { public void onClick(View v) { try { startActivity(new Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)); } catch (Exception e) { startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS)); } } }));
        col.addView(btn("अभी बुलाकर देखो (टेस्ट)", new View.OnClickListener() { public void onClick(View v) { startSvc("SHOW"); } }));
        col.addView(btn("बंद करो", new View.OnClickListener() { public void onClick(View v) { stopService(new Intent(MainActivity.this, BuddyService.class)); refresh(); } }));
        root.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        setContentView(root);
    }

    private boolean micOk() { return checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED; }
    private boolean drawOk() { return Settings.canDrawOverlays(this); }

    private void refresh() {
        st.setText("माइक: " + (micOk() ? "✅" : "❌") + "   दूसरे ऐप पर दिखना: " + (drawOk() ? "✅" : "❌") + "   सेवा: " + (BuddyService.running ? "चालू ✅" : "बंद"));
    }

    @Override
    protected void onResume() { super.onResume(); refresh(); }

    private void perms() {
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}, 1);
        else requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (!drawOk()) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()))); } catch (Exception e) { }
        }
        refresh();
    }

    private void battery() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm.isIgnoringBatteryOptimizations(getPackageName())) { Toast.makeText(this, "पाबंदी पहले ही हटी हुई है ✅", Toast.LENGTH_SHORT).show(); return; }
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) { Toast.makeText(this, "सेटिंग नहीं खुली", Toast.LENGTH_SHORT).show(); }
    }

    private void startSvc(String action) {
        if (!micOk()) { Toast.makeText(this, "पहले 1) अनुमतियाँ दो", Toast.LENGTH_LONG).show(); return; }
        if (!drawOk()) { Toast.makeText(this, "'दूसरे ऐप पर दिखना' की अनुमति चाहिए", Toast.LENGTH_LONG).show(); perms(); return; }
        Intent i = new Intent(this, BuddyService.class);
        if (action != null) i.setAction(action);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        refresh();
        if (action == null) Toast.makeText(this, "चालू! अब 'अदनान' बोलिए। ऐप बंद कर सकते हैं।", Toast.LENGTH_LONG).show();
    }
}
