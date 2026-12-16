package com.iu20062007.aigfx;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.Icon;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * v20 capture service (see REALISM-LENS-LESSONS.md).
 *
 * Muhammad's v19 verdict: everything still froze, the wet mirror copied
 * the game logo/UI, and the panel was taller than the landscape screen
 * so its close button was off-screen. v20 keeps the lean pipeline but:
 * plain SurfaceView + own GL thread (EnhanceView), composite into a
 * capture-sized overlay buffer, reflection off by default, panel window
 * added only while open and compact enough to fit landscape height with
 * close/stop pinned at the top, stall watchdog hides the overlay rather
 * than letting it freeze the game, bubble long-press always stops.
 */
public class CaptureService extends Service {

    static final String ACTION_STOP = "com.iu20062007.aigfx.STOP";
    private static final String CHANNEL = "aigfx";
    private static final float OVERLAY_ALPHA = 0.79f;

    // ---- statics read/written by MainActivity ----
    static volatile boolean running, starting, pendingStart, cancelPending, startSeen;
    static volatile long pendingStartMs;
    static volatile int latestStartGen;
    static volatile CaptureService instance;

    static boolean isRunning() { CaptureService s = instance; return s != null && running; }
    static boolean isRunningOrStarting() { return isRunning() || starting || pendingStart; }
    static boolean hasSession() { return instance != null; }
    static boolean isPanelBuilding() { return false; }
    static int currentPreset() { CaptureService s = instance; return s != null && s.view != null ? s.view.preset : MainActivity.preset; }
    static boolean hasDrawnFrame() { CaptureService s = instance; return s != null && s.view != null && s.view.firstDrawn; }
    static long frameAgeSec() {
        CaptureService s = instance;
        if (s == null || s.view == null || s.view.lastFrameMs == 0) return 999;
        return Math.max(0, (System.currentTimeMillis() - s.view.lastFrameMs) / 1000);
    }
    static String statusReason() {
        CaptureService s = instance;
        if (s == null || !running) return null;
        if (s.stallHidden) return "الإطارات علّقت — التحسين مخفي مؤقتاً حتى لا تتجمد اللعبة";
        if (s.hiddenByDark) return "الصورة سوداء — اختر «مشاركة تطبيق واحد» ثم اللعبة";
        if (s.hiddenByContent) return "اللعبة مو بالواجهة — التحسين مخفي";
        if (s.compareOff) return "وضع المقارنة: التحسين مطفي مؤقتاً";
        if (!s.shown) return "بانتظار أول إطار من اللعبة…";
        return null;
    }
    static boolean applyPreset(int p) {
        CaptureService s = instance;
        if (s == null || s.view == null) return false;
        s.main.post(() -> s.applyPresetInternal(p));
        return true;
    }
    static void closePanelIfOpen() {
        CaptureService s = instance;
        if (s != null) s.main.post(() -> s.showPanel(false));
    }
    static void requestStop() {
        CaptureService s = instance;
        if (s != null) s.stopSelf();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private WindowManager wm;
    private MediaProjection projection;
    private MediaProjection.Callback projectionCb;
    private VirtualDisplay vd;
    private EnhanceView view;
    private WindowManager.LayoutParams viewParams, bubbleParams, panelParams;
    private TextView bubble, statusLine;
    private LinearLayout panelRoot;
    private boolean overlayAdded, bubbleAdded, panelAdded, stopped;
    private boolean shown, hiddenByContent, hiddenByDark, compareOff, stallHidden, bubbleShown = true;
    private int contentW, contentH, capW, capH, dpi, bubbleFps = -1;
    private long darkSince;
    private final long[] darkEvents = new long[3];
    private int darkEventCount;
    private PowerManager.OnThermalStatusChangedListener thermalListener;

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        startSeen = true;
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (running || starting) return START_NOT_STICKY;
        if (cancelPending) { cancelPending = false; pendingStart = false; stopSelf(); return START_NOT_STICKY; }
        if (intent == null || !intent.hasExtra("data")) { pendingStart = false; stopSelf(); return START_NOT_STICKY; }
        starting = true;
        instance = this;
        try {
            if (Build.VERSION.SDK_INT >= 29)
                startForeground(1, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else
                startForeground(1, buildNotification());
        } catch (Throwable t) {
            fail("تعذّر بدء الخدمة: " + t.getMessage());
            return START_NOT_STICKY;
        }
        try {
            begin(intent);
            running = true;
        } catch (Throwable t) {
            fail("تعذّر التشغيل: " + t.getMessage());
        } finally {
            starting = false;
            pendingStart = false;
        }
        return START_NOT_STICKY;
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "محسّن الجرافك", NotificationManager.IMPORTANCE_LOW));
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent stop = PendingIntent.getService(this, 1, new Intent(this, CaptureService.class).setAction(ACTION_STOP), fl);
        PendingIntent open = PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class), fl);
        return new Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("محسّن الجرافك يعمل")
            .setContentText("زر AI فوق اللعبة: ضغطة = اللوحة، ضغطة مطوّلة = إيقاف")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel), "إيقاف", stop).build())
            .build();
    }


    private Rect displayBounds() {
        if (Build.VERSION.SDK_INT >= 30) return wm.getMaximumWindowMetrics().getBounds();
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        return new Rect(0, 0, dm.widthPixels, dm.heightPixels);
    }
    private static int even(int v) { return Math.max(2, v & ~1); }
    private SharedPreferences prefs() { return getSharedPreferences("aigfx", MODE_PRIVATE); }
    private int prefInt(SharedPreferences sp, String k, int def) {
        try { return sp.getInt(k, def); } catch (Throwable t) { return def; }
    }

    private void begin(Intent intent) {
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        int code = intent.getIntExtra("code", 0);
        Intent data = Build.VERSION.SDK_INT >= 33
            ? intent.getParcelableExtra("data", Intent.class)
            : intent.getParcelableExtra("data");
        projection = m.getMediaProjection(code, data);
        if (projection == null) { fail("لم يُمنح إذن التقاط الشاشة."); return; }
        projectionCb = new MediaProjection.Callback() {
            @Override public void onStop() { if (!stopped) stopSelf(); }
            @Override public void onCapturedContentResize(int w, int h) { onContentSize(w, h); }
            @Override public void onCapturedContentVisibilityChanged(boolean visible) {
                hiddenByContent = !visible;
                refreshOverlay();
            }
        };
        projection.registerCallback(projectionCb, main);

        wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        Rect b = displayBounds();
        contentW = Math.max(b.width(), b.height());
        contentH = Math.min(b.width(), b.height());
        dpi = getResources().getDisplayMetrics().densityDpi;

        SharedPreferences sp = prefs();
        int preset = Math.max(0, Math.min(5, prefInt(sp, "preset", intent.getIntExtra("preset", 5))));
        view = new EnhanceView(this, preset);
        loadControls(sp, preset);
        view.fpsL = f -> main.post(() -> {
            if (f == 0) { shown = true; refreshOverlay(); }
            else { bubbleFps = f; paintBubble(); }
            if (panelAdded) paintStatus();
        });
        view.brightnessL = luma -> main.post(() -> checkBrightness(luma));
        view.surfaceFail = () -> main.post(() -> fail("تعذّر رسم التحسين على هذا الجهاز."));
        view.surfaceGone = () -> main.post(() -> { shown = false; refreshOverlay(); });
        view.setSurfaceReady(s -> main.post(() -> startCapture(s)));
        view.setCaptureBufferSize(capW, capH);
        view.setOutputFixedSize(capW, capH);

        addOverlay();
        if (overlayAdded && !stopped) {
            addBubble();
            // Panel window is built/added only when opened (v19 kept a
            // GONE panel window always added; v20 adds nothing extra).
        }
        watchThermal();
        main.postDelayed(stallWatch, 1000);
    }

    private void loadControls(SharedPreferences sp, int preset) {
        // v20 migration, once: v19 froze everything and its wet mirror
        // copied the logo/UI. Light defaults like Realism Lens: capture
        // 75%, reflection slider 60%, wet off (preset), strength visible.
        if (!sp.getBoolean("perfV20", false)) {
            sp.edit().putBoolean("perfV20", true)
                .putInt("دقة التحسين (أقل=أخف/أبرد)", 75)
                .putInt("قوة التحسين", Math.max(100, prefInt(sp, "قوة التحسين", 100)))
                .putInt("قوة الانعكاسات", 60)
                .apply();
        }
        view.preset = preset;
        view.strength = clamp(prefInt(sp, "قوة التحسين", 100), 0, 200) / 100f;
        view.refl = clamp(prefInt(sp, "قوة الانعكاسات", 60), 0, 200) / 100f;
        view.structure = clamp(prefInt(sp, "Structure Intensity (تفاصيل)", 100), 0, 200) / 100f;
        view.tone = clamp(prefInt(sp, "Tone Intensity (إضاءة/ألوان)", 100), 0, 200) / 100f;
        view.wet = EnhanceView.PRESET[preset][5];
        view.captureScale = clamp(prefInt(sp, "دقة التحسين (أقل=أخف/أبرد)", 75), 40, 100) / 100f;
        computeCapSize();
    }
    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }

    private void computeCapSize() {
        float sc = view == null ? 0.75f : Math.max(0.4f, Math.min(1f, view.captureScale));
        capW = even(Math.round(contentW * sc));
        capH = even(Math.round(contentH * sc));
    }
    private void applySize() {
        if (stopped || view == null || contentW <= 0 || contentH <= 0) return;
        int ow = capW, oh = capH;
        computeCapSize();
        if (capW == ow && capH == oh) return;
        view.setCaptureBufferSize(capW, capH);
        view.setOutputFixedSize(capW, capH);
        if (vd != null) try { vd.resize(capW, capH, dpi); } catch (Throwable ignored) { }
    }
    private void onContentSize(int w, int h) {
        if (w <= 0 || h <= 0) return;
        contentW = w; contentH = h;
        applySize();
    }

    private void startCapture(Surface s) {
        if (stopped || projection == null || s == null) return;
        try {
            if (vd != null) { vd.setSurface(s); return; }
            view.setCaptureBufferSize(capW, capH);
            vd = projection.createVirtualDisplay("AigfxCapture", capW, capH, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, s, null, null);
            if (vd == null) fail("تعذّر إنشاء شاشة الالتقاط.");
        } catch (Throwable t) {
            fail("تعذّر بدء الالتقاط: " + t.getMessage());
        }
    }

    private void addOverlay() {
        viewParams = new WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        viewParams.gravity = Gravity.TOP | Gravity.START;
        viewParams.alpha = 0f; // invisible until first finished frame
        if (Build.VERSION.SDK_INT >= 28)
            viewParams.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        try {
            wm.addView(view, viewParams);
            overlayAdded = true;
        } catch (Throwable t) {
            fail("تعذّر عرض الطبقة فوق اللعبة. فعّل «العرض فوق التطبيقات الأخرى».");
        }
    }

    private void refreshOverlay() {
        if (stopped || !overlayAdded || viewParams == null) return;
        boolean hide = compareOff || !shown || hiddenByContent || hiddenByDark || stallHidden;
        if (view != null) view.renderHidden = hide && shown;
        float a = hide ? 0f : OVERLAY_ALPHA;
        if (viewParams.alpha != a) {
            viewParams.alpha = a;
            try { wm.updateViewLayout(view, viewParams); } catch (Throwable ignored) { }
        }
        if (bubble != null) {
            boolean showBubble = !hiddenByContent;
            if (showBubble != bubbleShown) {
                bubbleShown = showBubble;
                bubble.setVisibility(showBubble ? View.VISIBLE : View.GONE);
                if (bubbleParams != null) {
                    if (showBubble) bubbleParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    else bubbleParams.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
                    try { wm.updateViewLayout(bubble, bubbleParams); } catch (Throwable ignored) { }
                }
            }
        }
        if (panelAdded) paintStatus();
    }

    private void checkBrightness(float luma) {
        if (stopped) return;
        long now = SystemClock.elapsedRealtime();
        if (!hiddenByDark) {
            if (compareOff) { darkSince = 0; return; }
            if (luma < 0.006f) {
                if (darkSince == 0) darkSince = now;
                if (now - darkSince > 2500) {
                    hiddenByDark = true;
                    darkSince = 0;
                    darkEvents[darkEventCount % darkEvents.length] = now;
                    darkEventCount++;
                    refreshOverlay();
                    if (darkEventCount >= 3) {
                        long oldest = darkEvents[darkEventCount % darkEvents.length];
                        if (now - oldest < 45000) {
                            Toast.makeText(this,
                                "الصورة صارت سوداء — ابدأ من جديد واختر «مشاركة تطبيق واحد» ثم اللعبة",
                                Toast.LENGTH_LONG).show();
                            stopSelf();
                        }
                    }
                }
            } else {
                darkSince = 0;
            }
        } else if (luma > 0.03f) {
            hiddenByDark = false;
            refreshOverlay();
        }
    }

    // Safety: if our frames stall while the game should be visible, hide
    // the overlay instead of freezing the game; unhide when frames flow.
    private final Runnable stallWatch = new Runnable() {
        @Override public void run() {
            if (stopped) return;
            try {
                if (view != null && shown && !hiddenByContent && !compareOff && view.lastFrameMs > 0) {
                    long age = System.currentTimeMillis() - view.lastFrameMs;
                    if (!stallHidden && age > 3000) { stallHidden = true; refreshOverlay(); }
                    else if (stallHidden && age < 1000) { stallHidden = false; refreshOverlay(); }
                }
            } catch (Throwable ignored) { }
            main.postDelayed(this, 1000);
        }
    };

    private void watchThermal() {
        if (Build.VERSION.SDK_INT < 29) return;
        try {
            PowerManager pm = getSystemService(PowerManager.class);
            thermalListener = status -> {
                float f = status >= PowerManager.THERMAL_STATUS_SEVERE ? 0.35f
                    : status >= PowerManager.THERMAL_STATUS_MODERATE ? 0.65f : 1f;
                if (view != null) view.thermalFactor = f;
            };
            pm.addThermalStatusListener(main::post, thermalListener);
            thermalListener.onThermalStatusChanged(pm.getCurrentThermalStatus());
        } catch (Throwable ignored) { }
    }

    // ---- bubble ----
    private float dp(float v) { return v * getResources().getDisplayMetrics().density; }

    private void addBubble() {
        bubble = new TextView(this);
        bubble.setGravity(Gravity.CENTER);
        bubble.setTypeface(Typeface.DEFAULT_BOLD);
        bubble.setTextSize(13);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xE6241447);
        bg.setStroke(Math.max(1, (int) dp(1.5f)), 0xFF8B5CF6);
        bubble.setBackground(bg);
        bubble.setTextColor(0xFFF4F6FF);
        int size = (int) dp(56);
        SharedPreferences sp = prefs();
        Rect b = displayBounds();
        int x = clamp(prefInt(sp, "bubbleX", (int) dp(16)), 0, Math.max(0, b.width() - size));
        int y = clamp(prefInt(sp, "bubbleY", (int) dp(120)), 0, Math.max(0, b.height() - size));
        bubbleParams = new WindowManager.LayoutParams(size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = x;
        bubbleParams.y = y;
        paintBubble();
        bubble.setOnTouchListener(new BubbleTouch());
        try {
            wm.addView(bubble, bubbleParams);
            bubbleAdded = true;
        } catch (Throwable t) {
            fail("تعذّر عرض زر AI العائم.");
        }
    }
    private void paintBubble() {
        if (bubble == null) return;
        String t = bubbleFps > 0 ? "AI\n" + bubbleFps : "AI";
        if (!t.equals(bubble.getText().toString())) bubble.setText(t);
    }

    private class BubbleTouch implements View.OnTouchListener {
        private float downX, downY;
        private int startX, startY;
        private boolean dragged, longPressed;
        private final Runnable longPress = () -> {
            longPressed = true;
            Toast.makeText(CaptureService.this, "إيقاف التحسين", Toast.LENGTH_SHORT).show();
            stopSelf();
        };
        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = e.getRawX(); downY = e.getRawY();
                    startX = bubbleParams.x; startY = bubbleParams.y;
                    dragged = false; longPressed = false;
                    main.postDelayed(longPress, 650);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                    if (Math.abs(dx) > dp(8) || Math.abs(dy) > dp(8)) {
                        dragged = true;
                        main.removeCallbacks(longPress);
                    }
                    if (dragged) {
                        Rect b = displayBounds();
                        bubbleParams.x = clamp(startX + (int) dx, 0, Math.max(0, b.width() - bubbleParams.width));
                        bubbleParams.y = clamp(startY + (int) dy, 0, Math.max(0, b.height() - bubbleParams.height));
                        try { wm.updateViewLayout(bubble, bubbleParams); } catch (Throwable ignored) { }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    main.removeCallbacks(longPress);
                    if (longPressed) return true;
                    if (dragged) {
                        prefs().edit().putInt("bubbleX", bubbleParams.x).putInt("bubbleY", bubbleParams.y).apply();
                    } else {
                        showPanel(!panelAdded);
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    main.removeCallbacks(longPress);
                    return true;
                default:
                    return true;
            }
        }
    }

    // ---- panel ----
    private TextView label(String text, int color, float size, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding((int) dp(4), (int) dp(6), (int) dp(4), (int) dp(2));
        return t;
    }
    private interface IntCb { void run(int v); }
    private LinearLayout slider(String name, int init, int min, int max, IntCb cb) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        TextView lab = label(name + ": " + init + "%", 0xFFF4F6FF, 11, false);
        SeekBar bar = new SeekBar(this);
        bar.setMax(max - min);
        bar.setProgress(clamp(init, min, max) - min);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int v = p + min;
                lab.setText(name + ": " + v + "%");
                if (fromUser) {
                    cb.run(v);
                    String key = name.startsWith("دقة التحسين") ? "دقة التحسين (أقل=أخف/أبرد)"
                        : name.startsWith("تفاصيل") ? "Structure Intensity (تفاصيل)"
                        : name.startsWith("إضاءة") ? "Tone Intensity (إضاءة/ألوان)" : name;
                    prefs().edit().putInt(key, v).apply();
                    if (view != null) view.poke();
                    if (panelAdded) paintStatus();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        row.addView(lab);
        row.addView(bar);
        return row;
    }
    private Button chip(String text, View.OnClickListener cb) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setTextSize(12);
        btn.setTextColor(0xFFF4F6FF);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(10));
        bg.setColor(0xFF241447);
        bg.setStroke(Math.max(1, (int) dp(1)), 0xFF8B5CF6);
        btn.setBackground(bg);
        btn.setOnClickListener(cb);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, (int) dp(36), 1f);
        lp.setMargins((int) dp(3), (int) dp(3), (int) dp(3), (int) dp(3));
        btn.setLayoutParams(lp);
        return btn;
    }

    // Compact panel: fits landscape height (1220px ≈ 443dp at density
    // 2.75) with close/stop pinned in the header, no scrolling needed.
    // Estimated height ≈ 300dp. Window added only while open.
    private void buildPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding((int) dp(12), (int) dp(8), (int) dp(12), (int) dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(0xF00D1230);
        bg.setStroke(Math.max(1, (int) dp(1)), 0xFF2A3560);
        panel.setBackground(bg);

        LinearLayout header = new LinearLayout(this);
        TextView title = label("محسّن الجرافك AI", 0xFFF4F6FF, 15, true);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(title);
        header.addView(chip("مقارنة", v -> {
            compareOff = !compareOff;
            refreshOverlay();
            buildPanelRefresh();
        }));
        header.addView(chip("إغلاق ✕", v -> showPanel(false)));
        header.addView(chip("إيقاف", v -> stopSelf()));
        panel.addView(header);

        statusLine = label("", 0xFF9AA7CC, 11, false);
        panel.addView(statusLine);

        LinearLayout presets = new LinearLayout(this);
        String[] names = {"حدة", "انعكاس", "طبيعة", "شخصيات", "إضاءة", "Silver"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            presets.addView(chip(names[i], v -> applyPresetInternal(idx)));
        }
        panel.addView(presets);

        // Sliders in two columns, three rows.
        LinearLayout[] rows = new LinearLayout[3];
        for (int i = 0; i < 3; i++) { rows[i] = new LinearLayout(this); panel.addView(rows[i]); }
        addSlider(rows[0], "قوة التحسين", Math.round(view.strength * 100), 0, 200,
            v -> view.strength = v / 100f);
        addSlider(rows[0], "دقة التحسين (أقل=أخف)", Math.round(view.captureScale * 100), 40, 100,
            v -> { view.captureScale = v / 100f; applySize(); });
        addSlider(rows[1], "قوة الانعكاسات", Math.round(view.refl * 100), 0, 200,
            v -> view.refl = v / 100f);
        addSlider(rows[1], "أرض مبللة/مطر", Math.round(view.wet * 100), 0, 100,
            v -> view.wet = v / 100f);
        addSlider(rows[2], "تفاصيل (Structure)", Math.round(view.structure * 100), 0, 200,
            v -> view.structure = v / 100f);
        addSlider(rows[2], "إضاءة/ألوان (Tone)", Math.round(view.tone * 100), 0, 200,
            v -> view.tone = v / 100f);

        panel.addView(label("تحسين شيدر فقط، مو DLSS حقيقي، ولا يزيد الدقة الحقيقية. الانعكاس مطفي افتراضياً.",
            0xFF9AA7CC, 10, false));
        panelRoot = panel;
    }
    private void addSlider(LinearLayout row, String name, int init, int min, int max, IntCb cb) {
        LinearLayout cell = slider(name, init, min, max, cb);
        cell.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(cell);
    }
    private void buildPanelRefresh() {
        boolean wasVisible = panelAdded;
        if (panelAdded && panelRoot != null) {
            try { wm.removeView(panelRoot); } catch (Throwable ignored) { }
            panelAdded = false;
        }
        panelRoot = null;
        if (wasVisible) showPanel(true);
    }
    private void showPanel(boolean show) {
        if (!show) {
            if (panelAdded && panelRoot != null) {
                try { wm.removeView(panelRoot); } catch (Throwable ignored) { }
            }
            panelAdded = false;
            return;
        }
        if (panelAdded) return;
        buildPanel();
        Rect b = displayBounds();
        int pw = Math.min((int) dp(560), b.width() - (int) dp(24));
        panelParams = new WindowManager.LayoutParams(pw, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT);
        panelParams.gravity = Gravity.TOP | Gravity.START;
        int x = bubbleParams != null ? bubbleParams.x : (int) dp(16);
        int y = bubbleParams != null ? bubbleParams.y + bubbleParams.height + (int) dp(8) : (int) dp(80);
        panelParams.x = clamp(x, 0, Math.max(0, b.width() - pw));
        // Keep the whole panel on screen: clamp so its bottom fits.
        panelParams.y = clamp(y, 0, Math.max(0, b.height() - (int) dp(320)));
        try {
            wm.addView(panelRoot, panelParams);
            panelAdded = true;
            paintStatus();
        } catch (Throwable ignored) {
            panelRoot = null;
            panelAdded = false;
        }
    }
    private void paintStatus() {
        if (statusLine == null || view == null) return;
        String state = stallHidden ? "الإطارات علّقت — مخفي مؤقتاً"
            : hiddenByDark ? "الصورة سوداء — اختر تطبيق واحد"
            : hiddenByContent ? "اللعبة مو بالواجهة"
            : compareOff ? "المقارنة: التحسين مخفي"
            : shown ? "شغال" : "بانتظار أول إطار";
        statusLine.setText(state + " • شفافية " + Math.round((viewParams != null ? viewParams.alpha : 0f) * 100)
            + "% • دقة " + Math.round(view.captureScale * 100) + "%"
            + (bubbleFps > 0 ? " • " + bubbleFps + "fps" : ""));
    }

    private void applyPresetInternal(int p) {
        if (view == null) return;
        int idx = clamp(p, 0, 5);
        view.preset = idx;
        view.wet = EnhanceView.PRESET[idx][5];
        compareOff = false;
        prefs().edit().putInt("preset", idx).apply();
        MainActivity.preset = idx;
        view.poke();
        refreshOverlay();
        buildPanelRefresh();
    }

    private void fail(String msg) {
        try { Toast.makeText(this, msg, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
        stopSelf();
    }

    @Override public void onDestroy() {
        stopped = true;
        running = false;
        starting = false;
        pendingStart = false;
        if (instance == this) instance = null;
        main.removeCallbacksAndMessages(null);
        if (thermalListener != null && Build.VERSION.SDK_INT >= 29) {
            try { getSystemService(PowerManager.class).removeThermalStatusListener(thermalListener); }
            catch (Throwable ignored) { }
            thermalListener = null;
        }
        try { if (vd != null) vd.release(); } catch (Throwable ignored) { }
        vd = null;
        try {
            if (projection != null) {
                if (projectionCb != null) projection.unregisterCallback(projectionCb);
                projection.stop();
            }
        } catch (Throwable ignored) { }
        projection = null;
        if (panelAdded && panelRoot != null) try { wm.removeView(panelRoot); } catch (Throwable ignored) { }
        if (bubbleAdded && bubble != null) try { wm.removeView(bubble); } catch (Throwable ignored) { }
        if (overlayAdded && view != null) try { wm.removeView(view); } catch (Throwable ignored) { }
        panelAdded = bubbleAdded = overlayAdded = false;
        if (view != null) view.release();
        view = null;
        super.onDestroy();
    }
}
