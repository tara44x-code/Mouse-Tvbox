package com.tara.mousetvbox;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 41;
    private static final int[] NEON_COLORS = {
            0xFF00E5FF, 0xFFFF00E5, 0xFF39FF14, 0xFFFFE600, 0xFFFF6A00,
            0xFFFF1744, 0xFFB026FF, 0xFF2979FF, 0xFFFFFFFF
    };

    private SharedPreferences sp;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean learning;
    private float density;

    private TextView tvUpdateStatus;
    private boolean updateDialogShown;
    private TextView tvServiceStatus, tvMouseStatus, tvModeHint, tvToggleKey, tvSpeed, tvSize, tvOpacity;
    private ImageView ivPreview;
    private Button btnModeAuto, btnModeMouse, btnModeRemote, btnLearnKey;
    private LinearLayout cursorRow, colorRow;
    private final List<View> cursorTiles = new ArrayList<>();
    private final List<View> colorSwatches = new ArrayList<>();
    private final List<Button> hideButtons = new ArrayList<>();
    private final List<Button> speedButtons = new ArrayList<>();

    private final Runnable statusPoll = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            h.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        sp = Prefs.get(this);
        density = getResources().getDisplayMetrics().density;

        tvServiceStatus = findViewById(R.id.tvServiceStatus);
        tvMouseStatus = findViewById(R.id.tvMouseStatus);
        tvModeHint = findViewById(R.id.tvModeHint);
        tvToggleKey = findViewById(R.id.tvToggleKey);
        tvSpeed = findViewById(R.id.tvSpeed);
        tvSize = findViewById(R.id.tvSize);
        tvOpacity = findViewById(R.id.tvOpacity);
        ivPreview = findViewById(R.id.ivPreview);
        btnModeAuto = findViewById(R.id.btnModeAuto);
        btnModeMouse = findViewById(R.id.btnModeMouse);
        btnModeRemote = findViewById(R.id.btnModeRemote);
        btnLearnKey = findViewById(R.id.btnLearnKey);
        cursorRow = findViewById(R.id.cursorRow);
        colorRow = findViewById(R.id.colorRow);

        bindSwitch(R.id.swEnabled, Prefs.K_ENABLED, Prefs.enabled(sp));
        bindSwitch(R.id.swGlow, Prefs.K_GLOW, Prefs.glow(sp));
        bindSwitch(R.id.swClickFx, Prefs.K_CLICK_FX, Prefs.clickFx(sp));
        bindSwitch(R.id.swAccel, Prefs.K_ACCEL, Prefs.accel(sp));
        bindSwitch(R.id.swHotspot, Prefs.K_HOTSPOT_CENTER, Prefs.hotspotCenter(sp));
        bindSwitch(R.id.swNative, Prefs.K_NATIVE, Prefs.nativePointer(sp));
        bindSwitch(R.id.swDoubleClick, Prefs.K_DOUBLE_CLICK, Prefs.doubleClick(sp));
        bindSwitch(R.id.swAutoUpdate, Updater.K_AUTO, Updater.autoEnabled(sp));
        tvUpdateStatus = findViewById(R.id.tvUpdateStatus);
        tvUpdateStatus.setText("الإصدار الحالي: " + Updater.currentName(this));
        findViewById(R.id.btnCheckUpdate).setOnClickListener(v -> checkUpdate(true));

        bindSeek(R.id.sbSize, Prefs.K_SIZE, Prefs.SIZE_MIN, Prefs.sizeDp(sp));
        bindSeek(R.id.sbOpacity, Prefs.K_OPACITY, Prefs.OPACITY_MIN, Prefs.opacity(sp));
        bindSeek(R.id.sbSpeed, Prefs.K_SPEED, Prefs.SPEED_MIN, Prefs.speed(sp));

        findViewById(R.id.btnEnableService).setOnClickListener(v -> openAccessibility());
        findViewById(R.id.btnAdb).setOnClickListener(v -> showAdbDialog(false));
        findViewById(R.id.btnGallery).setOnClickListener(v -> pickImage());
        findViewById(R.id.btnUrl).setOnClickListener(v -> askUrl());
        findViewById(R.id.btnGithub).setOnClickListener(v -> openGithub());
        TextView tvVersion = findViewById(R.id.tvVersion);
        try {
            tvVersion.setText("Mouse Tvbox — الإصدار "
                    + getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Exception ignored) { }

        btnModeAuto.setOnClickListener(v -> setMode(Prefs.MODE_AUTO));
        btnModeMouse.setOnClickListener(v -> setMode(Prefs.MODE_MOUSE));
        btnModeRemote.setOnClickListener(v -> setMode(Prefs.MODE_REMOTE));

        btnLearnKey.setOnClickListener(v -> {
            learning = true;
            btnLearnKey.setText("اضغط الزر بالريموت…");
        });
        btnLearnKey.setOnLongClickListener(v -> {
            sp.edit().putInt(Prefs.K_TOGGLE_KEY, KeyEvent.KEYCODE_MENU).apply();
            toast("رجع الزر الافتراضي: MENU");
            refreshTexts();
            return true;
        });

        buildCursorRow();
        buildColorRow();
        buildHideRow();
        buildClickSpeedRow();
        refreshAll();

        if (getIntent() != null && getIntent().getBooleanExtra(Updater.EXTRA_SHOW_UPDATE, false)) {
            checkUpdate(true);
        } else if (Updater.autoEnabled(sp)) {
            checkUpdate(false);   // quiet check every time the app opens
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null && intent.getBooleanExtra(Updater.EXTRA_SHOW_UPDATE, false)) checkUpdate(true);
    }

    // ------------------------------------------------------------------ self update

    private void checkUpdate(final boolean userAsked) {
        if (userAsked) tvUpdateStatus.setText("جاري الفحص…");
        new Thread(() -> {
            Updater.Info info;
            try {
                info = Updater.fetchLatest();
                Updater.markChecked(sp);
            } catch (Exception e) {
                info = null;
            }
            final Updater.Info result = info;
            runOnUiThread(() -> onUpdateChecked(result, userAsked));
        }).start();
    }

    private void onUpdateChecked(Updater.Info info, boolean userAsked) {
        if (isFinishing()) return;
        String cur = "الإصدار الحالي: " + Updater.currentName(this);
        if (info == null) {
            tvUpdateStatus.setText(cur);
            if (userAsked) toast("ما كدرت أوصل لـ GitHub — تأكد من الإنترنت");
            return;
        }
        if (!Updater.isNewer(this, info)) {
            tvUpdateStatus.setText(cur + "  ✓ آخر إصدار");
            if (userAsked) toast("عندك آخر إصدار ✓");
            return;
        }
        tvUpdateStatus.setText(cur + "\nيتوفر إصدار جديد: " + info.name);
        if (updateDialogShown && !userAsked) return;
        updateDialogShown = true;
        String notes = info.notes == null || info.notes.isEmpty() ? "" : "\n\n" + info.notes;
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("تحديث جديد: " + info.name)
                .setMessage("عندك " + Updater.currentName(this) + notes)
                .setPositiveButton("تحديث الآن", (d, w) -> downloadAndInstall(info))
                .setNegativeButton("لاحقاً", null)
                .show();
    }

    @SuppressWarnings("deprecation")
    private void downloadAndInstall(final Updater.Info info) {
        final android.app.ProgressDialog pd = new android.app.ProgressDialog(this,
                android.R.style.Theme_Material_Dialog_Alert);
        pd.setTitle("جاري تنزيل التحديث");
        pd.setProgressStyle(android.app.ProgressDialog.STYLE_HORIZONTAL);
        pd.setMax(100);
        pd.setCancelable(false);
        pd.show();
        new Thread(() -> {
            boolean ok;
            try {
                Updater.download(this, info.apkUrl, pct -> runOnUiThread(() -> pd.setProgress(pct)));
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            final boolean done = ok;
            runOnUiThread(() -> {
                try { pd.dismiss(); } catch (RuntimeException ignored) { }
                if (isFinishing()) return;
                if (!done) {
                    new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                            .setTitle("ما كمل التنزيل")
                            .setMessage("تكدر تعيد المحاولة، أو تنزّله من صفحة الإصدارات:\n" + Updater.RELEASES_PAGE)
                            .setPositiveButton("إعادة", (d, w) -> downloadAndInstall(info))
                            .setNegativeButton("إغلاق", null)
                            .show();
                    return;
                }
                if (!Updater.install(this)) {
                    toast("فعّل (السماح بتنصيب التطبيقات) لـ Mouse Tvbox وارجع اضغط تحديث");
                }
            });
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        h.removeCallbacks(statusPoll);
        h.post(statusPoll);
        refreshAll();
    }

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(statusPoll);
    }

    // ------------------------------------------------------------------ binding

    private void bindSwitch(int id, String key, boolean value) {
        Switch s = findViewById(id);
        s.setChecked(value);
        s.setOnCheckedChangeListener((CompoundButton b, boolean on) -> {
            sp.edit().putBoolean(key, on).apply();
            refreshAll();
        });
    }

    private void bindSeek(int id, String key, int min, int value) {
        SeekBar sb = findViewById(id);
        sb.setProgress(value - min);
        sb.setKeyProgressIncrement(1);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                sp.edit().putInt(key, progress + min).apply();
                refreshTexts();
                refreshPreview();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) { }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) { }
        });
    }

    private void setMode(String mode) {
        sp.edit().putString(Prefs.K_MODE, mode).apply();
        refreshAll();
    }

    // ------------------------------------------------------------------ cursor tiles

    private int dp(float v) { return Math.round(v * density); }

    private void buildCursorRow() {
        cursorRow.removeAllViews();
        cursorTiles.clear();
        for (int i = 0; i < CursorRenderer.IDS.length; i++) {
            final String id = CursorRenderer.IDS[i];
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.VERTICAL);
            tile.setGravity(Gravity.CENTER);
            tile.setBackgroundResource(R.drawable.bg_tile);
            tile.setFocusable(true);
            tile.setClickable(true);
            tile.setPadding(dp(10), dp(10), dp(10), dp(8));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(96), dp(104));
            tlp.setMarginEnd(dp(10));
            tile.setLayoutParams(tlp);

            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            tile.addView(iv, new LinearLayout.LayoutParams(dp(56), dp(56)));

            TextView tv = new TextView(this);
            tv.setText(CursorRenderer.NAMES[i]);
            tv.setTextColor(0xFFE6E9FF);
            tv.setTextSize(12);
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            tile.addView(tv, lp);

            tile.setTag(id);
            tile.setOnClickListener(v -> {
                if ("custom".equals(id) && !CustomCursor.exists(this)) {
                    toast("اختار صورة من الجهاز أو من رابط أول");
                    return;
                }
                sp.edit().putString(Prefs.K_CURSOR, id).apply();
                refreshAll();
            });
            cursorRow.addView(tile);
            cursorTiles.add(tile);
        }
    }

    private void refreshTileIcons() {
        int color = Prefs.color(sp);
        for (View tile : cursorTiles) {
            String id = (String) tile.getTag();
            ImageView iv = (ImageView) ((LinearLayout) tile).getChildAt(0);
            CursorRenderer.Result r = CursorRenderer.render(this, id, dp(30), color, Prefs.glow(sp), Prefs.hotspotCenter(sp));
            iv.setImageBitmap(r.bitmap);
            tile.setSelected(id.equals(Prefs.cursor(sp)));
        }
    }

    // ------------------------------------------------------------------ colors

    private GradientDrawable swatch(int color, int strokeColor, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private void buildColorRow() {
        colorRow.removeAllViews();
        colorSwatches.clear();
        for (final int c : NEON_COLORS) {
            View v = new View(this);
            StateListDrawable sl = new StateListDrawable();
            sl.addState(new int[]{android.R.attr.state_focused}, swatch(c, Color.WHITE, 4));
            sl.addState(new int[]{android.R.attr.state_selected}, swatch(c, 0xFFFF00E5, 4));
            sl.addState(new int[]{}, swatch(c, 0x55000000, 2));
            v.setBackground(sl);
            v.setFocusable(true);
            v.setClickable(true);
            v.setTag(c);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(38));
            lp.setMarginEnd(dp(12));
            v.setLayoutParams(lp);
            v.setOnFocusChangeListener((view, has) -> {
                view.animate().scaleX(has ? 1.2f : 1f).scaleY(has ? 1.2f : 1f).setDuration(120).start();
            });
            v.setOnClickListener(view -> {
                sp.edit().putInt(Prefs.K_COLOR, c).apply();
                refreshAll();
            });
            colorRow.addView(v);
            colorSwatches.add(v);
        }
    }

    // ------------------------------------------------------------------ auto hide

    private void buildHideRow() {
        LinearLayout row = findViewById(R.id.hideRow);
        row.removeAllViews();
        hideButtons.clear();
        for (int i = 0; i < Prefs.HIDE_CHOICES.length; i++) {
            final int secs = Prefs.HIDE_CHOICES[i];
            Button b = new Button(this, null, 0, R.style.NeonButton);
            b.setText(secs == 0 ? "أبداً" : secs + " ثا");
            b.setTag(secs);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(dp(6));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                sp.edit().putInt(Prefs.K_HIDE_SECS, secs).apply();
                refreshAll();
            });
            row.addView(b);
            hideButtons.add(b);
        }
    }

    private void buildClickSpeedRow() {
        LinearLayout row = findViewById(R.id.clickSpeedRow);
        row.removeAllViews();
        speedButtons.clear();
        String[] labels = {"سريع", "عادي", "قوي"};
        int[] values = {Prefs.SPEED_FAST, Prefs.SPEED_NORMAL, Prefs.SPEED_STRONG};
        for (int i = 0; i < labels.length; i++) {
            final int val = values[i];
            Button b = new Button(this, null, 0, R.style.NeonButton);
            b.setText(labels[i]);
            b.setTag(val);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(dp(8));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                sp.edit().putInt(Prefs.K_CLICK_SPEED, val).apply();
                refreshAll();
            });
            row.addView(b);
            speedButtons.add(b);
        }
    }

    // ------------------------------------------------------------------ refresh

    private void refreshAll() {
        refreshStatus();
        refreshTexts();
        refreshPreview();
        refreshTileIcons();
        int color = Prefs.color(sp);
        for (View v : colorSwatches) v.setSelected(((Integer) v.getTag()) == color);
        int hide = Prefs.hideSecs(sp);
        for (Button b : hideButtons) b.setSelected(((Integer) b.getTag()) == hide);
        int speed = Prefs.clickSpeed(sp);
        for (Button b : speedButtons) b.setSelected(((Integer) b.getTag()) == speed);
        String m = Prefs.mode(sp);
        btnModeAuto.setSelected(Prefs.MODE_AUTO.equals(m));
        btnModeMouse.setSelected(Prefs.MODE_MOUSE.equals(m));
        btnModeRemote.setSelected(Prefs.MODE_REMOTE.equals(m));
        if (Prefs.MODE_AUTO.equals(m)) {
            tvModeHint.setText("يكتشف الماوس وحده: إذا ربطت ماوس يشتغل المؤشر الجديد، وإذا ما كو ماوس تكدر تطلع المؤشر بزر الريموت.");
        } else if (Prefs.MODE_MOUSE.equals(m)) {
            tvModeHint.setText("المؤشر يمشي ويا الماوس الحقيقي دائماً.");
        } else {
            tvModeHint.setText("المؤشر يتحرك بأسهم الريموت، وOK للنقر.");
        }
    }

    private void refreshTexts() {
        tvSize.setText("الحجم: " + Prefs.sizeDp(sp) + " dp");
        tvOpacity.setText("الوضوح: " + Prefs.opacity(sp) + "%");
        tvSpeed.setText("سرعة المؤشر بالريموت: " + Prefs.speed(sp));
        int k = Prefs.toggleKey(sp);
        tvToggleKey.setText("زر الإظهار/الإخفاء: " + Prefs.keyName(k));
        if (!learning) btnLearnKey.setText(R.string.btn_learn);
    }

    private void refreshPreview() {
        CursorRenderer.Result r = CursorRenderer.render(this, sp);
        ivPreview.setImageBitmap(r.bitmap);
        ivPreview.setAlpha(Prefs.opacity(sp) / 100f);
    }

    private void refreshStatus() {
        boolean on = isServiceEnabled();
        if (on) {
            tvServiceStatus.setText("✓ الخدمة شغالة");
            tvServiceStatus.setTextColor(0xFF39FF14);
            tvServiceStatus.setShadowLayer(12, 0, 0, 0xFF39FF14);
        } else {
            tvServiceStatus.setText("✗ الخدمة مو مفعّلة — فعّلها حتى يشتغل المؤشر");
            tvServiceStatus.setTextColor(0xFFFF1744);
            tvServiceStatus.setShadowLayer(12, 0, 0, 0xFFFF1744);
        }
        tvMouseStatus.setText(CursorService.detectMouse()
                ? "🖱 تم اكتشاف ماوس متصل"
                : "لا يوجد ماوس متصل حالياً");
    }

    private boolean isServiceEnabled() {
        if (CursorService.instance != null) return true;
        ComponentName me = new ComponentName(this, CursorService.class);
        String list = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (list == null) return false;
        for (String part : list.split(":")) {
            ComponentName cn = ComponentName.unflattenFromString(part);
            if (me.equals(cn)) return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ remote key learning

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (learning && e.getAction() == KeyEvent.ACTION_DOWN) {
            int c = e.getKeyCode();
            if (c == KeyEvent.KEYCODE_BACK) {
                learning = false;
                refreshTexts();
                return true;
            }
            boolean nav = c == KeyEvent.KEYCODE_DPAD_UP || c == KeyEvent.KEYCODE_DPAD_DOWN
                    || c == KeyEvent.KEYCODE_DPAD_LEFT || c == KeyEvent.KEYCODE_DPAD_RIGHT
                    || c == KeyEvent.KEYCODE_DPAD_CENTER || c == KeyEvent.KEYCODE_ENTER
                    || c == KeyEvent.KEYCODE_NUMPAD_ENTER;
            if (nav) {
                toast("اختار زر غير الأسهم و OK");
                return true;
            }
            sp.edit().putInt(Prefs.K_TOGGLE_KEY, c).apply();
            learning = false;
            refreshTexts();
            toast("تم: زر " + Prefs.keyName(c));
            return true;
        }
        if (learning && e.getAction() == KeyEvent.ACTION_UP) return true;
        return super.dispatchKeyEvent(e);
    }

    // ------------------------------------------------------------------ enabling the service

    private void openAccessibility() {
        Intent[] candidates = {
                new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                new Intent().setClassName("com.android.settings",
                        "com.android.settings.Settings$AccessibilitySettingsActivity"),
                new Intent().setClassName("com.android.tv.settings",
                        "com.android.tv.settings.system.AccessibilityActivity"),
        };
        for (Intent i : candidates) {
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (i.resolveActivity(getPackageManager()) == null) continue;
            try {
                startActivity(i);
                toast("دوّر على Mouse Tvbox وفعّله");
                return;
            } catch (RuntimeException ignored) { }
        }
        showAdbDialog(true);
    }

    private String localIp() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return "IP-الجهاز";
    }

    private String adbCommands() {
        String me = new ComponentName(this, CursorService.class).flattenToString();
        String current = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        String value;
        if (current == null || current.trim().isEmpty()) value = me;
        else if (current.contains(me)) value = current;
        else value = current + ":" + me;
        return "adb connect " + localIp() + ":5555\n\n"
                + "adb shell settings put secure enabled_accessibility_services " + value + "\n\n"
                + "adb shell settings put secure accessibility_enabled 1\n\n"
                + "# اختياري: سرعة الماوس الحقيقي من -7 الى 7\n"
                + "adb shell settings put system pointer_speed 3";
    }

    private void showAdbDialog(boolean settingsMissing) {
        final String cmds = adbCommands();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(12), dp(20), dp(4));

        TextView intro = new TextView(this);
        intro.setTextColor(0xFFC9CEEA);
        intro.setTextSize(14);
        intro.setText((settingsMissing ? "صفحة إمكانية الوصول مخفية بجهازك، وهذا طبيعي بالأجهزة التجارية.\n\n" : "")
                + "١. من خيارات المطور فعّل تصحيح ADB (أو ADB عبر الشبكة).\n"
                + "٢. من كمبيوتر أو موبايل عليه ADB نفّذ هاي الأوامر:");
        box.addView(intro);

        TextView code = new TextView(this);
        code.setText(cmds);
        code.setTypeface(Typeface.MONOSPACE);
        code.setTextColor(0xFF00E5FF);
        code.setTextSize(12);
        code.setTextIsSelectable(true);
        code.setTextDirection(View.TEXT_DIRECTION_LTR);
        code.setBackgroundResource(R.drawable.bg_preview);
        code.setPadding(dp(12), dp(12), dp(12), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        box.addView(code, lp);

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("تفعيل الخدمة عن طريق ADB")
                .setView(box)
                .setPositiveButton("نسخ الأوامر", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("adb", cmds));
                        toast("انتسخت");
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    // ------------------------------------------------------------------ custom images

    private void pickImage() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("*/*");
        i.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(i, "اختار صورة المؤشر"), REQ_PICK);
        } catch (ActivityNotFoundException e) {
            toast("ما كو تطبيق ملفات بالجهاز — استخدم (من رابط)");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        toast("جاري تحميل الصورة…");
        new Thread(() -> {
            ImageImporter.Outcome o;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                o = in != null ? ImageImporter.importStream(this, in) : null;
            } catch (Exception e) {
                o = null;
            }
            final ImageImporter.Outcome done = o;
            runOnUiThread(() -> onImported(done));
        }).start();
    }

    private void askUrl() {
        final EditText et = new EditText(this);
        et.setHint("https://example.com/cursor.ani");
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        et.setTextDirection(View.TEXT_DIRECTION_LTR);
        et.setSingleLine(true);
        LinearLayout box = new LinearLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(et, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("رابط المؤشر")
                .setMessage("حط رابط تحميل مباشر لملف CUR أو ANI أو PNG أو ZIP")
                .setView(box)
                .setPositiveButton("تحميل", (d, w) -> downloadUrl(et.getText().toString()))
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void downloadUrl(final String link) {
        if (link.trim().isEmpty()) return;
        toast("جاري التحميل…");
        new Thread(() -> {
            final ImageImporter.Outcome done = ImageImporter.importUrl(this, link);
            runOnUiThread(() -> onImported(done));
        }).start();
    }

    private void onImported(ImageImporter.Outcome o) {
        if (isFinishing()) return;
        if (o == null) {
            toast("ما كدرت أقرا الملف");
            return;
        }
        if (o.names != null) {
            chooseFromPack(o);
            return;
        }
        if (!o.ok) {
            toast(o.error != null ? o.error : "ما كدرت أقرا الملف");
            return;
        }
        sp.edit()
                .putString(Prefs.K_CURSOR, "custom")
                .putLong(Prefs.K_CUSTOM_VER, System.currentTimeMillis())
                .apply();
        toast(o.animated ? "تم تعيين المؤشر المتحرك ✓" : "تم تعيين المؤشر الجديد ✓");
        refreshAll();
    }

    /** A ZIP pack with many cursors: let the user pick one. */
    private void chooseFromPack(final ImageImporter.Outcome pack) {
        final String[] items = pack.names.toArray(new String[0]);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("الحزمة بيها " + items.length + " مؤشر — اختار واحد")
                .setItems(items, (d, which) -> {
                    final byte[] data = pack.datas.get(which);
                    new Thread(() -> {
                        final ImageImporter.Outcome done = ImageImporter.importBytes(this, data);
                        runOnUiThread(() -> onImported(done));
                    }).start();
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void openGithub() {
        String url = getString(R.string.github_url);
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("github", url));
            toast("ما كو متصفح — انتسخ الرابط: " + url);
        }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
