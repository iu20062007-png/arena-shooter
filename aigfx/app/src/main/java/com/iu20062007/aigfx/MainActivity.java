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
import java.util.HashSet;

/**
 * محسّن جرافك الألعاب AI — home screen.
 * Design: dark gaming theme, gradient hero, preset cards, one big start button.
 * Safety: nothing heavy runs on entry; permissions are asked only when the
 * user presses start; every failure shows a message instead of crashing.
 */
public class MainActivity extends Activity {
    static int preset = 5;

    static final String[][] PRESETS = {
        {"حدة قصوى", "حدة + وضوح أعلى للصورة"},
        {"الانعكاسات", "لمعة وانعكاس على الأسطح"},
        {"الطبيعة الزاهية", "نباتات وبنايات بألوان أقوى"},
        {"الشخصيات", "تفاصيل الوجوه والملابس والشعر"},
        {"إضاءة ذكية", "إضاءة + مواد + تنظيف ضجيج"},
        {"Silver Palace", "مطر + انعكاس أرض مبللة + إضاءة أقوى"},
    };

    // palette
    static final int BG = 0xFF070B18, CARD = 0xFF111830, CARD_SEL = 0xFF241447,
            STROKE = 0xFF2A3560, STROKE_SEL = 0xFF8B5CF6,
            TEXT = 0xFFF4F6FF, MUTED = 0xFF9AA7CC, CYAN = 0xFF67E8F9,
            GREEN = 0xFF34D399, AMBER = 0xFFFBBF24;

    LinearLayout[] cards = new LinearLayout[PRESETS.length];
    TextView[] cardTitles = new TextView[PRESETS.length];
    TextView statusView;
    Button startBtn;
    boolean starting;        // consent/permission dialog in flight: block double-tap
    boolean resumed;         // postStart retries/toast only while actually resumed
    boolean pendingOverlay;  // went to overlay settings, auto-continue on return
    long overlayOpenedAt;    // when overlay settings/dialog was opened (double-tap guard)
    boolean pendingNotif;    // notification permission asked, then capture
    boolean presetApplyPending; // card tapped during start-wait: apply once running
    Runnable waitRun;        // post-start wait, removed on destroy
    long lastWaitToastAt;    // throttle "wait" toasts: rapid taps must not queue them
    // While home is visible, keep status honest if the session stops
    // from the bubble/notification (no onResume fires for that), and if
    // the preset changes from the floating panel over the home screen
    // (the activity stays resumed under an overlay window).
    final Runnable statusPoll = new Runnable() {
        public void run() { try{syncPreset(); paintStatus();}catch(Throwable ignored){} finally{try{getWindow().getDecorView().postDelayed(this,1000);}catch(Throwable ignored){}} } };

    /** Selection (prefs) vs what the game actually shows must agree.
     *  A card tap during the post-consent start-wait only sets
     *  presetApplyPending; if onPause/process-death then ate the waiter,
     *  home claimed the new preset while the game kept the old one until
     *  start was tapped again. Reload the selection and, when a session
     *  is live on a different preset, apply it (card-tap semantics:
     *  wet resets to the preset, compare ends). Panel changes write
     *  prefs first, so they reload as a match and never re-apply. */
    void syncPreset() {
        try {
            int p = loadPreset(getSharedPreferences("aigfx", MODE_PRIVATE), preset);
            if (p != preset) { preset = p; paintCards(); }
            if (CaptureService.isRunning() && CaptureService.currentPreset() != preset
                    && CaptureService.applyPreset(preset))
                presetApplyPending = false; // waiter must not re-apply and reset a wet slider adjusted between the two
        } catch (Throwable ignored) {}
    }

    /** Press feedback for taps that must wait (start in flight): a silent
     *  return reads as "press does nothing". Throttled so rapid taps do
     *  not queue a stack of toasts. */
    void waitToast() {
        long now = System.currentTimeMillis();
        if (now - lastWaitToastAt < 2000) return;
        lastWaitToastAt = now;
        try { Toast.makeText(this, "انتظر ثانية وجرّب مرة ثانية", Toast.LENGTH_SHORT).show(); }
        catch (Throwable ignored) {}
    }

