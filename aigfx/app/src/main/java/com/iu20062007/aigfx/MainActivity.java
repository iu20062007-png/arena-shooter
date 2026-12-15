package com.iu20062007.aigfx;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * محسّن جرافك الألعاب AI — home screen.
 * Design: dark gaming theme, gradient hero, preset cards, one big start button.
 * Safety: nothing heavy runs on entry; permissions are asked only when the
 * user presses start; every failure shows a message instead of crashing.
 */
public class MainActivity extends Activity {
    static int preset = 5;

    static final String[][] PRESETS = {
        {"وضع DLSS", "حدة + وضوح أعلى للصورة"},
        {"الانعكاسات", "لمعة وانعكاس على الأسطح"},
        {"الطبيعة الزاهية", "نباتات وبنايات بألوان أقوى"},
        {"الشخصيات", "تفاصيل الوجوه والملابس والشعر"},
        {"Neural v2", "أقرب تقليد DLSS5: إضاءة + مواد + تنظيف"},
        {"Silver Palace", "مطر + انعكاس أرض مبللة + إضاءة أقوى"},
    };

    // palette
    static final int BG = 0xFF070B18, CARD = 0xFF111830, CARD_SEL = 0xFF241447,
            STROKE = 0xFF2A3560, STROKE_SEL = 0xFF8B5CF6,
            TEXT = 0xFFF4F6FF, MUTED = 0xFF9AA7CC, CYAN = 0xFF67E8F9,
            GREEN = 0xFF34D399, AMBER = 0xFFFBBF24;

