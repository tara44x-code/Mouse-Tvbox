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
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Environment;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeMap;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MainActivity extends Activity {

    private static final int REQ_PICK = 41;
    private static final int REQ_BACKUP_SAVE = 51, REQ_BACKUP_OPEN = 52, REQ_STORAGE = 53;
    private static final int DIALOG = android.R.style.Theme_Material_Dialog_Alert;
    private int pendingLegacy;
    private final List<Button> trailButtons = new ArrayList<>();
    private final List<Button> themeButtons = new ArrayList<>();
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
    private PreviewView previewView;
    private AboutVideoView aboutVideo;
    private String previewFxKey = "";
    private int previewFxGen;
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
        previewView = findViewById(R.id.previewView);
        aboutVideo = findViewById(R.id.aboutVideo);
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
        buildChoiceRow(R.id.trailRow, new String[]{"بدون", "قصير", "متوسط", "طويل"},
                new int[]{0, 1, 2, 3}, Prefs.K_TRAIL, trailButtons, false);
        buildChoiceRow(R.id.themeRow, Theme.NAMES, new int[]{0, 1, 2, 3, 4},
                Theme.K_THEME, themeButtons, true);

        bindSeek(R.id.sbScrollSpeed, Prefs.K_SCROLL_SPEED, 1, Prefs.scrollSpeed(sp));
        bindSwitch(R.id.swScrollReverse, Prefs.K_SCROLL_REVERSE, Prefs.scrollReverse(sp));
        bindSwitch(R.id.swScrollSmooth, Prefs.K_SCROLL_SMOOTH, Prefs.scrollSmooth(sp));
        findViewById(R.id.btnOpenGallery).setOnClickListener(v -> showGallery());
        bindSwitch(R.id.swFxTrail, EffectPacks.K_TRAIL, EffectPacks.trailOn(sp));
        bindSwitch(R.id.swFxClick, EffectPacks.K_CLICK, EffectPacks.clickOn(sp));
        bindSwitch(R.id.swFxIdle, EffectPacks.K_IDLE, EffectPacks.idleOn(sp));
        bindSeek(R.id.sbFxScale, EffectPacks.K_SCALE, 50, EffectPacks.scale(sp));
        findViewById(R.id.btnHideApps).setOnClickListener(v -> chooseHideApps());
        findViewById(R.id.btnBackupSave).setOnClickListener(v -> saveBackup());
        findViewById(R.id.btnBackupRestore).setOnClickListener(v -> restoreBackup());

        // colour theme for the whole screen
        View root = findViewById(R.id.scroll);
        root.setBackground(Theme.background(sp));
        Theme.apply(this, sp, root);
        for (int i = 0; i < themeButtons.size(); i++) themeButtons.get(i).setTextColor(Theme.primaryOf(i));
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
        if (aboutVideo != null) aboutVideo.resume();
        refreshAll();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (aboutVideo != null) aboutVideo.pause();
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
            tile.setBackground(Theme.tile(this, sp));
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

    /** A row of buttons where exactly one is chosen (saved as an int setting). */
    private void buildChoiceRow(int rowId, String[] labels, int[] values, final String key,
                                List<Button> into, final boolean recreateOnPick) {
        LinearLayout row = findViewById(rowId);
        row.removeAllViews();
        into.clear();
        for (int i = 0; i < labels.length; i++) {
            final int val = values[i];
            Button b = new Button(this, null, 0, R.style.NeonButton);
            b.setText(labels[i]);
            b.setTag(val);
            b.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            if (i > 0) lp.setMarginStart(dp(6));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                if (sp.getInt(key, 0) == val) return;
                sp.edit().putInt(key, val).apply();
                if (recreateOnPick) recreate(); else refreshAll();
            });
            row.addView(b);
            into.add(b);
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
        int trail = Prefs.trail(sp);
        for (Button b : trailButtons) b.setSelected(((Integer) b.getTag()) == trail);
        int theme = Theme.index(sp);
        for (Button b : themeButtons) b.setSelected(((Integer) b.getTag()) == theme);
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
        TextView tvFxScale = findViewById(R.id.tvFxScale);
        tvFxScale.setText("حجم التأثيرات: " + EffectPacks.scale(sp) + "%");
        TextView tvScroll = findViewById(R.id.tvScrollSpeed);
        tvScroll.setText("سرعة التمرير: " + Prefs.scrollSpeed(sp) + (Prefs.scrollSpeed(sp) == 5 ? " (عادي)" : ""));
        int k = Prefs.toggleKey(sp);
        tvToggleKey.setText("زر الإظهار/الإخفاء: " + Prefs.keyName(k));
        if (!learning) btnLearnKey.setText(R.string.btn_learn);
    }

    private void refreshPreview() {
        CursorRenderer.Result r = CursorRenderer.render(this, sp);
        int alpha = Math.max(0, Math.min(255, Math.round(Prefs.opacity(sp) * 2.55f)));
        previewView.setCursor(r, alpha);
        previewView.setNeon(Prefs.color(sp), Prefs.TRAIL_MS[Prefs.trail(sp)], Prefs.clickFx(sp));
        refreshPreviewEffects();
    }

    /** Loads the chosen effects pack into the preview (only when the choice changed). */
    private void refreshPreviewEffects() {
        final String id = EffectPacks.active(sp);
        final boolean trail = EffectPacks.trailOn(sp), click = EffectPacks.clickOn(sp), idle = EffectPacks.idleOn(sp);
        final float user = EffectPacks.scale(sp) / 100f;
        long stamp = id.isEmpty() ? 0 : new File(EffectPacks.dir(this, id), "pack.json").lastModified();
        String key = id + "|" + stamp + "|" + trail + click + idle + "|" + user;
        if (key.equals(previewFxKey)) return;
        previewFxKey = key;
        final int gen = ++previewFxGen;
        if (id.isEmpty()) {
            previewView.setEffects(null, null, false, false, false, 1f);
            return;
        }
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        final float k = Math.min(dm.widthPixels, dm.heightPixels) / 1080f;
        final File dir = EffectPacks.dir(this, id);
        new Thread(() -> {
            EffectPack p = EffectPacks.load(dir);
            EffectPacks.Frames f = null;
            try {
                if (p != null) f = EffectPacks.loadFrames(dir, p, k, user);
            } catch (OutOfMemoryError e) {
                f = null;
            }
            final EffectPack pack = p;
            final EffectPacks.Frames frames = f;
            runOnUiThread(() -> {
                if (gen == previewFxGen && !isFinishing()) previewView.setEffects(pack, frames, trail, click, idle, k);
            });
        }).start();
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
        if ((requestCode == REQ_BACKUP_SAVE || requestCode == REQ_BACKUP_OPEN)
                && resultCode == RESULT_OK && data != null && data.getData() != null) {
            final Uri u = data.getData();
            if (requestCode == REQ_BACKUP_SAVE) {
                new Thread(() -> {
                    boolean ok;
                    try (OutputStream os = getContentResolver().openOutputStream(u)) {
                        if (os == null) throw new java.io.IOException();
                        Backup.write(this, os);
                        ok = true;
                    } catch (Exception e) {
                        ok = false;
                    }
                    final boolean done = ok;
                    runOnUiThread(() -> toast(done ? "انحفظت النسخة ✓" : "ما كدرت أحفظ النسخة"));
                }).start();
            } else {
                new Thread(() -> {
                    boolean ok;
                    try (InputStream in = getContentResolver().openInputStream(u)) {
                        ok = in != null && Backup.read(this, in);
                    } catch (Exception e) {
                        ok = false;
                    }
                    final boolean done = ok;
                    runOnUiThread(() -> onRestored(done));
                }).start();
            }
            return;
        }
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        final Uri uri = data.getData();
        toast("جاري تحميل الصورة…");
        new Thread(() -> {
            ImageImporter.Outcome o;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                o = in != null ? ImageImporter.importStream(this, in, displayName(uri)) : null;
            } catch (Exception e) {
                o = null;
            }
            final ImageImporter.Outcome done = o;
            runOnUiThread(() -> onImported(done));
        }).start();
    }

    /** The picked file's name (e.g. "Froggy Fly.zip"), or null. */
    private String displayName(Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) return c.getString(0);
        } catch (RuntimeException ignored) { }
        String last = uri.getLastPathSegment();
        return last;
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
        if (o.packName != null) {
            toast("تم تثبيت تأثيرات " + o.packName + " ✓");
            refreshAll();
        }
        if (o.names != null) {
            chooseFromPack(o);
            return;
        }
        if (!o.ok) {
            if (o.packName == null) toast(o.error != null ? o.error : "ما كدرت أقرا الملف");
            return;
        }
        sp.edit()
                .putString(Prefs.K_CURSOR, "custom")
                .putLong(Prefs.K_CUSTOM_VER, System.currentTimeMillis())
                .apply();
        toast(o.animated ? "تم تعيين المؤشر المتحرك ✓" : "تم تعيين المؤشر الجديد ✓");
        refreshAll();
        if (!cursorTiles.isEmpty()) {           // show the "custom" tile, which sits at the end of the row
            final View tile = cursorTiles.get(cursorTiles.size() - 1);
            final View scroller = (View) cursorRow.getParent();
            scroller.post(() -> {
                if (scroller instanceof android.widget.HorizontalScrollView) {
                    ((android.widget.HorizontalScrollView) scroller).smoothScrollTo(tile.getLeft(), 0);
                }
            });
        }
    }

    /** A ZIP pack with many cursors: let the user pick one. */
    private void chooseFromPack(final ImageImporter.Outcome pack) {
        final String[] items = pack.names.toArray(new String[0]);
        new AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("الحزمة بيها " + items.length + " مؤشر — اختار واحد")
                .setItems(items, (d, which) -> {
                    final byte[] data = pack.datas.get(which);
                    new Thread(() -> {
                        final ImageImporter.Outcome done = ImageImporter.importBytes(this, data, items[which]);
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

    // ------------------------------------------------------------------ gallery

    private void showGallery() {
        final AlertDialog loading = new AlertDialog.Builder(this, DIALOG)
                .setTitle("معرض المؤشرات")
                .setMessage("جاري التحميل…")
                .setNegativeButton("إغلاق", null)
                .show();
        new Thread(() -> {
            List<Gallery.Item> online;
            try {
                online = Gallery.fetchIndex();
            } catch (Exception e) {
                online = null;
            }
            final List<Gallery.Item> net = online;
            final List<CursorLibrary.Pack> mine = CursorLibrary.packs(this);
            final List<EffectPacks.Installed> fx = EffectPacks.list(this);
            runOnUiThread(() -> {
                try { loading.dismiss(); } catch (RuntimeException ignored) { }
                if (isFinishing()) return;
                if (mine.isEmpty() && fx.isEmpty() && (net == null || net.isEmpty())) {
                    toast(net == null && !mine.isEmpty() ? "ما كدرت أفتح المعرض — تأكد من الإنترنت"
                            : "ما عندك مؤشرات بعد — أضف ملف من (ملف من الجهاز) أو (من رابط)");
                    return;
                }
                buildGalleryDialog(mine, fx, net == null ? new ArrayList<>() : net, net == null);
            });
        }).start();
    }

    private TextView sectionTitle(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(Theme.primary(sp));
        t.setTextSize(16);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(10), dp(4), dp(4));
        return t;
    }

    private LinearLayout galleryTile(String name, boolean animated, List<ImageView> images) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setFocusable(true);
        tile.setClickable(true);
        tile.setBackground(Theme.tile(this, sp));
        tile.setPadding(dp(8), dp(10), dp(8), dp(8));
        ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        tile.addView(iv, new LinearLayout.LayoutParams(dp(60), dp(60)));
        images.add(iv);
        TextView tv = new TextView(this);
        tv.setText(animated ? name + " ▶" : name);
        tv.setTextColor(0xFFE6E9FF);
        tv.setTextSize(12);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(6);
        tile.addView(tv, llp);
        return tile;
    }

    /** Puts tiles in rows of 4. */
    private void addGrid(LinearLayout col, List<LinearLayout> tiles) {
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % 4 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                col.addView(row);
            }
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(dp(104), dp(112));
            tlp.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(tiles.get(i), tlp);
        }
    }

    private void buildGalleryDialog(final List<CursorLibrary.Pack> mine, final List<EffectPacks.Installed> fx,
                                    final List<Gallery.Item> items, boolean offline) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(4), dp(14), dp(4));
        sv.addView(col);
        final AlertDialog[] holder = new AlertDialog[1];

        // ---- my packs (each ZIP is a folder; single files are in "متفرقة")
        final List<ImageView> myImages = new ArrayList<>();
        final List<File> myCovers = new ArrayList<>();
        if (!mine.isEmpty()) {
            col.addView(sectionTitle("مؤشراتي (" + mine.size() + " حزمة) — اضغط مطوّل لحذف حزمة"));
            List<LinearLayout> tiles = new ArrayList<>();
            for (final CursorLibrary.Pack pk : mine) {
                LinearLayout tile = galleryTile("📁 " + pk.name + " (" + pk.files.size() + ")", false, myImages);
                myCovers.add(pk.files.get(0));
                tile.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    openPackDialog(pk);
                });
                tile.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this, DIALOG)
                            .setTitle("حذف حزمة " + pk.name + "؟")
                            .setMessage("راح تنحذف " + pk.files.size() + " مؤشرات من مؤشراتي")
                            .setPositiveButton("حذف", (d, w) -> {
                                CursorLibrary.deletePack(pk);
                                if (holder[0] != null) holder[0].dismiss();
                                toast("انحذفت");
                                showGallery();
                            })
                            .setNegativeButton("إلغاء", null)
                            .show();
                    return true;
                });
                tiles.add(tile);
            }
            addGrid(col, tiles);
        }

        // ---- my effects packs (choose / none / long press = delete)
        final List<ImageView> fxImages = new ArrayList<>();
        if (!fx.isEmpty()) {
            col.addView(sectionTitle("تأثيراتي (" + fx.size() + ") — اضغط للتفعيل، مطوّل للحذف"));
            List<LinearLayout> tiles = new ArrayList<>();
            String active = EffectPacks.active(sp);
            LinearLayout none = galleryTile("بدون (نيون)", false, new ArrayList<>());
            none.setSelected(active.isEmpty());
            none.setOnClickListener(v -> {
                sp.edit().putString(EffectPacks.K_PACK, "").apply();
                if (holder[0] != null) holder[0].dismiss();
                toast("رجعت تأثيرات النيون");
                refreshAll();
            });
            tiles.add(none);
            for (final EffectPacks.Installed in : fx) {
                LinearLayout tile = galleryTile("✨ " + in.name, false, fxImages);
                tile.setSelected(in.id.equals(active));
                tile.setOnClickListener(v -> {
                    sp.edit().putString(EffectPacks.K_PACK, in.id).apply();
                    if (holder[0] != null) holder[0].dismiss();
                    toast("تفعّلت تأثيرات " + in.name + " ✓");
                    refreshAll();
                });
                tile.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this, DIALOG)
                            .setTitle("حذف تأثيرات " + in.name + "؟")
                            .setPositiveButton("حذف", (d, w) -> {
                                if (in.id.equals(EffectPacks.active(sp))) sp.edit().putString(EffectPacks.K_PACK, "").apply();
                                EffectPacks.delete(this, in.id);
                                if (holder[0] != null) holder[0].dismiss();
                                toast("انحذفت");
                                refreshAll();
                                showGallery();
                            })
                            .setNegativeButton("إلغاء", null)
                            .show();
                    return true;
                });
                tiles.add(tile);
            }
            addGrid(col, tiles);
        }

        // ---- online gallery
        final List<ImageView> netImages = new ArrayList<>();
        if (!items.isEmpty()) {
            col.addView(sectionTitle("من الإنترنت (" + items.size() + ")"));
            List<LinearLayout> tiles = new ArrayList<>();
            for (final Gallery.Item it : items) {
                LinearLayout tile = galleryTile(it.name, it.animated, netImages);
                tile.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    toast("جاري تنزيل " + it.name + "…");
                    new Thread(() -> {
                        final ImageImporter.Outcome o = ImageImporter.importUrl(this, Gallery.fileUrl(it));
                        runOnUiThread(() -> onImported(o));
                    }).start();
                });
                tiles.add(tile);
            }
            addGrid(col, tiles);
        } else if (offline) {
            TextView t = sectionTitle("المعرض اللي على الإنترنت ما انفتح — تأكد من الاتصال");
            t.setTextColor(0xFF9AA3C7);
            t.setTypeface(Typeface.DEFAULT);
            col.addView(t);
        }

        holder[0] = new AlertDialog.Builder(this, DIALOG)
                .setTitle("معرض المؤشرات")
                .setView(sv)
                .setNegativeButton("إغلاق", null)
                .show();

        new Thread(() -> {
            for (int i = 0; i < fx.size(); i++) {
                final Bitmap b = EffectPacks.cover(EffectPacks.dir(this, fx.get(i).id));
                final ImageView iv = fxImages.get(i);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }
            for (int i = 0; i < myCovers.size(); i++) {
                final Bitmap b = CursorLibrary.preview(myCovers.get(i));
                final ImageView iv = myImages.get(i);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }
            for (int i = 0; i < items.size(); i++) {
                final Bitmap b = Gallery.fetchPreview(items.get(i));
                final ImageView iv = netImages.get(i);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }
        }).start();
    }

    /** The cursors inside one pack folder. */
    private void openPackDialog(final CursorLibrary.Pack pk) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(4), dp(14), dp(4));
        sv.addView(col);
        final AlertDialog[] holder = new AlertDialog[1];
        final List<ImageView> images = new ArrayList<>();
        List<LinearLayout> tiles = new ArrayList<>();
        for (final File f : pk.files) {
            LinearLayout tile = galleryTile(CursorLibrary.displayName(f), CursorLibrary.isAnimated(f), images);
            tile.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                new Thread(() -> {
                    ImageImporter.Outcome o;
                    try {
                        o = ImageImporter.importBytes(this, CursorLibrary.read(f), f.getName());
                    } catch (Exception e) {
                        o = null;
                    }
                    final ImageImporter.Outcome done = o;
                    runOnUiThread(() -> onImported(done));
                }).start();
            });
            tile.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this, DIALOG)
                        .setTitle("حذف " + CursorLibrary.displayName(f) + "؟")
                        .setPositiveButton("حذف", (d, w) -> {
                            //noinspection ResultOfMethodCallIgnored
                            f.delete();
                            if (holder[0] != null) holder[0].dismiss();
                            toast("انحذف");
                            showGallery();
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
                return true;
            });
            tiles.add(tile);
        }
        addGrid(col, tiles);
        holder[0] = new AlertDialog.Builder(this, DIALOG)
                .setTitle("📁 " + pk.name + " (" + pk.files.size() + ")")
                .setView(sv)
                .setPositiveButton("رجوع للمعرض", (d, w) -> showGallery())
                .setNegativeButton("إغلاق", null)
                .show();
        new Thread(() -> {
            for (int i = 0; i < pk.files.size(); i++) {
                final Bitmap b = CursorLibrary.preview(pk.files.get(i));
                final ImageView iv = images.get(i);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }
        }).start();
    }

    // ------------------------------------------------------------------ effects packs

    private void showFxGallery() {
        final AlertDialog loading = new AlertDialog.Builder(this, DIALOG)
                .setTitle("معرض التأثيرات")
                .setMessage("جاري التحميل…")
                .setNegativeButton("إغلاق", null)
                .show();
        new Thread(() -> {
            List<Gallery.Item> items;
            try {
                items = Gallery.fetchEffectsIndex();
            } catch (Exception e) {
                items = null;
            }
            final List<Gallery.Item> res = items;
            runOnUiThread(() -> {
                try { loading.dismiss(); } catch (RuntimeException ignored) { }
                if (isFinishing()) return;
                if (res == null) {
                    toast("ما كدرت أفتح معرض التأثيرات — تأكد من الإنترنت");
                    return;
                }
                if (res.isEmpty()) {
                    toast("معرض التأثيرات فارغ حالياً — أضف حزمتك من (ملف من الجهاز) أو (من رابط)");
                    return;
                }
                buildFxGalleryDialog(res);
            });
        }).start();
    }

    private void buildFxGalleryDialog(final List<Gallery.Item> items) {
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(10), dp(14), dp(4));
        sv.addView(col);
        final AlertDialog[] holder = new AlertDialog[1];
        final List<ImageView> images = new ArrayList<>();
        for (final Gallery.Item it : items) {
            LinearLayout tile = new LinearLayout(this);
            tile.setOrientation(LinearLayout.HORIZONTAL);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setFocusable(true);
            tile.setClickable(true);
            tile.setBackground(Theme.tile(this, sp));
            tile.setPadding(dp(12), dp(10), dp(12), dp(10));
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            tile.addView(iv, new LinearLayout.LayoutParams(dp(72), dp(72)));
            images.add(iv);
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(14), 0, dp(6), 0);
            TextView name = new TextView(this);
            name.setText(it.name);
            name.setTextColor(0xFFFFFFFF);
            name.setTextSize(17);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            texts.addView(name);
            if (it.description != null && !it.description.isEmpty()) {
                TextView d = new TextView(this);
                d.setText(it.description);
                d.setTextColor(0xFF9AA3C7);
                d.setTextSize(13);
                texts.addView(d);
            }
            tile.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tlp.setMargins(0, dp(4), 0, dp(4));
            tile.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                toast("جاري تنزيل " + it.name + "…");
                new Thread(() -> {
                    final ImageImporter.Outcome o = ImageImporter.importUrl(this, Gallery.effectsUrl(it));
                    runOnUiThread(() -> onImported(o));
                }).start();
            });
            col.addView(tile, tlp);
        }
        holder[0] = new AlertDialog.Builder(this, DIALOG)
                .setTitle("معرض التأثيرات (" + items.size() + ")")
                .setView(sv)
                .setNegativeButton("إغلاق", null)
                .show();
        new Thread(() -> {
            for (int i = 0; i < items.size(); i++) {
                final Bitmap b = Gallery.fetchEffectsPreview(items.get(i));
                final ImageView iv = images.get(i);
                if (b != null) runOnUiThread(() -> iv.setImageBitmap(b));
            }
        }).start();
    }

    private void chooseMyPacks() {
        final List<EffectPacks.Installed> mine = EffectPacks.list(this);
        final String[] labels = new String[mine.size() + 1];
        labels[0] = "بدون (نيون فقط)";
        String active = EffectPacks.active(sp);
        int checked = 0;
        for (int i = 0; i < mine.size(); i++) {
            labels[i + 1] = mine.get(i).name;
            if (mine.get(i).id.equals(active)) checked = i + 1;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this, DIALOG)
                .setTitle("حزم التأثيرات")
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    sp.edit().putString(EffectPacks.K_PACK, which == 0 ? "" : mine.get(which - 1).id).apply();
                    d.dismiss();
                    refreshAll();
                })
                .setNegativeButton("إغلاق", null);
        if (!mine.isEmpty()) {
            b.setNeutralButton("حذف حزمة", (d, w) -> {
                final String[] names = new String[mine.size()];
                for (int i = 0; i < mine.size(); i++) names[i] = mine.get(i).name;
                new AlertDialog.Builder(this, DIALOG)
                        .setTitle("أي حزمة تحذف؟")
                        .setItems(names, (d2, which) -> {
                            String id = mine.get(which).id;
                            if (id.equals(EffectPacks.active(sp))) sp.edit().putString(EffectPacks.K_PACK, "").apply();
                            EffectPacks.delete(this, id);
                            toast("انحذفت " + names[which]);
                            refreshAll();
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            });
        }
        b.show();
    }

    // ------------------------------------------------------------------ hide in apps

    private void chooseHideApps() {
        toast("جاري جلب التطبيقات…");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            TreeMap<String, String> byLabel = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            String[] cats = {Intent.CATEGORY_LAUNCHER, Intent.CATEGORY_LEANBACK_LAUNCHER};
            for (String cat : cats) {
                Intent q = new Intent(Intent.ACTION_MAIN).addCategory(cat);
                List<ResolveInfo> list;
                try {
                    list = pm.queryIntentActivities(q, 0);
                } catch (RuntimeException e) {
                    continue;
                }
                for (ResolveInfo ri : list) {
                    String pkg = ri.activityInfo.packageName;
                    if (pkg.equals(getPackageName())) continue;
                    String label = String.valueOf(ri.loadLabel(pm));
                    if (!byLabel.containsValue(pkg)) byLabel.put(label + " ", pkg);
                }
            }
            runOnUiThread(() -> showHideAppsDialog(byLabel));
        }).start();
    }

    private void showHideAppsDialog(TreeMap<String, String> byLabel) {
        if (isFinishing()) return;
        if (byLabel.isEmpty()) {
            toast("ما لكيت تطبيقات");
            return;
        }
        final String[] labels = new String[byLabel.size()];
        final String[] pkgs = new String[byLabel.size()];
        final boolean[] checked = new boolean[byLabel.size()];
        final Set<String> current = Prefs.hideApps(sp);
        int i = 0;
        for (java.util.Map.Entry<String, String> e : byLabel.entrySet()) {
            labels[i] = e.getKey().trim();
            pkgs[i] = e.getValue();
            checked[i] = current.contains(e.getValue());
            i++;
        }
        new AlertDialog.Builder(this, DIALOG)
                .setTitle("يختفي المؤشر بهاي التطبيقات")
                .setMultiChoiceItems(labels, checked, (d, which, on) -> checked[which] = on)
                .setPositiveButton("حفظ", (d, w) -> {
                    Set<String> set = new HashSet<>(current);
                    for (int k = 0; k < pkgs.length; k++) {
                        if (checked[k]) set.add(pkgs[k]); else set.remove(pkgs[k]);
                    }
                    sp.edit().putStringSet(Prefs.K_HIDE_APPS, set).apply();
                    toast("انحفظ ✓");
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ------------------------------------------------------------------ backup

    private void saveBackup() {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, Backup.FILE_NAME);
        if (i.resolveActivity(getPackageManager()) != null) {
            try {
                startActivityForResult(i, REQ_BACKUP_SAVE);
                return;
            } catch (RuntimeException ignored) { }
        }
        legacyBackup(1);
    }

    private void restoreBackup() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        if (i.resolveActivity(getPackageManager()) != null) {
            try {
                startActivityForResult(i, REQ_BACKUP_OPEN);
                return;
            } catch (RuntimeException ignored) { }
        }
        legacyBackup(2);
    }

    /** No file picker on the device: use Download/MouseTvbox-backup.zip (needs storage permission). */
    private void legacyBackup(int action) {
        if (Build.VERSION.SDK_INT >= 29) {
            toast("ما كو مدير ملفات بالجهاز");
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            pendingLegacy = action;
            requestPermissions(new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    android.Manifest.permission.READ_EXTERNAL_STORAGE}, REQ_STORAGE);
            return;
        }
        runLegacy(action);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(requestCode, permissions, results);
        if (requestCode != REQ_STORAGE) return;
        if (results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) runLegacy(pendingLegacy);
        else toast("لازم توافق على إذن التخزين حتى أحفظ النسخة");
    }

    @SuppressWarnings("deprecation")
    private void runLegacy(int action) {
        final File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        final File f = new File(dir, Backup.FILE_NAME);
        if (action == 1) {
            new Thread(() -> {
                boolean ok;
                try {
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    try (OutputStream os = new FileOutputStream(f)) {
                        Backup.write(this, os);
                    }
                    ok = true;
                } catch (Exception e) {
                    ok = false;
                }
                final boolean done = ok;
                runOnUiThread(() -> toast(done ? "انحفظت بـ Download/" + Backup.FILE_NAME : "ما كدرت أحفظ النسخة"));
            }).start();
        } else {
            if (!f.exists()) {
                toast("ما لكيت Download/" + Backup.FILE_NAME);
                return;
            }
            new Thread(() -> {
                boolean ok;
                try (InputStream in = new FileInputStream(f)) {
                    ok = Backup.read(this, in);
                } catch (Exception e) {
                    ok = false;
                }
                final boolean done = ok;
                runOnUiThread(() -> onRestored(done));
            }).start();
        }
    }

    private void onRestored(boolean ok) {
        if (!ok) {
            toast("هذا الملف مو نسخة Mouse Tvbox");
            return;
        }
        toast("رجعت إعداداتك ✓");
        recreate();
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