    static String msg(Throwable e) {
        String m = e == null ? null : e.getMessage();
        return m == null || m.isEmpty() ? "خطأ غير معروف" : m;
    }

    int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    GradientDrawable round(int fill, int stroke, float radiusDp) {
        return round(fill, stroke, radiusDp, 1);
    }

    GradientDrawable round(int fill, int stroke, float radiusDp, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(dp((int) radiusDp));
        if (stroke != 0) g.setStroke(dp(strokeDp), stroke);
        return g;
    }

    /** Press feedback: without it the cards/buttons feel dead on tap. */
    android.graphics.drawable.Drawable ripple(int radiusDp) {
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE); mask.setCornerRadius(dp(radiusDp));
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x33FFFFFF), null, mask);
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

    /** Preset from prefs, clamped; a corrupted/wrong-type pref must not brick
     *  the home screen into the fallback UI on every open. */
    int loadPreset(SharedPreferences sp, int def) {
        try { return Math.max(0, Math.min(PRESETS.length - 1, sp.getInt("preset", def))); }
        catch (Throwable e) { return Math.max(0, Math.min(PRESETS.length - 1, def)); }
    }

    /** Wrong-type/corrupt pref counts as asked: never loop the dialog. */
    boolean notifAsked() {
        try { return getSharedPreferences("aigfx", MODE_PRIVATE)
                .getBoolean("notifAsked", false); }
        catch (Throwable e) { return true; }
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) { // process was killed in overlay settings / permission
            // dialog (common on OEM low-memory): restore the pending flow so
            // returning still auto-continues instead of silently doing nothing.
            // `starting` is NOT restored: if the consent result was lost with
            // the process, a restored true would leave the start button dead.
            pendingOverlay = b.getBoolean("pendingOverlay", false);
            pendingNotif = b.getBoolean("pendingNotif", false);
        }
        try { buildUi(); }
        catch (Throwable e) { // never crash on entry: plain fallback screen
            try {
                TextView t = new TextView(this);
                t.setText("محسّن جرافك الألعاب AI\nأعد فتح التطبيق");
                t.setTextSize(18); t.setPadding(dp(24), dp(24), dp(24), dp(24));
                t.setTextColor(Color.WHITE); t.setGravity(Gravity.CENTER);
                t.setBackgroundColor(BG); setContentView(t);
            } catch (Throwable ignored) {}
        }
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("pendingOverlay", pendingOverlay);
        out.putBoolean("pendingNotif", pendingNotif);
    }

    void buildUi() {
        SharedPreferences sp = getSharedPreferences("aigfx", MODE_PRIVATE);
        preset = loadPreset(sp, 5);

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
        statusView.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.addView(statusView);
        TextView hint = text("مصمم يبقى ثابت وانت تمشي وتركض بدون وميض — الحكم النهائي تجربتك على اللعبة.", 13, MUTED, false);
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
            card.setContentDescription(PRESETS[i][0] + " — " + PRESETS[i][1]);
            card.setForeground(ripple(18));
            cardTitles[i] = text(PRESETS[i][0], 17, TEXT, true);
            card.addView(cardTitles[i]);
            card.addView(text(PRESETS[i][1], 13, MUTED, false), lp(-1, -2, 3));
            card.setOnClickListener(v -> {
                preset = idx;
                try { sp.edit().putInt("preset", idx).apply(); } catch (Throwable ignored) {}
                paintCards(); paintStatus();
                // If the overlay is already running, switch it NOW: otherwise
                // the status card claims the new preset while the game still
                // shows the old one until start is pressed again. During the
                // post-consent start-wait the service has the old preset in
                // its intent and is not running yet: remember to apply this
                // tap the moment it is up (waitRun), or home would claim the
                // new preset while the game runs the old one.
                try { if (CaptureService.isRunning()&&idx!=CaptureService.currentPreset()) CaptureService.applyPreset(idx);
                      else if (starting) presetApplyPending = true; }
                catch (Throwable ignored) {}
            });
            cards[i] = card;
            root.addView(card, lp(-1, -2, 10));
        }

        // big start button (gradient)
        Button start = new Button(this);
        startBtn = start;
        start.setText("▶  تشغيل التحسين");
        start.setTextSize(19); start.setTextColor(Color.WHITE);
        start.setTypeface(Typeface.DEFAULT_BOLD);
        start.setAllCaps(false); start.setSingleLine(false);
        GradientDrawable sg = new GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xFF7C3AED, 0xFF2563EB, 0xFF0891B2});
        sg.setCornerRadius(dp(20));
        start.setBackground(sg);
        start.setStateListAnimator(null); start.setElevation(0f); try{start.setBackgroundTintList(null);}catch(Throwable ignored){} // default Material animator lifts/
        // shadows the button on press; the gradient is the whole look
        start.setPadding(dp(20), dp(16), dp(20), dp(16));
        start.setForeground(ripple(20));
        start.setOnClickListener(v -> onStartClicked());
        root.addView(start, lp(-1, -2, 26));

        Button stop = new Button(this);
        stop.setText("إيقاف التحسين");
        stop.setTextSize(16); stop.setTextColor(MUTED); stop.setAllCaps(false); stop.setSingleLine(false);
        stop.setBackground(round(0x00000000, STROKE, 20));
        stop.setStateListAnimator(null); stop.setElevation(0f); try{stop.setBackgroundTintList(null);}catch(Throwable ignored){}
        stop.setPadding(dp(20), dp(12), dp(20), dp(12));
        stop.setForeground(ripple(20));
        stop.setOnClickListener(v -> {
            if (CaptureService.isRunning() || CaptureService.hasSession()) {
                // hasSession: stopping/vdFailed/half-dead session whose
                // bubble may still be on screen. Claiming "not running"
                // (the old fall-through) while it is visible is a lie,
                // and stopService() races its teardown; requestStop is
                // idempotent for an already-stopping session. Checked
                // BEFORE `starting`: during the post-consent wait the
                // bubble is already up and stop must stop it, not claim
                // "wait" for up to 3s. A consent/notification dialog in
                // flight has no session yet, so it still lands below.
                if (CaptureService.pendingStart) { CaptureService.cancelPending = true; CaptureService.pendingStart = false; } // stop also cancels granted-but-undelivered restart
                starting = false; presetApplyPending = false;
                if (waitRun != null) { try { getWindow().getDecorView().removeCallbacks(waitRun); } catch (Throwable ignored) {} waitRun = null; }
                CaptureService.requestStop();
                Toast.makeText(this, "انوقف التحسين", Toast.LENGTH_SHORT).show();
            } else if (CaptureService.pendingStart) {
                CaptureService.cancelPending = true; CaptureService.pendingStart = false; // delivered start builds nothing; start button live again at once
                starting = false; presetApplyPending = false;
                if (waitRun != null) { try { getWindow().getDecorView().removeCallbacks(waitRun); } catch (Throwable ignored) {} waitRun = null; }
                Toast.makeText(this, "انوقف التحسين", Toast.LENGTH_SHORT).show();
            } else if (starting || CaptureService.isRunningOrStarting()) {
                // Consent/notification dialog in flight: there is no
                // session to stop yet, and stopService()+"not running"
                // would lie — the pending consent would still start it.
                // Throttled: rapid taps must not queue a toast stack.
                waitToast();
            } else {
                try { stopService(new Intent(this, CaptureService.class)); } catch (Throwable ignored) {}
                Toast.makeText(this, "التحسين مو شغال أصلاً", Toast.LENGTH_SHORT).show();
            }
            if (statusView != null) statusView.postDelayed(this::paintStatus, 500);
        });
        root.addView(stop, lp(-1, -2, 12));

        // how-to card
        LinearLayout how = new LinearLayout(this);
        how.setOrientation(LinearLayout.VERTICAL);
        how.setBackground(round(CARD, STROKE, 18));
        how.setPadding(dp(18), dp(14), dp(18), dp(14));
        how.addView(text("شلون يشتغل؟", 16, TEXT, true));
        how.addView(text("١) إذا التحسين شغال وتريد تبدل طريقة الالتقاط، أوقفه أول. دوس تشغيل واختار «تطبيق واحد» وحدد اللعبة (أو الشاشة بأكملها).\n٢) افتح اللعبة — تطلع فقاعة AI عائمة.\n٣) دوس الفقاعة وغيّر الجودة والقوة والانعكاسات وانت تلعب. ضغط طويل عليها يوقف التحسين.\n٤) إذا الفقاعة ما طلعت باللعبة (HyperOS): من إعدادات التطبيق فعّل «عرض النوافذ المنبثقة أثناء التشغيل في الخلفية» و«التشغيل التلقائي»، وخلي البطارية «بدون قيود».",
                14, MUTED, false), lp(-1, -2, 6));
        Button appSettings = new Button(this);
        appSettings.setText("فتح إعدادات التطبيق (فقاعة HyperOS)");
        appSettings.setTextSize(14); appSettings.setTextColor(CYAN); appSettings.setAllCaps(false); appSettings.setSingleLine(false);
        appSettings.setBackground(round(0x00000000, STROKE, 16));
        appSettings.setStateListAnimator(null); appSettings.setElevation(0f);
        try{appSettings.setBackgroundTintList(null);}catch(Throwable ignored){}
        appSettings.setPadding(dp(14), dp(10), dp(14), dp(10));
        appSettings.setForeground(ripple(16));
        appSettings.setOnClickListener(v -> {
            try { startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()))); }
            catch (Throwable e) { Toast.makeText(this, "ما كدر يفتح الإعدادات", Toast.LENGTH_LONG).show(); } });
        how.addView(appSettings, lp(-1, -2, 10));
        root.addView(how, lp(-1, -2, 22));

        StringBuilder nb = new StringBuilder(
                "ملاحظة صادقة: هذا تحسين صورة فوري ذكي فوق اللعبة، مو DLSS حقيقي من داخلها.\nلقطة الشاشة أو تسجيل الشاشة ما يبين التحسين (حماية ضد حلقة الالتقاط) — تشوفه بعينك بس.");
        try { // honest AI status on the home screen too, probed from assets
            HashSet<String> assets = new HashSet<>();
            try { String[] mf = getAssets().list("models");
                if (mf != null) for (String f : mf) assets.add("models/" + f);
            } catch (Throwable ignored) {}
            for (AiModels.Spec spec : AiModels.all())
                nb.append("\n").append(AiModels.statusAr(spec,
                        AiModels.probe(spec, assets, false, false)));
        } catch (Throwable ignored) {}
        try { nb.append("\nالإصدار ").append(
                getPackageManager().getPackageInfo(getPackageName(), 0).versionName);
        } catch (Throwable ignored) {}
        TextView note = text(nb.toString(), 12, 0xFF8A96BC, false);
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
            cards[i].setSelected(sel);
            cards[i].setBackground(round(sel ? CARD_SEL : CARD, sel ? STROKE_SEL : STROKE, 18, sel ? 2 : 1));
            // Selection must not be colour-only: a check mark on the title
            // (and "مختار" for TalkBack) says which preset is live.
            if (cardTitles[i] != null) {
                String t = (sel ? "✓ " : "") + PRESETS[i][0];
                if (!t.equals(cardTitles[i].getText().toString())) cardTitles[i].setText(t);
            }
            String cd = PRESETS[i][0] + (sel ? " — مختار — " : " — ") + PRESETS[i][1];
            if (!cd.equals(String.valueOf(cards[i].getContentDescription())))
                cards[i].setContentDescription(cd);
        }
    }

    void paintStatus() {
        if (statusView == null) return;
        boolean overlay = false;
        try { overlay = Settings.canDrawOverlays(this); } catch (Throwable ignored) {}
        int p = Math.max(0, Math.min(PRESETS.length - 1, preset));
        boolean running = CaptureService.isRunning();
        String txt = (overlay ? "● جاهز — إذن الظهور فوق الألعاب مفعّل" : "○ يحتاج إذن الظهور فوق الألعاب")
                + "\nالوضع الحالي: " + PRESETS[p][0]
                + (running ? (CaptureService.statusReason()!=null ? "\n◐ " + CaptureService.statusReason() : CaptureService.hasDrawnFrame() ? (CaptureService.frameAgeSec()>10 ? "\n◐ التحسين بدأ، آخر صورة قبل " + CaptureService.frameAgeSec() + "ث (يمكن اللعبة مخفية أو واقفة)" : "\n● التحسين شغال هسه") : "\n◐ بدأ، بانتظار أول صورة من اللعبة") : "");
        // While running, start no longer "starts": it switches preset and
        // backgrounds the app to the game. Say so on the button, or the
        // jump out of the app reads as being kicked out.
        if (startBtn != null) {
            String label = running ? "▶  تبديل الوضع والرجوع للعبة" : "▶  تشغيل التحسين";
            if (!label.equals(startBtn.getText().toString())) startBtn.setText(label);
        }
        // The 1s status poll must not re-set identical text: statusView is
        // a polite live region, so every setText re-announces to TalkBack
        // and forces a relayout once a second while home is visible.
        if (!txt.equals(statusView.getText().toString())) statusView.setText(txt);
        int col = !overlay ? AMBER : (running && (CaptureService.statusReason()!=null || !CaptureService.hasDrawnFrame() || CaptureService.frameAgeSec()>10) ? AMBER : GREEN); /*round24 green while hidden/black/thermal lied*/
        if (statusView.getCurrentTextColor() != col) statusView.setTextColor(col);
    }

    @Override protected void onPause() {
        resumed = false;
        try { getWindow().getDecorView().removeCallbacks(statusPoll); }
        catch (Throwable ignored) {}
        // Cancel a pending post-start waiter: it exists only to background
        // the app once the bubble is up. If Muhammad leaves and returns
        // before it fires, a surviving waiter would moveTaskToBack() and
        // kick him out of the app he just reopened; clearing starting
        // also keeps the start button alive if the waiter stalled paused.
        // waitRun is only non-null after consent returned, so this cannot
        // clear the guard while a consent/permission dialog is in flight.
        if (waitRun != null) {
            try { getWindow().getDecorView().removeCallbacks(waitRun); }
            catch (Throwable ignored) {}
            // clearing presetApplyPending is safe now: syncPreset() on
            // resume/poll re-derives it from prefs vs the live view
            waitRun = null; starting = false; presetApplyPending = false;
        }
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        try { getWindow().getDecorView().removeCallbacks(statusPoll);
              getWindow().getDecorView().postDelayed(statusPoll, 1000); }
        catch (Throwable ignored) {}
        // preset may have changed from the floating panel while we were
        // away, or a start-wait card tap may never have reached the game
        syncPreset(); paintStatus();
        if (pendingNotif && !starting) { // permission result lost with process: continue
            pendingNotif = false;
            // One pending flow per resume: posting onStartClicked twice
            // (both flags restored after process death) stacked two
            // overlay-settings intents/toasts. The start flow itself
            // re-checks overlay permission, so dropping the flag is safe.
            pendingOverlay = false;
            postStart();
        } else if (pendingOverlay && !starting) { // returned from overlay settings
            pendingOverlay = false;
            boolean granted = false;
            try { granted = Settings.canDrawOverlays(this); } catch (Throwable ignored) {}
            // decor view, not statusView: if buildUi() failed, statusView is
            // detached and View.post() on it would queue forever, silently
            // swallowing the auto-start after granting overlay permission.
            if (granted) postStart();
            else { paintStatus();
                Toast.makeText(this, "ما انعطى إذن الظهور فوق التطبيقات، التحسين ما يشتغل بدونه", Toast.LENGTH_LONG).show(); }
        }
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus || !pendingOverlay || starting) return;
        // HyperOS can show the overlay grant as a dialog OVER this activity:
        // it never pauses, so onResume never fires to clear pendingOverlay
        // or auto-continue. Dismissing that dialog without granting used to
        // leave pendingOverlay set and the start button silently dead (the
        // old hard return in onStartClicked) until the app was recreated.
        // Focus regain is the return signal in that case. On a normal
        // settings trip onResume runs first and clears the flag, so this
        // cannot double-start; if the order ever flipped, whichever runs
        // first clears it and the other no-ops.
        pendingOverlay = false;
        boolean granted = false;
        try { granted = Settings.canDrawOverlays(this); } catch (Throwable ignored) {}
        if (granted) postStart();
        else { paintStatus();
            Toast.makeText(this, "ما انعطى إذن الظهور فوق التطبيقات، التحسين ما يشتغل بدونه", Toast.LENGTH_LONG).show(); }
    }

    /** Posted auto-continue (overlay/notification return) must re-check
     *  lifecycle when it RUNS, not when it was posted: a back press in
     *  between would otherwise launch settings/consent from a finishing
     *  activity. */
    void postStart() { postStartTry(0, 0); }
    void postStartTry(int pauseN, int focusN) { // separate budgets: a >=3s shade/dialog pause consumed the shared counter, leaving zero focus retries on resume
        getWindow().getDecorView().postDelayed(() -> {
            if (isFinishing() || isDestroyed() || starting) return;
            if (!resumed) { if (pauseN < 40) postStartTry(pauseN + 1, focusN); return; } // transient shade/dialog pause killed the auto-continue chain silently (pending flags already cleared); bounded 10s retry, no toast over the game
            // HyperOS focus can arrive after onResume's posted runnable;
            // the pending flag was already cleared, so retry briefly
            // instead of silently losing the auto-start.
            if (hasWindowFocus()) onStartClicked();
            else if (focusN < 12) postStartTry(pauseN, focusN + 1);
            else Toast.makeText(this, "دوس تشغيل حتى يبدأ التحسين", Toast.LENGTH_LONG).show();
        }, pauseN == 0 && focusN == 0 ? 0 : 250);
    }

    void onStartClicked() {
        if (isFinishing() || isDestroyed()) return;
        if (starting) { waitToast(); return; } // double-tap would stack two consent dialogs
        syncPreset(); // panel preset change <1s ago must not be reverted by stale home preset
        try {
            if (CaptureService.isRunningOrStarting() && CaptureService.isPanelBuilding()) {
                waitToast(); paintStatus(); return; // backgrounding mid panel-build: HyperOS rejects panel, bubble-only session
            }
            if (CaptureService.isRunningOrStarting()) { // no second consent: just switch preset
                int p = Math.max(0, Math.min(PRESETS.length - 1, preset));
                if (p == CaptureService.currentPreset()) { // same preset: applyPreset would reset wet slider + clear compare
                    CaptureService.closePanelIfOpen(); paintStatus(); moveTaskToBack(true);
                } else if (CaptureService.applyPreset(p)) {
                    /*round43 preset toast landed ~3.5s over game; panel/home status carries it*/
                    CaptureService.closePanelIfOpen(); paintStatus(); moveTaskToBack(true);
                } else {
                    // Starting/stopping gap: applyPreset had no live view to
                    // switch. Do not claim the switch happened or hide the app.
                    waitToast(); // throttled: rapid taps queue no toast stack
                    paintStatus();
                }
                return;
            }
            if (!Settings.canDrawOverlays(this)) {
                // Only block the rapid double-tap that would stack two
                // settings screens. A tap that reaches here later means the
                // previous trip ended without onResume clearing the flag
                // (HyperOS dialog dismissed): retry, never stay dead.
                if (pendingOverlay
                        && System.currentTimeMillis() - overlayOpenedAt < 2000) { waitToast(); return; }
                Toast.makeText(this, "فعّل «الظهور فوق التطبيقات» وارجع، يشتغل وحده", Toast.LENGTH_LONG).show();
                pendingOverlay = true; overlayOpenedAt = System.currentTimeMillis();
                try {
                    startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:" + getPackageName())));
                } catch (Throwable e) {
                    try { startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); }
                    catch (Throwable e2) { pendingOverlay = false;
                        Toast.makeText(this, "ما كدر يفتح الإعدادات: " + msg(e2), Toast.LENGTH_LONG).show(); }
                }
                return;
            }
            pendingOverlay = false; // granted: a stale flag must not auto-start later
            if (CaptureService.hasSession() && !CaptureService.isRunning()) {
                // Half-dead session bubble/panel would float over the consent
                // picker and cover the single-app choice. Stop it first.
                if (CaptureService.pendingStart) { CaptureService.cancelPending = true; CaptureService.pendingStart = false; }
                CaptureService.requestStop();
            }
            if (Build.VERSION.SDK_INT >= 33
                    && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                       != android.content.pm.PackageManager.PERMISSION_GRANTED
                    && !notifAsked()) {
                // Ask ONCE, capture after the answer: launching both dialogs at
                // once cancels the permission dialog on Android 13+. Re-asking
                // on every start after a denial just puts a dialog between
                // Muhammad and the game each time; the notification is
                // optional (denied only hides it, capture still runs), and he
                // can enable it later in system settings.
                starting = true; pendingNotif = true;
                try { requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 3); return; }
                catch (Throwable ignored) { pendingNotif = false; starting = false; }
            }
            pendingNotif = false; // stale restore (result lost with process)
            startCapture();
        } catch (Throwable e) {
            starting = false;
            Toast.makeText(this, "ما كدر يبدأ: " + msg(e), Toast.LENGTH_LONG).show();
        }
    }

    void startCapture() {
        try {
            MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            if (m == null) { starting = false;
                Toast.makeText(this, "جهازك ما يدعم التقاط الشاشة", Toast.LENGTH_LONG).show(); return; }
            // UserChoice (API 34+): lets Muhammad pick ONE app (Silver Palace)
            // or the whole screen. createConfigForDefaultDisplay forced the
            // whole screen and greyed out the single-app option
            // («لا يتيح التطبيق هذه الميزة»). Below API 34 the system dialog
            // itself decides whether single-app is offered (OEM dependent).
            Intent cap;
            try {
                cap = Build.VERSION.SDK_INT >= 34
                        ? m.createScreenCaptureIntent(
                            android.media.projection.MediaProjectionConfig.createConfigForUserChoice())
                        : m.createScreenCaptureIntent();
            } catch (Throwable userChoiceFailed) {
                // An OEM that rejects the UserChoice config must not make
                // start fail forever: the plain intent still lets the
                // system dialog decide (single-app may still be offered).
                cap = m.createScreenCaptureIntent();
                Toast.makeText(this, "خيار تطبيق واحد ما توفر بهالجهاز — اختار الشاشة كلها", Toast.LENGTH_LONG).show();
            }
            starting = true;
            startActivityForResult(cap, 7);
        } catch (Throwable e) {
            starting = false;
            Toast.makeText(this, "ما كدر يبدأ: " + msg(e), Toast.LENGTH_LONG).show();
        }
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        super.onRequestPermissionsResult(req, perms, res);
        if (req == 3 && pendingNotif) { // capture either way; denied only hides the notification
            try { getSharedPreferences("aigfx", MODE_PRIVATE).edit().putBoolean("notifAsked", true).apply(); } catch (Throwable ignored) {}
            pendingNotif = false; starting = false;
            // Back pressed while the dialog was up: launching the
            // consent dialog from a finishing activity can strand it
            // over the launcher or throw. The answer is recorded above,
            // so the next launch goes straight to capture.
            if (isFinishing() || isDestroyed()) return;
            startCapture();
        }
    }

    @Override protected void onDestroy() {
        if (waitRun != null) try { getWindow().getDecorView().removeCallbacks(waitRun); } catch (Throwable ignored) {}
        // statusPoll reposts itself forever: onPause normally removes it,
        // but a destroy without a preceding pause would leak this activity
        // and keep painting a dead window once a second.
        try { getWindow().getDecorView().removeCallbacks(statusPoll); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != 7) return;
        // The intent below carries the preset as of NOW; only card taps
        // after this point need the waitRun apply. Clearing here also stops
        // a stale flag re-applying the same preset on success, which would
        // reset the restored wet slider to the preset default.
        presetApplyPending = false;
        if (isFinishing() || isDestroyed()) { // left during the dialog:
            starting = false; return; } // do not start FGS from a dead activity
        if (res != RESULT_OK || data == null) {
            starting = false;
            Toast.makeText(this, "ما انعطى إذن الالتقاط، التحسين ما اشتغل", Toast.LENGTH_LONG).show();
            return;
        }
        try {
            Intent i = new Intent(this, CaptureService.class);
            i.putExtra("code", res); i.putExtra("data", data); i.putExtra("preset", preset); i.putExtra("gen", ++CaptureService.latestStartGen);
            CaptureService.startSeen = false; CaptureService.pendingStart = true; CaptureService.pendingStartMs = System.currentTimeMillis(); CaptureService.cancelPending = false; // waiter tells delivery from give-up; stop can cancel pre-delivery
            starting = true; // recreated activity: restore the start-wait guard or preset taps in the wait are dropped
            startForegroundService(i); // minSdk 26
            /*round43 start toast landed in game after waiter backgrounds; bubble is the signal*/
            // Stay foreground until the bubble actually exists: backgrounding
            // first can suppress overlay windows on HyperOS (separate
            // background pop-up permission) and hides fail-start errors.
            final int[] tries={0};
            if (waitRun != null) // never leave a previous waiter queued
                getWindow().getDecorView().removeCallbacks(waitRun);
            waitRun=()->{
                // isRunning turns true ~60ms before the deferred panel
                // addView; backgrounding in that gap makes HyperOS reject
                // the panel as a background pop-up (bubble-only session).
                if (CaptureService.cancelPending) { waitRun=null; starting=false; presetApplyPending=false; paintStatus(); return; }
                if (CaptureService.isRunning() && !CaptureService.isPanelBuilding()) { waitRun=null; starting=false;
                    if (presetApplyPending) { presetApplyPending=false;
                        try { if (preset != CaptureService.currentPreset()) CaptureService.applyPreset(preset); } catch (Throwable ignored) {} } // same preset re-apply reset wet/compare
                    moveTaskToBack(true); return; }
                ++tries[0];
                // Fail fast only once the start intent was DELIVERED and
                // the service still gave up (failStart toast shown,
                // nothing starting): do not keep the start button dead
                // for the full 3s. Before delivery (startSeen false) a
                // slow HyperOS FGS hand-off is not a failure — the old
                // 5-try grace gave up there, re-enabled start, and a
                // second tap stacked a second consent dialog while the
                // first session was still coming up.
                // 30-try exit also needs delivery: slow HyperOS FGS >3s
                // re-enabled start and stacked a second consent dialog.
                // Hard cap 300 tries (30s) so a never-delivered start
                // cannot leave the start button dead forever.
                if (tries[0]>=300 || (tries[0]>=30 && CaptureService.startSeen && !CaptureService.isPanelBuilding()) || (CaptureService.startSeen
                        && !CaptureService.isRunningOrStarting() && !CaptureService.isPanelBuilding())) { // delivered+gave-up/external stop: exit now, not after 0.6s dead start button
                    waitRun=null; starting=false; presetApplyPending=false; if(tries[0]>=300){if(CaptureService.pendingStart)CaptureService.cancelPending=true;
                        if(!CaptureService.isRunning())try{Toast.makeText(MainActivity.this,"ما بدأ التحسين، دوس تشغيل مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}} /*round24 panel-building >30s toasted failure while running*/ // 30s never-delivered timeout was silent
                    CaptureService.pendingStart=false; paintStatus(); return; }
                getWindow().getDecorView().postDelayed(waitRun,100); };
            getWindow().getDecorView().postDelayed(waitRun,100);
        } catch (Throwable e) {
            starting = false; CaptureService.pendingStart = false;
            Toast.makeText(this, "ما كدر يشتغل: " + msg(e), Toast.LENGTH_LONG).show();
        }
    }
}