    LinearLayout[] cards = new LinearLayout[PRESETS.length];
    TextView statusView;

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int fill, int stroke, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp((int) radiusDp));
        if (stroke != 0) g.setStroke(dp(1), stroke);
        return g;
    }

    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top); return p;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { buildUi(); }
        catch (Throwable e) { // never crash on entry: plain fallback screen
            TextView t = new TextView(this);
            t.setText("محسّن جرافك الألعاب AI\nأعد فتح التطبيق");
            t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(BG); setContentView(t);
        }
    }

    void buildUi() {
        SharedPreferences sp = getSharedPreferences("aigfx", MODE_PRIVATE);
        preset = Math.max(0, Math.min(PRESETS.length - 1, sp.getInt("preset", 5)));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(28));
        GradientDrawable bg = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xFF0B1030, BG, 0xFF0A1428});
        root.setBackground(bg);

        // hero badge + title
        TextView badge = text("AI  ✦  تحسين فوري", 13, CYAN, true);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(round(0xFF16224D, STROKE, 20));
        badge.setPadding(dp(16), dp(6), dp(16), dp(6));
        LinearLayout badgeRow = new LinearLayout(this);
        badgeRow.setGravity(Gravity.CENTER); badgeRow.addView(badge);
        root.addView(badgeRow);

        TextView title = text("محسّن جرافك الألعاب", 30, TEXT, true);
        title.setGravity(Gravity.CENTER);
        root.addView(title, lp(-1, -2, 14));

        TextView sub = text("حدة، ألوان، انعكاسات وتفاصيل شخصيات وبنايات ونباتات — فوق أي لعبة، بنافذة عائمة تتحكم بيها وانت تلعب.",
                15, MUTED, false);
        sub.setGravity(Gravity.CENTER); sub.setLineSpacing(dp(4), 1f);
        root.addView(sub, lp(-1, -2, 8));

        // status card
        LinearLayout status = new LinearLayout(this);
        status.setOrientation(LinearLayout.VERTICAL);
        status.setBackground(round(CARD, STROKE, 18));
        status.setPadding(dp(18), dp(14), dp(18), dp(14));
        statusView = text("", 15, TEXT, true);
        status.addView(statusView);
        TextView hint = text("التحسين ثابت وانت تمشي وتركض، ما يومض ولا يختفي.", 13, MUTED, false);
        status.addView(hint, lp(-1, -2, 4));
        root.addView(status, lp(-1, -2, 22));

        TextView pick = text("اختر وضع التحسين", 18, TEXT, true);
        root.addView(pick, lp(-1, -2, 24));

        for (int i = 0; i < PRESETS.length; i++) {
            final int idx = i;
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18), dp(14), dp(18), dp(14));
            card.setClickable(true); card.setFocusable(true);
            card.addView(text(PRESETS[i][0], 17, TEXT, true));
            card.addView(text(PRESETS[i][1], 13, MUTED, false), lp(-1, -2, 3));
            card.setOnClickListener(v -> {
                preset = idx;
                sp.edit().putInt("preset", idx).apply();
                paintCards(); paintStatus();
            });
            cards[i] = card;
            root.addView(card, lp(-1, -2, 10));
        }

        // big start button (gradient)
        Button start = new Button(this);
        start.setText("▶  تشغيل التحسين");
        start.setTextSize(19); start.setTextColor(Color.WHITE);
        start.setTypeface(Typeface.DEFAULT_BOLD);
        start.setAllCaps(false);
        GradientDrawable sg = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xFF7C3AED, 0xFF2563EB, 0xFF0891B2});
        sg.setCornerRadius(dp(20));
        start.setBackground(sg);
        start.setPadding(dp(20), dp(16), dp(20), dp(16));
        start.setOnClickListener(v -> onStartClicked());
        root.addView(start, lp(-1, -2, 26));

        Button stop = new Button(this);
        stop.setText("إيقاف التحسين");
        stop.setTextSize(16); stop.setTextColor(MUTED); stop.setAllCaps(false);
        stop.setBackground(round(0x00000000, STROKE, 20));
        stop.setPadding(dp(20), dp(12), dp(20), dp(12));
        stop.setOnClickListener(v -> {
            try { stopService(new Intent(this, CaptureService.class)); } catch (Throwable ignored) {}
            Toast.makeText(this, "انوقف التحسين", Toast.LENGTH_SHORT).show();
            paintStatus();
        });
        root.addView(stop, lp(-1, -2, 12));

        // how-to card
        LinearLayout how = new LinearLayout(this);
        how.setOrientation(LinearLayout.VERTICAL);
        how.setBackground(round(CARD, STROKE, 18));
        how.setPadding(dp(18), dp(14), dp(18), dp(14));
        how.addView(text("شلون يشتغل؟", 16, TEXT, true));
        how.addView(text("١) دوس تشغيل ووافق على الأذونات.\n٢) افتح اللعبة — تطلع فقاعة AI عائمة.\n٣) دوس الفقاعة وغيّر الجودة والقوة والانعكاسات وانت تلعب.",
                14, MUTED, false), lp(-1, -2, 6));
        root.addView(how, lp(-1, -2, 22));

        TextView note = text("ملاحظة صادقة: هذا تحسين صورة فوري ذكي فوق اللعبة، مو DLSS حقيقي من داخلها.",
                12, 0xFF6B779E, false);
        note.setGravity(Gravity.CENTER);
        root.addView(note, lp(-1, -2, 18));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true); sv.addView(root);
        setContentView(sv);
        paintCards(); paintStatus();
    }

    void paintCards() {
        for (int i = 0; i < cards.length; i++) {
            if (cards[i] == null) continue;
            boolean sel = i == preset;
            cards[i].setBackground(round(sel ? CARD_SEL : CARD, sel ? STROKE_SEL : STROKE, 18));
        }
    }

    void paintStatus() {
        if (statusView == null) return;
        boolean overlay = false;
        try { overlay = Settings.canDrawOverlays(this); } catch (Throwable ignored) {}
        statusView.setText((overlay ? "● جاهز — إذن الظهور فوق الألعاب مفعّل" : "○ يحتاج إذن الظهور فوق الألعاب")
                + "\nالوضع الحالي: " + PRESETS[preset][0]);
        statusView.setTextColor(overlay ? GREEN : AMBER);
    }

    @Override protected void onResume() {
        super.onResume();
        try { paintStatus(); } catch (Throwable ignored) {}
    }

    void onStartClicked() {
        try {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "فعّل «الظهور فوق التطبيقات» ثم ارجع ودوس تشغيل", Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable e) {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
                }
                return;
            }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                       != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                try { requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 3); }
                catch (Throwable ignored) {}
            }
            MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (m == null) { Toast.makeText(this, "جهازك ما يدعم التقاط الشاشة", Toast.LENGTH_LONG).show(); return; }
            Intent cap = Build.VERSION.SDK_INT >= 34
                    ? m.createScreenCaptureIntent(
                        android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay())
                    : m.createScreenCaptureIntent();
            startActivityForResult(cap, 7);
        } catch (Throwable e) {
            Toast.makeText(this, "ما كدر يبدأ: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7) return;
        if (res != RESULT_OK || data == null) {
            Toast.makeText(this, "ما انعطى إذن الالتقاط، التحسين ما اشتغل", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent i = new Intent(this, CaptureService.class);
            i.putExtra("code", res); i.putExtra("data", data); i.putExtra("preset", preset);
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
            Toast.makeText(this, "اشتغل التحسين ✦ افتح اللعبة", Toast.LENGTH_LONG).show();
            moveTaskToBack(true);
        } catch (Throwable e) {
            Toast.makeText(this, "ما كدر يشتغل: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }
}
