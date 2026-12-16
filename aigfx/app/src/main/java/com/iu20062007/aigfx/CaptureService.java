package com.iu20062007.aigfx;
import android.app.*;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
public class CaptureService extends Service {
    // volatile: surface-ready arrives on the GL thread, teardown on the main thread
    volatile MediaProjection proj; volatile VirtualDisplay vd; WindowManager wm; volatile EnhanceView view;
    Button bubble; TextView panelStatus; volatile boolean vdFailed; volatile android.view.Surface boundSurface; boolean staleToastShown,staleRebindTried; long lastStaleRebindMs; /*round56*/ /*round40*/ float dens=2f; SeekBar wetBar; LinearLayout panel; Button[] qBtns;
    Switch compareSw,charSw,buildSw,plantSw; volatile boolean compareOff;
    WindowManager.LayoutParams viewParams,bubbleParams,panelParams; ScrollView panelScroll;
    // capW/capH = capture-content size (single-app task may resize it);
    // dispW/dispH = physical display size. They must stay separate: using
    // the content size to clamp the bubble/panel traps them in part of the
    // screen after a same-aspect single-app resize (e.g. 1080p -> 720p).
    volatile int capW,capH,capDpi,dispW,dispH;
    int bubbleSize=130,panelWanted=560,panelMaxH=1200;
    volatile int sessionGen,lastStartId; boolean scaleInitDone;
    // single-app content visibility: 0 unknown (whole screen / pre-API34),
    // 1 visible, 2 hidden (task minimised: frames stop, overlay must hide)
    volatile int contentState;
    // Visibility callback fires for whole-screen too (API34+), so it does
    // NOT prove single-app: proven only by a hidden transition or a
    // content size/aspect differing from the display. Ghost suppression
    // and the 60s stale cap key off this, not contentState.
    volatile boolean singleAppProven;
    // Last single-app content size reported, kept even when its aspect
    // does not match the CURRENT display: on rotation the content-resize
    // callback can arrive before the display metrics swap, and dropping
    // it there left capture stuck at the old orientation's aspect (the
    // display listener then refused to touch capW/capH because
    // contentState!=0). adoptContentSize() re-checks it on every
    // display change. Main thread only (both callbacks post to main).
    int contentW,contentH;
    // overlayUp mirrors the last successfully committed overlay alpha
    // (>0). The FPS listener runs on the GL thread and must know the
    // overlay is currently hidden (stale/hidden-content) so a resumed
    // frame at the same FPS value still posts the alpha restore instead
    // of being throttled away as "nothing changed".
    volatile boolean overlayUp;
    // Last holder fixed size actually applied (main thread only):
    // setFixedSize with the same size still requests layout and can
    // re-trigger surfaceChanged -> FBO realloc -> a visible flicker,
    // and resizeCapture() is called from many paths that often land on
    // the size already in effect.
    int lastHolderW,lastHolderH;
    android.hardware.display.DisplayManager.DisplayListener dispL;
    android.os.PowerManager.OnThermalStatusChangedListener thermL;
    MediaProjection.Callback projCb;
    // drawnFrame = first frame actually drawn + reported by EnhanceView,
    // NOT merely captured: capture frames can arrive while drawing fails
    // (shader/program error), and raising overlay alpha then would put a
    // black translucent sheet over the game while the watchdog passed.
    volatile boolean destroyed,stopping,drawnFrame; volatile float overlayAlpha=0.79f; volatile int lastCapW,lastCapH,lastCapDpi; int watchdogTries,overlayFalseCount,detachedCount,resizeFailCount,alphaFailCount,panelFailCount,geoFailCount; /*round52 window-layout failures were silent/unbounded*/ long alphaCapToastMs; Button showBtn; volatile int lastFpsVal=-1; volatile long lastFpsPostMs; long lastStaleToastMs;
    // Probe-driven fail-open (main thread): blackCapture = sustained
    // near-black frames (secure/DRM content: enhancement would be a
    // dark sheet over a working game); misaligned = single-app
    // content bounds offset from centred letterbox (split-screen /
    // floating window: fullscreen overlay cannot align, so hide it
    // rather than paint enhancement over the wrong rectangle).
    volatile boolean blackCapture,misaligned,geometryMisaligned; int geoOverrideW,geoOverrideH,failToken,failStopToken,probeGen,failRescues; volatile long failRescueMs; /*round51*/ /*round49*/ /*round45*/ /*round38*/ boolean blackToastShown,misalignToastShown;
    boolean manualHidden; /*round55 manual dead-probe hide labelled game-blocks-capture*/ int blackCount,misalignCount,alignCount,blackRecover; int fullBoundsCount; /*round54*/ long blackSinceMs;
    // Whole-screen capture includes our own bubble/panel (they are not
    // FLAG_SECURE, by design, or they would record as black boxes).
    // Closing the panel or dragging the bubble on a static scene left
    // that captured panel/bubble ghost painted by the overlay at the
    // old spot until the game produced another frame (up to the 10s
    // stale hide). Suppress the overlay after such a UI move until a
    // NEW capture frame is drawn (lastFrameMs advances); single-app
    // capture never contains our windows, so contentState!=0 skips it.
    // Main thread only, like every overlayWant() caller.
    int uiDragCount; long uiDragSinceMs; boolean bubbleDragCounted; boolean panelDragCounted; /*round48 expiry cross-decrement*/ int surfaceExtends; /*round44*/ long panelExemptSinceMs; /*round43*/ /*round42 drag alpha0 undone by FPS/stale restore*/ volatile boolean suppressGhost; long ghostFrameMs,ghostDeadlineMs,ghostSinceMs; /*round51*/ int ghostTries; boolean ghostFromPanel;
    boolean uiMovedWhileHidden; long bubbleDownMs; volatile boolean probeFreshNeeded; long lastForceRebindMs; volatile long probeFreshDeadlineMs; long sessionStartMs; long previewUntilMs; volatile boolean currentSurfaceDrawn; volatile long surfaceReadyMs; long visibleSinceMs; volatile boolean surfaceRecoveryTried; /*round35 cross-thread stale reads delayed alpha/recovery*/
    // Compare/thermal hidden stops probes (heat), so black/misalign state can go stale while hidden: on recovery hold alpha until a fresh probe (deadline fallback for a static scene), counters primed so one dark/misaligned sample trips immediately.
    void grantPreview(long ms){ previewUntilMs=Math.max(previewUntilMs,System.currentTimeMillis()+ms); /*round41 grant raised ghost not-before, discarded legit post-move frame to 700ms/3s deadline*/ /*round38 grant lowered not-before, in-flight ghost frame ended suppression*/ } /*interaction grants preview visibility only; lastFrameMs stays real capture time so dead capture cannot be disguised by slider drags*/
    void resetRecoveryClocks(){ long now=System.currentTimeMillis(); lastWatchdogMs=now; /*round44 re-arm without stamp: gap misread as sleep, toast/stop +45s*/ surfaceReadyMs=now; surfaceRecoveryTried=false; watchdogTries=0; if(!drawnFrame&&!destroyed&&!stopping){mainH.removeCallbacks(watchdog);mainH.postDelayed(watchdog,45000);} } /*round38 deliberate-pause recovery reset tries but watchdog fired within 6s, toast in game*/ /*round32 recovery toggles reset visibleSinceMs, alpha escalation starved at 0.10 = nothing changed*/ /*round25 deliberate-pause exit kept old tries: next watchdog tick stopped session instead of fresh first-frame window*/ /*round20 deliberate-pause recovery kept stale surface/heartbeat clocks: first stale tick after >45s pause stopped healthy session*/
    void needFreshProbe(){ boolean alreadyFresh=probeFreshNeeded&&System.currentTimeMillis()<probeFreshDeadlineMs; if(!alreadyFresh)resetRecoveryClocks(); if(!alreadyFresh){probeGen++;if(view!=null)view.probeGen=probeGen;} /*round45 queued stale probe report cleared fresh state*/ if(drawnFrame)adoptContentSize(); if(alreadyFresh){probeGen++;if(view!=null){view.probeGen=probeGen;view.discardProbe=true;view.forceProbe=true;} probeFreshDeadlineMs=System.currentTimeMillis()+1800; final long pfDl2=probeFreshDeadlineMs; mainH.postDelayed(()->{if(!destroyed&&!stopping&&probeFreshNeeded&&probeFreshDeadlineMs==pfDl2){probeFreshNeeded=false;if(drawnFrame&&contentState!=2)setOverlayAlpha(overlayWantNow());}},1850); if(!blackCapture)blackCount=Math.max(blackCount,1); if(!misaligned)misalignCount=Math.max(misalignCount,2); if(view!=null)view.poke();return;} /*round48 coalesced call accepted probe rendered before second transition: black/offset sheet 1.5-2.25s*/ probeFreshNeeded=true; probeFreshDeadlineMs=System.currentTimeMillis()+1800; if(view!=null){view.discardProbe=true;view.forceProbe=true;view.poke();} /*round45 hidden first frame never started probe*/ /*round44 stale pending probe cleared fresh flag + restored alpha unprobed*/ /*round43 recovery blanked alpha 0.75-0.9s waiting normal probe cadence; flag before poke so probe report cannot clear a not-yet-set flag*/ final long pfDl=probeFreshDeadlineMs; mainH.postDelayed(()->{if(!destroyed&&!stopping&&probeFreshNeeded&&probeFreshDeadlineMs==pfDl){probeFreshNeeded=false;if(drawnFrame&&contentState!=2)setOverlayAlpha(overlayWantNow());}},1850); /*round29 deadline restore waited up to 5s hidden cadence tick*/ if(!blackCapture)blackCount=Math.max(blackCount,1); if(!misaligned)misalignCount=Math.max(misalignCount,2); }
    boolean strengthOff(){ return view!=null&&view.strength<=0.08f; } /*round55 strength 5-8pct: ~0.1-4/255 at full 131 fetches/px + lagged sheet*/ /*round51 strength 2-4pct displayed lagged exact-copy sheet, shader bypass already at 0.04*/ // strength 0 left a lagged exact-copy sheet at alpha ~0.75: 75%-weight double edge + full-res heat for zero enhancement; hide like compare
    void reconcileRenderHidden(){ if(view!=null){boolean wasHidden=view.renderHidden; view.renderHidden=vdFailed||blackCapture||misaligned||compareOff||strengthOff()||view.thermalFactor<=0f||overlayAlpha<=0.02f||contentState==2; /*round17 hidden content still ran full passes if frames flowed*/ /*alpha cap ~0: invisible enhancement, passes pure heat*/ view.probeWhileHidden=(blackCapture||misaligned)&&!view.probeFailed /*round56 dead probe burned full passes 1.33Hz alpha0 forever*/&&contentState!=2 /*round51 hidden single-app probe results discarded, pure heat over other apps*/&&!compareOff&&!strengthOff()&&view.thermalFactor>0f&&overlayAlpha>0.02f&&!vdFailed; /*probes during deliberate pause burned full passes; recovery needFreshProbe re-enables*/ if(wasHidden&&!view.renderHidden)view.poke(); /*round26 black/misalign/geometry/vdFailed recovery raised alpha over transparent surface, static scene invisible until movement*/} }
    volatile long hiddenSinceMs; boolean hiddenToastShown; long lastThermalToastMs; long lastStaleTickMs,lastWatchdogMs; int staleTickCount; boolean screenOffSeen; /*round28*/
    float overlayWant(){ if(probeFreshNeeded&&System.currentTimeMillis()>=probeFreshDeadlineMs)probeFreshNeeded=false; // expiry was staleCheck-only (5s cadence while hidden): returning to a static scene kept enhancement off up to ~5s after the deadline
        return vdFailed||compareOff||strengthOff()||blackCapture||misaligned||(probeFreshNeeded&&drawnFrame) /*round49 probe cannot run pre-first-frame: alpha0 reopened HyperOS surface deferral*/
        ||suppressGhost||(uiDragCount>0&&drawnFrame&&!singleAppProven)||contentState==2 /*round42*/
        ||(view!=null&&view.thermalFactor<=0f)?0f:overlayAlpha; }
    float overlayWantNow(){ if(drawnFrame&&view!=null&&System.currentTimeMillis()>previewUntilMs
        &&System.currentTimeMillis()-view.lastFrameMs>((contentState==1&&singleAppProven)?180000:60000))return 0f; /*round40 align stale cap*/ /*round27 fullscreen single-app never proven, static pause menu stale-hid at 60s exact nothing-changed*/ /*non-interaction restores flashed frozen sheet up to ~1s on stale static scene*/
        return overlayWant(); }
    final Runnable ghostCheck=new Runnable(){public void run(){
        if(destroyed||stopping||view==null){suppressGhost=false;return;}
        if((view.lastFrameMs>ghostFrameMs&&System.currentTimeMillis()-ghostSinceMs>=400 /*round51 in-flight pre-move frame drawn >100ms later ended suppression, ghost stayed static*/) ||System.currentTimeMillis()>=ghostDeadlineMs){ suppressGhost=false;
            if(drawnFrame&&contentState!=2)setOverlayAlpha(overlayWantNow()); }
        else if(++ghostTries<90) mainH.postDelayed(this,34);
        else { suppressGhost=false; // static scene ~3s: stable order wins, enhancement must not stay off forever after panel close
            if(drawnFrame&&contentState!=2)setOverlayAlpha(overlayWantNow()); }
    }};
    void suppressGhostAfterUiMove(boolean fromPanel){
        if(singleAppProven||view==null) return; if(!drawnFrame){uiMovedWhileHidden=true;return;} /*round38 UI move while loading left ghost on first static frame*/
        if(compareOff||blackCapture||misaligned||strengthOff()||contentState==2||overlayAlpha<=0.02f||(view!=null&&view.thermalFactor<=0f)){uiMovedWhileHidden=true;return;} /*probeFresh excluded: recovery paths call needFreshProbe first, deferring on it would loop forever*/ // any hidden reason (compare/black/thermal/strength/probe/content): recovery must suppress then, else captured bubble ghost at old spot; deadline expiring while still hidden left ghost on thermal/strength recovery
        suppressGhost=true; ghostFromPanel=fromPanel; ghostSinceMs=System.currentTimeMillis(); /*round51*/
        ghostFrameMs=Math.max(view.lastFrameMs,System.currentTimeMillis()+100); ghostTries=0; /*round38 in-flight pre-move frame ended suppression, ghost stayed*/
        // Fullscreen single-app is never "proven" (content==display), yet
        // its capture never contains our windows: a long blank on a static
        // pause menu read as enhancement vanishing. Whole-screen panel
        // removal produces a compositor frame well within 700ms; if none
        // arrives it was single-app static and there is no ghost.
        ghostDeadlineMs=System.currentTimeMillis()+(contentState==1?700:3000); /*300ms: whole-screen visible (unproven, same state as fullscreen single-app) ghost returned before compositor frame; 700 still short on static pause*/
        setOverlayAlpha(0f);
        mainH.removeCallbacks(ghostCheck);
        mainH.postDelayed(ghostCheck,34); }
    void onProbe(float[] s){ // main thread, ~1/s from EnhanceView
        if(destroyed||stopping||s==null||s.length<7)return; if(contentState==2)return; /*round50 hidden probe rendered stale pre-hide frame, consumed fresh-probe + cleared black state; quick return restored alpha unprobed (black/offset sheet). Flag/deadline + return cadence probe decide*/ if(s.length>=9&&(int)s[8]!=probeGen)return; /*round45*/
        boolean wasProbeFresh=probeFreshNeeded; probeFreshNeeded=false;
        float mean=s[0],bright=s[1]; float dark=s.length>=8?s[7]:0f;
        boolean panelOpen=panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE;
        // Whole-screen capture contains our non-secure bubble/panel:
        // bubble bright fraction alone defeated mean/bright trip, panel
        // defeated recovery. Near-black fraction trips (bubble <1% of
        // samples); while panel open in unproven mode, hold black state.
        float uiFrac=0f; if(panelOpen&&!singleAppProven&&dispW>0&&dispH>0&&panelParams!=null){int ph=panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH;uiFrac=Math.min(0.3f, /*round56 unproven includes fullscreen single-app panel NOT captured: 0.8 cap black threshold 35pct dark, rainy street tripped alpha0 diagnosing; 0.3 keeps >=69pct near-black*/(float)panelParams.width*ph/((float)dispW*dispH)+(float)bubbleSize*bubbleSize/((float)dispW*dispH));} /*round55 panel in whole-screen capture: dark could never reach 98.5pct, black sheet + status working while diagnosing*/
        if(dark>=0.985f*(1f-uiFrac)&&contentState!=2){ /*hidden black stale: return fresh-probes*/ /*panel bright area >1.5% samples, so trip is safe even panel-open; holding it left black sheet indefinitely in fullscreen single-app*/ /*secure/DRM is ~exactly 0; 98.5% near-black is black even with bubble*/
            ++blackCount;blackRecover=0;misalignCount=0;alignCount=0;
            if(blackCount>=2&&!blackCapture){ blackCapture=true; blackSinceMs=System.currentTimeMillis(); // fail open fast: do not dim a working game ~3s first
                reconcileRenderHidden(); setOverlayAlpha(0f); }
            if(blackCount>=25&&blackCapture) /*round39 long black loading false toast*/{ /*12 probes ~9s: black loading/cutscene must not toast*/
                if(!blackToastShown&&!compareOff){blackToastShown=true;
                    try{Toast.makeText(this,"اللعبة تمنع الالتقاط (صورة سوداء) — التحسين مخفي حتى ترجع الصورة",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}} } }
        else if(panelOpen&&!singleAppProven&&blackCapture){ /*hold recovery: whole-screen panel brightness could fake recovery*/ }
        else { blackCount=0;
            // recovery: bright scene at once, or 2 consecutive probes below
            // trip line (94-98.5% near-black dark area was stuck forever)
            if(blackCapture&&((dark<0.5f&&mean>0.02f)||(System.currentTimeMillis()-blackSinceMs>3000&&((dark<0.94f&&(mean>0.006f||bright>0.008f))||++blackRecover>=3)))) /*round40 black loading blanked first ~3.2s in-game; strong-bright bypasses dwell*/{ /*min 3s dwell + 3-probe recovery: dark rainy scene at threshold toggled alpha every ~1.5s*/
                blackRecover=0;blackCapture=false;manualHidden=false;blackToastShown=false;misalignCount=Math.max(misalignCount,2); /*round41 black->split offset sheet ~1.5s*/ resetRecoveryClocks();grantPreview(30000);reconcileRenderHidden(); /*round50 static-frame recovery flashed alpha one stale tick then re-hid (geometry recovery already granted)*/
                if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}
                else if(drawnFrame)setOverlayAlpha(overlayWant());}
            else if(!blackCapture)blackRecover=0; }
        // misalignment only meaningful for single-app content whose
        // aspect differs from the display; whole-screen fills by def.
        if(wasProbeFresh&&drawnFrame&&contentState!=2&&!compareOff)setOverlayAlpha(overlayWant());
        if(!singleAppProven||contentState!=1||contentW<=0||contentH<=0||dispW<=0||dispH<=0)return;
        float ca=(float)contentW/contentH,da=(float)dispW/dispH;
        if(Math.abs(ca-da)/da<0.02f){ misalignCount=0;alignCount=0;
            if(misaligned&&!geometryMisaligned){misaligned=false;misalignToastShown=false;resetRecoveryClocks();grantPreview(30000);reconcileRenderHidden(); /*round50*/
                if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else if(drawnFrame)setOverlayAlpha(overlayWant());} return; }
        if(blackCapture)return; // single-app capture excludes our panel: bounds do not lie while it is open (whole-screen never reaches here)
        float l=s[2],b=s[3],r=s[4],t=s[5],outside=s[6];
        float area=Math.max(0.01f,(r-l)*(t-b));
        // trust bounds only with near-black bars + a lit interior:
        // a merely dark scene must never read as misalignment
        if(outside>0.005f||mean/area<0.03f||area>0.92f){misalignCount=0;alignCount=0; if(!(area>0.92f&&l<=0.02f&&r>=0.98f&&b<=0.02f&&t>=0.98f))fullBoundsCount=0; /*round55 stale count cleared misalignment on one later probe, not 2 consecutive*/ if(area>0.92f&&l<=0.02f&&r>=0.98f&&b<=0.02f&&t>=0.98f&&(misaligned||geometryMisaligned)&&++fullBoundsCount>=2){fullBoundsCount=0;misaligned=false;geometryMisaligned=false;misalignToastShown=false;geoOverrideW=contentW;geoOverrideH=contentH;resetRecoveryClocks();grantPreview(30000);reconcileRenderHidden();if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else if(drawnFrame)setOverlayAlpha(overlayWant());} /*round54 lost resize callback: fullscreen bounds never cleared sticky misalign alpha0*/ else if(area<=0.92f)fullBoundsCount=0; return;}
        float expW=Math.min(1f,ca/da),expH=Math.min(1f,da/ca); if(area<0.35f*expW*expH){misalignCount=0;alignCount=0;return;} /*round41 loading logo/pause rect false-tripped primed misalign, alpha0+toast in fullscreen game*/
        float expL=(1f-expW)/2f,expB=(1f-expH)/2f;
        float diff=Math.max(Math.max(Math.abs(l-expL),Math.abs(b-expB)),
            Math.max(Math.abs(r-expL-expW),Math.abs(t-expB-expH)));
        if(diff>0.06f){ alignCount=0;
            if(geoOverrideW!=0){misalignCount=0;}else if(++misalignCount>=3&&!misaligned){ misaligned=true; /*round39 manual geometry recovery re-tripped by probe*/
                reconcileRenderHidden(); setOverlayAlpha(0f);
                if(!misalignToastShown){misalignToastShown=true;
                    try{Toast.makeText(this,"الشاشة منقسمة/نافذة عائمة — التحسين مخفي حتى ترجع اللعبة ملء الشاشة",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}} } }
        else if(diff<=0.03f){ misalignCount=0;
            if(misaligned&&!geometryMisaligned&&++alignCount>=2){misaligned=false;
                misalignToastShown=false;alignCount=0;resetRecoveryClocks();grantPreview(30000);reconcileRenderHidden(); /*round50*/
                if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else if(drawnFrame)setOverlayAlpha(overlayWant());} }
        else {misalignCount=0;alignCount=0;} }
    // vdCreating/pendingSurface are generation-tagged and only touched
    // under synchronized(this): a create still in flight for the previous
    // session must neither block nor be clobbered by the next session's
    // surface-ready (stop->start race), or the new projection could get
    // two VirtualDisplays (throws on Android 14+) or none at all.
    boolean vdCreating; int vdCreatingGen=-1,pendingGen=-1; android.view.Surface pendingSurface;
    // Panel is built in a posted task AFTER the bubble is added and its
    // touch listener installed (see startInternal): building ~60 views
    // synchronously before the bubble's first draw left a black square
    // that ignored presses while the main thread was busy.
    boolean panelBuilding,pendingPanelOpen; Runnable panelBuildTask,pendingResize;
    // Capture binder work (createVirtualDisplay/setSurface/resize) runs
    // on this worker, never on main (ANR/frozen bubble) or the GL thread
    // (stalled first frame). Created lazily, quit in onDestroy; a
    // stop->start restart on the same service object reuses it.
    android.os.HandlerThread captureThread; android.os.Handler captureH;
    synchronized android.os.Handler captureWorker(){
        if(destroyed) return null;
        if(captureH==null){ captureThread=new android.os.HandlerThread("aigfx-capture");
            captureThread.start(); captureH=new android.os.Handler(captureThread.getLooper()); }
        return captureH; }
    final android.os.Handler mainH=new android.os.Handler(android.os.Looper.getMainLooper());
    // stopSelf(startId): a plain stopSelf() also kills a newer start
    // command already queued in the system (stop pressed while a fresh
    // consent intent is in flight). With the id, that newer start runs
    // startInternal instead, which tears this session down and restarts.
    // Cleanup runs NOW, not only in onDestroy: every caller is on the
    // main thread, and leaving windows/capture/proj alive until the
    // system got round to onDestroy meant a stop press (or watchdog /
    // fail path) could leave the bubble, a frozen overlay and live
    // capture running as a zombie. cleanup() is idempotent, removes
    // the windows before its binder calls, and a queued newer start
    // still lands in startInternal's cleanup-then-fresh path.
    void stopSession(){ stopping=true; cleanup(); stopping=true;
        stopSelf(lastStartId); }
    // Capture-scale slider: vd.resize is a binder call + SurfaceTexture
    // realloc; firing it on every SeekBar tick froze the panel while
    // dragging. Debounce; the first (construction) call applies at once
    // so a saved scale is honoured from the first frame.
    // True while a debounced scale resize is queued: staleCheck's
    // failed-resize retry must not defeat the debounce mid-drag and
    // force a vd.resize (binder + realloc) once a second while the
    // slider is still moving. Volatile: resizeCapture also runs on
    // the capture worker, which clears it.
    volatile boolean resizeDebouncePending;
    final Runnable captureResizeDebounce=new Runnable(){public void run(){
        resizeDebouncePending=false;
        if(!destroyed&&!stopping) resizeCapture(); }};
    boolean overlayGranted(){ // explicit false only: a throwing OEM check
        try{return android.provider.Settings.canDrawOverlays(this);} // must
        catch(Throwable e){return true;} } // not kill a working session
    // Main thread only. FPS label fades with the overlay: a frozen
    // "AI 60 FPS" left over another app is as misleading as the frame.
    void setOverlayAlpha(float a){
        if(!Float.isFinite(a))return; /*round52 NaN alpha diff-check always false, stuck low forever*/
        if(wm==null) return;
        if(vdFailed||stopping)a=0f; /*round23 pre-drawn floor re-raised 0.10 over fail-open*/
        if(drawnFrame&&!currentSurfaceDrawn)a=Math.min(a,(view!=null&&view.eglAlphaOk&&surfaceReadyMs>0&&System.currentTimeMillis()-surfaceReadyMs>8000)?0.35f:0.10f); /*round25 recreated surface hard 0.10 forever if composition deferred at 0.10; bounded 0.35 pulse after 8s only with EGL alpha proven*/
        if(!currentSurfaceDrawn&&!drawnFrame&&!stopping&&!vdFailed){float capA=(view!=null&&view.eglAlphaOk)?overlayAlpha:(sessionStartMs>0)?(System.currentTimeMillis()-Math.max(sessionStartMs,visibleSinceMs)>8000? /*round28 escalation from game-visible, not consent*/(view!=null&&view.cachedSurface==null?overlayAlpha:Math.min(0.35f,overlayAlpha)):System.currentTimeMillis()-Math.max(sessionStartMs,visibleSinceMs)>4000?Math.min(0.35f,overlayAlpha):Math.min(0.10f,overlayAlpha)):Math.min(0.10f,overlayAlpha) /*round25 bound surface + unproven EGL alpha was permanent 0.10 cap; bounded pulse, full only with no surface (no dark-sheet risk)*/; /*round21 alpha 0.10 circular gate: HyperOS deferring surface at 0.10 meant EGL proof never arrived; escalate only with no surface drawn, no dark-sheet risk*/ float wantA=overlayWant(); a=(a<=0f)?0f:(wantA>0f?Math.max(Math.min(a,capA),Math.min(wantA,capA)):Math.min(a,capA)); /*round27 screen-off setOverlayAlpha(0) re-raised to full pre-first-frame*/} /*round20 EGL alpha-0 fallback clear is opaque black: full-alpha floor was a dark sheet until first frame; cap 0.10 until alpha config proven, stale tick raises after*/
        // Commit params.alpha only on a successful update: mutating it
        // before a throwing updateViewLayout made the diff check above
        // believe the target was reached, so a transient failure left
        // the overlay stuck invisible (or stuck frozen-visible) forever
        // with no retry from staleCheck/fps callbacks.
        if(view!=null&&viewParams!=null&&Math.abs(viewParams.alpha-a)>0.001f /*1% residual sheet / effect loss*/){
            float old=viewParams.alpha; viewParams.alpha=a;
            try{wm.updateViewLayout(view,viewParams); overlayUp=a>0.01f; alphaFailCount=0;}
            catch(Throwable e){viewParams.alpha=old; android.util.Log.e("aigfx","overlay alpha update failed",e);
              if(++alphaFailCount>=10&&!stopping){alphaFailCount=0; final int gen=sessionGen; /*round26 sync stop inside setOverlayAlpha nulled view/showBtn, callers then NPE-crashed; deferred gen-tagged stop*/ mainH.post(()->{if(gen==sessionGen&&!stopping&&!destroyed){try{Toast.makeText(this,"ما كدر يظهر التحسين، وقّفته — شغّله مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession();}}); } } }
        else if(view!=null&&viewParams!=null){overlayUp=viewParams.alpha>0.01f; alphaFailCount=0;} /*round25 failures separated by no-op calls accumulated toward stop*/
}
    // Panel show/hide owns window alpha too: a GONE panel window left at
    // alpha 0.98 must never count toward Android 12+ combined obscuring
    // opacity over the game area it covers (view 0.79 + panel 0.98 would
    // block game touches on that whole rectangle while nothing is drawn
    // there). Hidden = alpha 0, shown = 0.98, committed only on success
    // so a failed update is retried on the next toggle.
    // Bubble/panel y clamp with system-bar/gesture margins: dispH is
    // the REAL display height (bars included), so clamping to [0,dispH]
    // let both windows drag partly under the status/nav bars, where
    // touches compete with the system and read as a dead press.
    // Panel x is a RIGHT-edge distance (Gravity.RIGHT): keep the same
    // 16dp gesture margin the bubble has on BOTH sides, else dragging
    // the panel flush to an edge puts its title/close under the system
    // back-gesture strip (dead press).
    int clampPanelX(int x,int width){
        int mx=Math.round(16*dens);
        return Math.max(mx,Math.min(Math.max(mx,dispW-width-mx),x)); }
    int clampWinY(int y,int height){
        int top=Math.round(28*dens),bottom=Math.round(24*dens);
        int max=Math.max(top,dispH-bottom-height);
        return Math.max(top,Math.min(max,y)); }
    void geoFailToast(){ if(++geoFailCount==10||geoFailCount%60==0)try{Toast.makeText(this,"تغيّر حجم الشاشة وما كدر يضبط النوافذ — إذا الصورة ممدودة شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} } /*round52 rotation layout failure retried silently forever, status claimed working*/
    void clearPanelDragCount(){if(panelDragCounted){panelDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);}} /*round54*/
    void setPanelVisible(boolean show){
        if(panelScroll==null) return;
        if(show&&panelScroll.getVisibility()!=android.view.View.VISIBLE)panelScroll.scrollTo(0,0); // reopen at top: stop/close/title visible
        boolean wasVisible=panelScroll.getVisibility()
            ==android.view.View.VISIBLE;
        // Position + alpha in ONE updateViewLayout: the old two-step
        // version did two binder relayouts per tap and could leave the
        // panel moved-but-invisible (or visible at the old spot) when
        // only the second call failed. Commit all fields only on
        // success so staleCheck can retry a failed toggle.
        if(wm!=null&&panelParams!=null){
            int px=panelParams.x,py=panelParams.y;
            if(show){
                // never open offscreen or under the bubble after drags/rotation
                px=clampPanelX(px,panelParams.width);
                int ph0=panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH;
                py=clampWinY(py,ph0);
                if(bubbleParams!=null){
                    // px and bubbleParams.x are distances from the RIGHT
                    // edge (Gravity.RIGHT): panel spans
                    // [dispW-px-width, dispW-px], bubble
                    // [dispW-bx-size, dispW-bx]. Overlap iff px<bx+size
                    // and px+width>bx.
                    boolean underBubble=py<bubbleParams.y+bubbleSize&&py+panelMaxH>bubbleParams.y
                        &&px<bubbleParams.x+bubbleSize&&px+panelParams.width>bubbleParams.x;
                    if(underBubble||py>=Math.max(0,dispH-240)){
                        py=clampWinY(bubbleParams.y+bubbleSize+12,panelMaxH);
                        px=clampPanelX(bubbleParams.x,panelParams.width);
                        // Landscape: panelMaxH ~85% of height, so below-bubble
                        // py clamps back up and the panel (added after the
                        // bubble, z-above it) covers the bubble entirely --
                        // it looks vanished and long-press stop is unreachable.
                        // If it still overlaps vertically, shift sideways away
                        // from the bubble (px/bx are right-edge distances).
                        if(py<bubbleParams.y+bubbleSize&&py+panelMaxH>bubbleParams.y){
                            int bx=bubbleParams.x;
                            if(bx+bubbleSize+12+panelParams.width<=dispW)
                                px=bx+bubbleSize+12; // panel left of bubble
                            else if(bx-panelParams.width-12>=0)
                                px=bx-panelParams.width-12; // panel right of bubble
                            else // portrait lower-middle bubble: neither side fits, panel opened over it; use opposite vertical half
                                py=bubbleParams.y<dispH/2?clampWinY(dispH,panelMaxH):clampWinY(0,panelMaxH);
                            px=clampPanelX(px,panelParams.width); } } } }
            int oldX=panelParams.x,oldY=panelParams.y,oldFlags=panelParams.flags;
            float oldA=panelParams.alpha;
            panelParams.x=px; panelParams.y=py; panelParams.alpha=show?0.98f:0f;
            // Hidden panel must also be NOT_TOUCHABLE, not merely GONE +
            // alpha 0: whether a GONE root view's window still owns an
            // input region is OEM-dependent, and a hidden panel rectangle
            // silently eating game touches reads as "presses fail /
            // frozen" exactly where the panel last was.
            if(show)panelParams.flags&=~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            else panelParams.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            panelScroll.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);
            try{wm.updateViewLayout(panelScroll,panelParams);panelFailCount=0;}
            catch(Throwable e){panelParams.x=oldX;panelParams.y=oldY;panelParams.alpha=oldA;
                panelParams.flags=oldFlags;
                // Roll visibility back BOTH ways: a failed hide used to
                // leave the panel GONE with alpha 0.98 + touchable
                // params -- an invisible rectangle eating game touches
                // until staleCheck's retry happened to succeed. A
                // still-visible panel the user can tap close on again
                // is the consistent pre-toggle state.
                panelScroll.setVisibility(wasVisible
                    ?android.view.View.VISIBLE:android.view.View.GONE);
                if(++panelFailCount>=3){panelFailCount=0; /*round52 repeated panel layout failure = silent dead bubble tap forever*/
                    if(show&&panelBuildTask!=null&&!stopping&&!destroyed){
                        try{wm.removeView(panelScroll);}catch(Throwable ignored){}
                        panelScroll=null;panelStatus=null;showBtn=null;panelParams=null;panel=null;wetBar=null;qBtns=null;
                        if(panelDragCounted){panelDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);} /*round53 rebuild during panel drag leaked counter: alpha0 60s*/
                        compareSw=null;charSw=null;buildSw=null;plantSw=null;flushSliderPersists();sliderReg.clear();
                        panelBuilding=true;pendingPanelOpen=true;mainH.post(panelBuildTask);
                        try{Toast.makeText(this,"نافذة الخيارات تعلّقت، دا أعيد بناءها",Toast.LENGTH_SHORT).show();}catch(Throwable ignored){}
                        if(bubble!=null)bubble.setContentDescription("فتح خيارات تحسين الجرافك — ضغط طويل يوقف التحسين");
                        return; /*round53 P0: fell through to panelScroll.getVisibility() NPE, bubble tap crashed app*/
                    } else try{Toast.makeText(this,"نافذة الخيارات ما تستجيب — ضغط طويل على الفقاعة يوقف التحسين",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} } } }
        else panelScroll.setVisibility(show?android.view.View.VISIBLE:android.view.View.GONE);
        // Whole-screen ghost: closing the panel must not leave its
        // captured copy painted over a static game; reopening clears
        // the suppression (ghost is under the panel) and restores the
        // preview alpha at once instead of waiting for staleCheck.
        boolean nowVisible=panelScroll.getVisibility()
            ==android.view.View.VISIBLE;
        if(nowVisible&&showBtn!=null)showBtn.setVisibility((contentState==2||geometryMisaligned||misaligned||(view!=null&&view.probeFailed))?android.view.View.VISIBLE:android.view.View.GONE); /*round53 black+dead probe zombie*/ /*round38 panel open hid geometry recovery*/ /*round25 reopen inside game: recovery button lagged up to 5s stale cadence*/
        if(nowVisible&&suppressGhost&&ghostFromPanel){ suppressGhost=false;
            mainH.removeCallbacks(ghostCheck); }
        if(nowVisible&&!wasVisible&&drawnFrame&&contentState!=2&&view!=null){ if(suppressGhost)grantPreview(30000); /*round26 ghost restore hit stale alpha0*/ else {
            // preview grant on the open TRANSITION only: staleCheck's
            // per-second reconcile re-calling setPanelVisible(open)
            // refreshed lastFrameMs every tick, so a dead capture's
            // frozen frame never hit the 30s panel-open stale cap
            grantPreview(30000);
            setOverlayAlpha(overlayWant()); } }
        else if(wasVisible&&!nowVisible){ if(drawnFrame&&contentState!=2)grantPreview(30000); /*round26 close on static menu past stale cap vanished effect*/ suppressGhostAfterUiMove(true); }
        // Label from ACTUAL visibility: a failed show rolls back to GONE,
        // and labelling that "close" lies to TalkBack users.
        if(bubble!=null) bubble.setContentDescription(
            panelScroll.getVisibility()==android.view.View.VISIBLE
            ?"إغلاق خيارات تحسين الجرافك — ضغط طويل يوقف التحسين":"فتح خيارات تحسين الجرافك — ضغط طويل يوقف التحسين"); }
    final Runnable staleCheck=new Runnable(){public void run(){ try{ staleBody(); }catch(Throwable e){android.util.Log.e("aigfx","staleCheck",e);} finally{ if(!destroyed&&!stopping)mainH.postDelayed(this,(contentState==2&&drawnFrame)?2000:1000 /*round29 5s hidden cadence vs 2.5s frame-freshness: static return missed ~50pct, exact v16 symptom; 2s guarantees tick in window*/); } }
      void staleBody(){
        if(destroyed||stopping) return;
        staleTickCount++;
        {long nowTick=System.currentTimeMillis(); long tickGap=lastStaleTickMs>0?nowTick-lastStaleTickMs:0; lastStaleTickMs=nowTick;
         boolean interactive=true; try{android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE); if(pm!=null)interactive=pm.isInteractive();}catch(Throwable ignored){}
         if(!interactive){screenOffSeen=true;setOverlayAlpha(0f); return;} /*round28 ticks during sleep defeated wake gap*/ /*round23 screen-off: no heartbeat/stale stops against pre-sleep clocks*/
         if(tickGap>10000||screenOffSeen){screenOffSeen=false; /*round28 wake reset regardless tick gap*/ /*round23 wake: overdue tick killed healthy session before surface recreation raced it*/
            if(hiddenSinceMs>0)hiddenSinceMs+=tickGap; if(visibleSinceMs>0)visibleSinceMs+=tickGap; /*round33 wake over-escalated alpha*/ sessionStartMs+=tickGap;
            resetRecoveryClocks(); watchdogTries=0; grantPreview(15000); if(drawnFrame)visibleSinceMs=System.currentTimeMillis(); if(contentState==2&&hiddenSinceMs>0)hiddenSinceMs=System.currentTimeMillis(); /*round38 wake reset undrawn alpha escalation to 0.10 + hidden caps expired from screen-off time*/ /*round37 wake heartbeat stopped session before fresh frame chance*/
            if(drawnFrame){setOverlayAlpha(0f);needFreshProbe(); grantPreview(60000);} /*round34 wake raised pre-sleep frozen sheet until probe deadline*/
            if(view!=null)view.poke(); return; }}
        // Overlay permission revoked mid-session: Android removes our
        // windows, so no bubble escape hatch remains while capture keeps
        // running. Stop cleanly instead of zombifying.
        if(!overlayGranted()){ if(++overlayFalseCount>=3){
            try{Toast.makeText(CaptureService.this,"انلغى إذن الظهور فوق التطبيقات، انوقف التحسين",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
            stopSession(); return; } }
        else overlayFalseCount=0;
        // Windows removed by system (permission revoke+regrant race, OEM
        // suppression) leave fields non-null but nothing on screen: bubble
        // press-dead forever. Debounced like revoke count, then stop clean.
        if(panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE&&!panelScroll.isAttachedToWindow()){ try{panelScroll.setVisibility(android.view.View.GONE);}catch(Throwable ignored){} if(panelParams!=null){panelParams.alpha=0f;panelParams.flags|=WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;} } /*round54 detached panel reconcile loop toast spam*/ // system-removed panel stayed logically open; next tap rebuilds
        if((bubble!=null&&!bubble.isAttachedToWindow())
                ||(view!=null&&!view.isAttachedToWindow())){
            if(++detachedCount>=3){
                try{Toast.makeText(CaptureService.this,"اختفت نافذة التحسين، انوقف — شغّله مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
                stopSession(); return; } }
        else detachedCount=0;
        // Benchmark overlay half (~1 Hz here): without this recordOverlay
        // had no caller and the AI gate could never pass as shipped.
        // Only while frames are actually being drawn recently: a pre-first
        // -frame or paused-menu 0 would poison minFps for the session.
        if(panelScroll==null&&panelDragCounted){panelDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);if(uiDragCount==0&&drawnFrame&&contentState!=2)setOverlayAlpha(overlayWant());} /*round53 panel rebuilt mid-drag leaked counter*/
        reconcileRenderHidden();
        if(view!=null&&view.renderHidden){lastFpsVal=-1;if(bubble!=null&&!"AI".contentEquals(bubble.getText())&&!"AI\nحرارة".contentEquals(bubble.getText())&&!(contentState==2&&hiddenToastShown /*round40 working dot preserved while alpha0 hidden*/&&"AI\n؟".contentEquals(bubble.getText())))bubble.setText(view.thermalFactor<=0f?"AI\nحرارة":"AI");} /*round31 stuck-hidden badge erased next tick*/ /*frozen FPS while enhancement hidden read as working*/
        if(view!=null&&!currentSurfaceDrawn)setOverlayAlpha(drawnFrame?overlayWant():Math.max(overlayWant(),Math.min(0.02f,overlayAlpha))) /*round27 deliberate-hide floor was 10pct sheet, comment said 2pct*/; /*round22 drawn session surface recreate: 0.10 floor defeated fail-open hidden/black/compare, frozen sheet over other apps*/ /*pre-first-frame alpha reconcile: any alpha drop before first draw (hidden single-app/compare/thermal) re-created v16 circular lock if HyperOS defers alpha-0 surface; 0.02 floor is transparent clear / 2% copy, under touch cap*/
        adoptContentSize(); /*round48 lost shrink callback never re-ran geometry gate: same-aspect split permanent double edges; round27 lost resize alpha0*/
        if(showBtn!=null)showBtn.setVisibility((contentState==2||geometryMisaligned||misaligned||(view!=null&&view.probeFailed))?android.view.View.VISIBLE:android.view.View.GONE); /*round53*/ /*round37 geometry misalign permanent zombie, manual recovery*/
        if(panelStatus!=null&&panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE&&view!=null){
            long frameAgeS=drawnFrame?Math.max(0,(System.currentTimeMillis()-view.lastFrameMs)/1000):0;
            String why=vdFailed?"مخفي: انقطع الالتقاط":view.cachedSurface==null?"بانتظار سطح الصورة":vd==null?"بانتظار بدء الالتقاط":boundSurface==null||!boundSurface.isValid()?"بانتظار ربط الالتقاط"
              :blackCapture?(manualHidden?"مخفي: أخفيته يدوياً — دوس الزر فوق حتى يرجع":!singleAppProven?"مخفي: صورة سوداء — سكّر اللوحة حتى يعيد الفحص":"مخفي: اللعبة تمنع الالتقاط") /*round25 black recovery held while panel open unproven, status gave no hint*/:misaligned?"مخفي: نافذة منقسمة/عائمة"
              :compareOff?"مطفي: المقارنة شغالة":strengthOff()?"مطفي: القوة قريبة من صفر"
              :view.thermalFactor<=0f?"مطفي مؤقتاً: حرارة عالية":overlayAlpha<=0.02f?"مخفي: الجهاز مخلي الشفافية صفر"
              :contentState==2?"مخفي: اللعبة مو ظاهرة — إذا انت داخلها دوس «أنا داخل اللعبة» فوق": /*round30 v16 wording*/view.probeFailed?"شغال: فحص الصورة متعطل (الأسود/الانقسام ما ينكشف)"
              :!drawnFrame?"بانتظار أول صورة من اللعبة ("+Math.max(0,(System.currentTimeMillis()-sessionStartMs)/1000)+"ث)"
              :drawnFrame&&!currentSurfaceDrawn?"مخفي لحظة: إعادة إنشاء سطح الصورة":uiDragCount>0&&!singleAppProven?"مخفي لحظة: سحب الفقاعة/اللوحة":suppressGhost||probeFreshNeeded?"مخفي لحظة: فحص الصورة":frameAgeS>((contentState==1&&singleAppProven)?180:60)&&System.currentTimeMillis()>previewUntilMs?"مخفي: الصورة واقفة":frameAgeS>10?"شغال: معاينة آخر صورة (الصورة واقفة)":overlayUp?"شغال":"مخفي مؤقتاً";
            {String st="الحالة: "+why+" • قوة "+Math.round(view.strength*100)+"% • حرارة "
              +Math.round(view.thermalFactor*100)+"%"+(lastFpsVal>=0?" • "+lastFpsVal+" FPS":"")
              +" • شفافية "+Math.round((viewParams!=null?viewParams.alpha:overlayAlpha)*100)+"% • دقة "+Math.round(view.captureScale*100)+"%"
              +" • جودة "+(view.qualityTier>=2?"HQ":view.qualityTier==1?"MQ":"LQ")+(contentW>0&&dispW>0?" • محتوى "+contentW+"×"+contentH+"/"+dispW+"×"+dispH:"")+(singleAppProven?" • تطبيق واحد":"")+(drawnFrame?" • آخر صورة قبل "+Math.max(0,(System.currentTimeMillis()-view.lastFrameMs)/1000)+"ث":""); if(!st.contentEquals(panelStatus.getText()))panelStatus.setText(st);} /*alpha/capture/age explain nothing-changed; equality avoids 1Hz layout*/ }
        if(contentState==2&&view!=null&&hiddenSinceMs>0&&view.lastFrameMs>hiddenSinceMs+100 /*round40 quick hide/show static return stuck hidden*/&&System.currentTimeMillis()-hiddenSinceMs>2000&&System.currentTimeMillis()-view.lastFrameMs<4000 /*round33 quick hide/show static return frame before hide+2s missed resurrection forever*/) /*round28 stray frame frozen sheet 180s*/ /*round19: pre-drawn stuck-hidden had no recovery; static return frame missed 2.5s freshness vs 5s tick ~50%*/{contentState=1;reconcileRenderHidden();hiddenSinceMs=0;hiddenToastShown=false;watchdogTries=0;visibleSinceMs=System.currentTimeMillis();needFreshProbe();grantPreview(60000);if(drawnFrame&&!currentSurfaceDrawn)forceRebind(); /*round21 static return sat alpha 0.10 for 15s*/ if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else setOverlayAlpha(overlayWant());} /*round18 P0 circular lock: renderHidden stops f>0 reports, so frameProven could never fire; fresh lastFrameMs (stamped hidden) sustained past hide+2s proves content flowing*/
        if(contentState==2){ if(!currentSurfaceDrawn){surfaceReadyMs=System.currentTimeMillis();surfaceRecoveryTried=false;} /*recovery clock paused hidden: opening game after >45s stopped session instantly*/ if(hiddenSinceMs==0)hiddenSinceMs=System.currentTimeMillis();
            else if(drawnFrame&&System.currentTimeMillis()-hiddenSinceMs>1800000){ // drawn session hidden 30min: bubble+projection floated forever (10min cap was undrawn-only)
                try{Toast.makeText(CaptureService.this,"اللعبة مخفية من زمان، انوقف التحسين — شغّله من ترجع لها",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
                stopSession(); return; }
            else if(!hiddenToastShown&&System.currentTimeMillis()-hiddenSinceMs>(drawnFrame?15000:35000)){ /*round36 never-drawn = game still loading, 15s toast fired in-game; drawn-then-hidden keeps 15s stuck pointer*/
                hiddenToastShown=true; if(bubble!=null)bubble.setText("AI\n؟"); /*round30 stuck-hidden static: alpha 0.02 forever, only panel button recovers and nothing pointed to it*/
                try{Toast.makeText(CaptureService.this,"إذا انت داخل اللعبة والتحسين ما يبين، دوس فقاعة AI وبعدين «أنا داخل اللعبة»",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} } }
        else {hiddenSinceMs=0;hiddenToastShown=false;}
        if(view!=null&&drawnFrame&&lastFpsVal>=0&&!view.renderHidden&&overlayUp
                &&System.currentTimeMillis()-view.lastFrameMs<2000){ // hidden overlay = no GPU load: bench must not pass on it
            view.detailEngine.bench.recordOverlay(lastFpsVal,view.thermalFactor);
            view.depthEngine.bench.recordOverlay(lastFpsVal,view.thermalFactor); }
        // reconcile a failed panel alpha update (invisible touch-eating panel)
        if(panelScroll!=null&&panelParams!=null&&panelScroll.isAttachedToWindow()){ /*round54 detached reconcile threw+toast every ~3s forever*/
            boolean open=panelScroll.getVisibility()==android.view.View.VISIBLE;
            boolean touchable=(panelParams.flags
                &WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)==0;
            if(Math.abs(panelParams.alpha-(open?0.98f:0f))>0.01f||touchable!=open)
                setPanelVisible(open); }
        // Reconcile failed rotation updates (params rolled back in the
        // display listener): a transient updateViewLayout failure used
        // to leave the overlay at the old orientation's size (stretched
        // enhancement) or the bubble offscreen (no escape hatch) for
        // the whole session. Only on mismatch, so no per-second binder
        // traffic in the healthy case; commit only on success.
        if(wm!=null&&dispW>0&&dispH>0){
            if(view!=null&&viewParams!=null
                    &&(viewParams.width!=dispW||viewParams.height!=dispH)){
                int ow=viewParams.width,oh=viewParams.height;
                viewParams.width=dispW;viewParams.height=dispH;
                try{wm.updateViewLayout(view,viewParams);geoFailCount=0;}
                catch(Throwable e){viewParams.width=ow;viewParams.height=oh;geoFailToast();} }
            if(bubble!=null&&bubbleParams!=null
                    &&(bubbleParams.width!=bubbleSize||bubbleParams.height!=bubbleSize
                    ||bubbleParams.x<Math.round(16*dens)||bubbleParams.y<clampWinY(0,bubbleSize)
                    ||bubbleParams.x>Math.max(Math.round(16*dens),dispW-bubbleSize-Math.round(16*dens))
                    ||bubbleParams.y>clampWinY(dispH,bubbleSize))){
                int ow=bubbleParams.width,oh=bubbleParams.height;
                int ox=bubbleParams.x,oy=bubbleParams.y;
                bubbleParams.width=bubbleSize;bubbleParams.height=bubbleSize;
                {int mx=Math.round(16*dens);bubbleParams.x=Math.max(mx,Math.min(Math.max(mx,dispW-bubbleSize-mx),ox));}
                bubbleParams.y=clampWinY(oy,bubbleSize);
                try{wm.updateViewLayout(bubble,bubbleParams);geoFailCount=0;}
                catch(Throwable e){bubbleParams.width=ow;bubbleParams.height=oh;geoFailToast();
                    bubbleParams.x=ox;bubbleParams.y=oy;} }
            // Panel geometry was never retried: a failed rotation update
            // rolled params back to landscape x, leaving an open panel
            // fully offscreen in portrait -- first bubble tap then hid
            // the invisible panel and read as a dead press.
            if(panelScroll!=null&&panelParams!=null&&panelScroll.isAttachedToWindow()){ /*round55 detached panel rotation: throw+toast every tick*/
                int tw=Math.min(panelWanted,Math.max(280,dispW-Math.round(32*dens))) /*16dp margins both sides: dispW-24 let panel extend offscreen-left on narrow/high-density*/;
                if(panelParams.width!=tw||panelParams.x<0
                        ||panelParams.x>Math.max(0,dispW-tw)
                        ||panelParams.y<clampWinY(0,panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH)||panelParams.y>clampWinY(dispH,panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH)){
                    int ow=panelParams.width,ox=panelParams.x,oy=panelParams.y;
                    panelParams.width=tw;
                    panelParams.x=clampPanelX(ox,tw);
                    panelParams.y=clampWinY(oy,panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH);
                    panelScroll.requestLayout();
                    try{wm.updateViewLayout(panelScroll,panelParams);geoFailCount=0;}
                    catch(Throwable e){panelParams.width=ow;panelParams.x=ox;panelParams.y=oy;geoFailToast();} } } }
        // Retry a failed capture/holder resize: vd.resize failure
        // zeroes lastCap and holder failure leaves lastHolder at the
        // old size, but nothing re-triggered resizeCapture until the
        // next scale/rotation/content event -- capture stayed at the
        // wrong size/aspect meanwhile. resizeCapture dedups both, so
        // this only fires while a resize is genuinely outstanding;
        // the debounce guard keeps it from forcing vd.resize mid-drag.
        if(view!=null&&!resizeDebouncePending){
            int[] cs=captureSize();
            if(cs[0]!=lastHolderW||cs[1]!=lastHolderH||(vd!=null&&(lastCapW==0||lastCapDpi!=captureDpi()))) /*round24 VD DPI stale after density change*/
                resizeCapture(); }
        // If capture frames stop (game minimised, single-app task hidden,
        // SurfaceTexture abandoned) the last enhanced frame would sit frozen
        // over the game. Hide the overlay until fresh frames return; the
        // bubble/panel stay alive so Muhammad can always stop it. While the
        // panel is open keep the last frame visible: slider changes poke a
        // redraw of it, and hiding it makes static-scene preview impossible.
        if(!drawnFrame&&view!=null){boolean deliberateHidden=compareOff||strengthOff()||blackCapture||misaligned||contentState==2||overlayAlpha<=0.02f||vdFailed||view.thermalFactor<=0f; boolean hiddenOnly=contentState==2&&!compareOff&&!strengthOff()&&!blackCapture&&!misaligned&&overlayAlpha>0.02f&&!vdFailed&&view.thermalFactor>0f; /*round23 stuck-hidden+no-surface defeated alpha escalation: v16 symptom via two failures*/ if(!deliberateHidden||view.lastFrameMs==0||staleTickCount%5==0)view.poke(); if(!deliberateHidden||hiddenOnly)view.renotifySurface(); long nowMs=System.currentTimeMillis(); if(!deliberateHidden&&nowMs-sessionStartMs>8000&&nowMs-lastForceRebindMs>15000&&vd!=null&&view.cachedSurface!=null&&view.cachedSurface.isValid()){lastForceRebindMs=nowMs;forceRebind();} /*round20 renotify/rebind churned every 1s/15s during deliberate pauses*/ /*retry: single-shot marked before success could no-op on slow VD/static consumed frame, then no rebind until 45s watchdog*/ /*visible content, no frame 8s: rebind producer, not 45s open-game toast*/ /*poke even if visibility falsely hidden: alpha gate keeps it invisible, surface creation must not wait on that signal*/
            if(!deliberateHidden)setOverlayAlpha(overlayWant()); /*round21 escalation needs stale tick; initial 0.10 otherwise stuck*/ else if(hiddenOnly)setOverlayAlpha(Math.min(0.02f,overlayAlpha)); /*round33 hidden escalation full alpha over launcher*/ /*round23 choke caps via escalated capA while no surface; surface-ready posts alpha back down if still hidden*/ if(bubble!=null&&System.currentTimeMillis()-sessionStartMs>6000&&view.thermalFactor>0f&&!view.renderHidden&&!"AI\n…".contentEquals(bubble.getText()))bubble.setText("AI\n…"); /*round23 label flipped AI/AI… 1Hz pre-drawn render-hidden*/}
        if(android.os.Build.VERSION.SDK_INT>=31){try{android.hardware.input.InputManager im=(android.hardware.input.InputManager)getSystemService(INPUT_SERVICE);
          if(im!=null){float capRaw=im.getMaximumObscuringOpacityForTouch(); float cap=Float.isFinite(capRaw)?Math.max(0f,Math.min(0.75f,capRaw-0.01f)):overlayAlpha; /*round52 NaN cap stuck alpha/status/compensation, never recovered*/ /*0.75: alphaComp 1.33<1.35 cap fully compensates, 5x touch margin vs 0.79, less lag ghost*/
            if(cap<overlayAlpha||Math.abs(cap-overlayAlpha)>0.02f||(overlayAlpha<=0.02f)!=(cap<=0.02f)){ /*round26 cap 0.01->0.03 stranded <=0.02 deliberate-hidden forever*/ /*decrease immediate: hysteresis left alpha above touch cap, game dropped presses*/boolean wasAlphaHidden=overlayAlpha<=0.02f;float prevCap=overlayAlpha;overlayAlpha=cap; if(prevCap>=0.6f&&cap<0.6f&&System.currentTimeMillis()-alphaCapToastMs>60000){alphaCapToastMs=System.currentTimeMillis();try{Toast.makeText(CaptureService.this,cap<=0.02f?"الجهاز مخلي شفافية التحسين صفر، ما راح يبين":"الجهاز قلّل شفافية التحسين، راح يبين أضعف",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}} /*round24 mid-session cap drop read as nothing-changed*/if(view!=null)view.overlayAlpha=cap;reconcileRenderHidden();if(wasAlphaHidden&&cap>0.02f){needFreshProbe();if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}if(drawnFrame)grantPreview(60000);if(view!=null)view.poke();} /*static scene: alpha rose over transparent clear, invisible until movement; probe state stale while hidden*/ if(contentState!=2)setOverlayAlpha(drawnFrame?overlayWant():Math.max(overlayWant(),Math.min(0.02f,overlayAlpha))); /*round35 cap change pre-first-frame applied up to 1s late: touches dropped / alpha stuck floor*/}}}catch(Throwable ignored){}} /*cap sampled once: transient low reading made effect invisible all session*/
        if(drawnFrame&&view!=null){
            if(!currentSurfaceDrawn&&contentState!=2&&surfaceReadyMs>0&&!compareOff&&!strengthOff()&&view.thermalFactor>0f&&!blackCapture&&!misaligned&&overlayAlpha>0.02f&&!vdFailed){
              long surfAge=System.currentTimeMillis()-surfaceReadyMs;
              if(surfAge>3000&&System.currentTimeMillis()-lastForceRebindMs>10000){lastForceRebindMs=System.currentTimeMillis();view.poke();forceRebind();} /*round53 recreated surface static alpha 0.10/0.35 until 15s*/
              if(surfAge>15000&&!surfaceRecoveryTried){surfaceRecoveryTried=true;view.poke();forceRebind();}
              else if(surfAge>45000){try{Toast.makeText(CaptureService.this,"انقطعت صورة الالتقاط بعد إعادة إنشاء السطح، شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession(); return;} } /*bounded recovery, not indefinite zombie; static visible game gets 45s + renotify*/
            if(boundSurface!=null&&!boundSurface.isValid()&&(compareOff||strengthOff()||view.thermalFactor<=0f||blackCapture||misaligned||overlayAlpha<=0.02f)){surfaceReadyMs=System.currentTimeMillis();surfaceRecoveryTried=false;} /*round26 fresh recovery window on pause exit*/
            if(vd!=null&&boundSurface!=null&&!boundSurface.isValid()&&System.currentTimeMillis()-view.lastFrameMs>10000&&contentState!=2&&!compareOff&&!strengthOff()&&view.thermalFactor>0f&&!blackCapture&&!misaligned&&overlayAlpha>0.02f&&!vdFailed){ /*round26 deliberate pause (thermal cool) killed by invalid bound surface, neighbours exempt*/
              if(!surfaceRecoveryTried){surfaceRecoveryTried=true;surfaceReadyMs=System.currentTimeMillis();view.poke();forceRebind();}
              else if(System.currentTimeMillis()-surfaceReadyMs>45000&&System.currentTimeMillis()-visibleSinceMs>45000){try{Toast.makeText(CaptureService.this,"انقطعت صورة الالتقاط، شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession(); return;} }
            // Ghost suppression ends once a real new frame was drawn
            // (ghostCheck normally beats this 1s tick to it).
            if(suppressGhost&&view.lastFrameMs>ghostFrameMs&&System.currentTimeMillis()-ghostSinceMs>=400) /*round51*/
                suppressGhost=false;
            long age=System.currentTimeMillis()-view.lastFrameMs;
            if(age>10000&&contentState!=2&&!compareOff&&!strengthOff()&&view.thermalFactor>0f&&!blackCapture&&!misaligned&&overlayAlpha>0.02f&&!vdFailed){
              long drawAge=System.currentTimeMillis()-view.lastDrawMs;
              if(drawAge>12000&&System.currentTimeMillis()-visibleSinceMs>12000&&(currentSurfaceDrawn||System.currentTimeMillis()-surfaceReadyMs>45000)){ /*round50 heartbeat killed recreated-surface session ~12s, before its 15s rebind/45s recovery path*/try{Toast.makeText(CaptureService.this,"توقفت صورة التحسين، شغّله مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession(); return;}
              if(drawAge>2000)view.poke(); } /*static menu: poke redraw advances heartbeat; stalled GL thread does not, frozen sheet bounded ~12s not 60-180s zombie*/
            // Known-visible single-app task: a static pause menu produces
            // no frames and must not make enhancement disappear. Unknown
            // (whole-screen) gets 10s before hiding a possibly-dead frame.
            boolean panelOpen=panelScroll!=null
                &&panelScroll.getVisibility()==android.view.View.VISIBLE;
            // exemptions are capped: a dead capture must not leave a frozen
            // frame up forever just because the panel is open (30s preview)
            // or the single-app task claims visible (60s static menu)
            if(probeFreshNeeded&&System.currentTimeMillis()>=probeFreshDeadlineMs)probeFreshNeeded=false; // static scene: no probe is coming, do not hide enhancement forever
            if(uiDragCount>0&&uiDragSinceMs>0&&System.currentTimeMillis()-uiDragSinceMs>60000){uiDragCount=0;bubbleDragCounted=false;panelDragCounted=false;} /*round55 expiry after setOverlayAlpha restored alpha a tick late on static scene*/
            boolean stale=age>((contentState==1&&singleAppProven)?180000:60000) /*round40 whole-screen unproven got 180s frozen cap*/ /*round27 visible static menu*/&&System.currentTimeMillis()>previewUntilMs; /*proven-visible single-app: visibility+onStop+black-probe are authoritative; 60s hid enhancement on pause menus against stable order*/
            float want=stale?0f:overlayWant(); // compare/black/misaligned/content-hidden all fail open at alpha 0 (true before / real game, no dark or offset sheet)
            setOverlayAlpha(want);
            if(age>2500&&bubble!=null){lastFpsVal=-1;boolean keepDot=want>0f&&overlayUp&&view.thermalFactor>0f&&contentState!=2; /*round43 static menu lost FPS/dot after 2.5s while enhanced frame still up 60/180s, read as not started*/ String bt=view.thermalFactor<=0f?"AI\nحرارة":keepDot?"AI\n•":"AI"; if(!bt.contentEquals(bubble.getText())&&!(contentState==2&&hiddenToastShown&&"AI\n؟".contentEquals(bubble.getText())))bubble.setText(bt);}
            if(age<2500){staleToastShown=false;staleRebindTried=false;lastStaleToastMs=0;lastStaleRebindMs=0;} if(age>20000&&(!staleRebindTried||System.currentTimeMillis()-lastStaleRebindMs>60000) /*round56 one failed rebind alpha0 zombie forever; retry 60s*/&&!(contentState==1&&singleAppProven) /*round49 static proven single-app rebound every ~20s forever*/ /*round44 panel-open stall never rebound while diagnosing*/&&contentState!=2&&!compareOff&&!strengthOff()&&!blackCapture&&!misaligned&&!vdFailed){staleRebindTried=true;lastStaleRebindMs=System.currentTimeMillis();forceRebind();} /*round40 capture stall frozen sheet up to 180s, no rebind recovery*/
            else if(stale&&!panelOpen&&contentState!=2&&!suppressGhost&&!staleToastShown&&overlayWant()>0f){ /*round44 stale toast over open panel*/ /*round34 toast fired during compare/strength0/thermal/black deliberate-off, wrong advice + consumed genuine toast*/ // once per stale episode: repeating every 30s forever on a static menu was pure nagging, advice wrong for a pause screen
                // Any content state, not just unknown: single-app stale-hide
                // was silent, so enhancement vanishing on a static menu (or
                // dead capture) was indistinguishable from a bug.
                staleToastShown=true; lastStaleToastMs=System.currentTimeMillis(); view.poke();
                try{Toast.makeText(CaptureService.this,"الصورة واقفة — إذا ما رجعت، وقّف التحسين من فقاعة AI وشغّله مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} } }
        } };
    final Runnable watchdog=new Runnable(){public void run(){
        {long nowW=System.currentTimeMillis(); long gapW=lastWatchdogMs>0?nowW-lastWatchdogMs:0; lastWatchdogMs=nowW; if((gapW>75000||screenOffSeen)&&!destroyed&&!stopping&&!drawnFrame){watchdogTries=0; resetRecoveryClocks(); return; /*round38 reset re-arms, explicit post queued twice*/}} /*round23 sleep counted toward watchdog tries/stop*/
        // Require a DRAWN frame: captured-but-never-drawn (GL failure)
        // is a broken session, not a working one with invisible output.
        if(destroyed||stopping||drawnFrame) return;
        // Single-app task still hidden: Muhammad has not opened the game
        // yet. That is not a broken capture, so keep waiting (bubble and
        // notification remain as the way out) instead of killing the
        // session before he reaches the game.
        if(contentState==2&&hiddenSinceMs>0&&System.currentTimeMillis()-hiddenSinceMs>600000){ try{Toast.makeText(CaptureService.this,"اللعبة مو ظاهرة للنظام من زمان، انوقف التحسين — إذا انت داخلها شغّله ودوس «أنا داخل اللعبة»",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession(); return; }
        {boolean inter=true; try{android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE); if(pm!=null)inter=pm.isInteractive();}catch(Throwable ignored){} if(!inter){screenOffSeen=true; if(contentState!=2){mainH.postDelayed(this,6000); return;}} /*round28*/} /*round26 screen-off watchdog counted tries/toasted/stopped*/
        {boolean panelVis=panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE; if(!panelVis)panelExemptSinceMs=0; else if(panelExemptSinceMs==0)panelExemptSinceMs=System.currentTimeMillis(); if((panelVis&&System.currentTimeMillis()-panelExemptSinceMs<600000)||compareOff||strengthOff()||blackCapture /*round39 panel configuring killed session; round43 panel exemption was indefinite, dead capture zombie while diagnosing*/||misaligned||overlayAlpha<=0.02f||(view!=null&&view.thermalFactor<=0f)){ mainH.postDelayed(this,6000); return; }} // round20 black/misaligned fail-open pre-drawn got open-game toasts + stop at ~135s inside the game; deliberate pause is not dead capture
        if(contentState==2){ // selected app never opened: do not float forever silently
            if(hiddenSinceMs>0&&System.currentTimeMillis()-hiddenSinceMs>600000){
                try{Toast.makeText(CaptureService.this,"اللعبة مو ظاهرة للنظام من زمان، انوقف التحسين — إذا انت داخلها شغّله ودوس «أنا داخل اللعبة»",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
                stopSession(); return; }
            mainH.postDelayed(this,6000); return; }
        if(++watchdogTries<3){ // slow game load / still navigating: warn, don't kill
            try{String stage=view==null||view.cachedSurface==null?"ما انخلق سطح الصورة بعد — انتظر لحظة أو شغّل التحسين مرة ثانية":vd==null?"ما بدأ الالتقاط بعد — شغّل التحسين مرة ثانية":boundSurface==null||!boundSurface.isValid()?"ما ارتبط الالتقاط بالسطح بعد — شغّل التحسين مرة ثانية":"ما وصلت صورة اللعبة للتحسين — الالتقاط عالق، إذا اخترت تطبيق واحد جرّب الشاشة كلها" /*round30 said open game while in it*/; if(!(contentState==1&&boundSurface!=null&&boundSurface.isValid()))Toast.makeText(CaptureService.this,stage,Toast.LENGTH_LONG).show(); /*round40 watchdog toast inside loading game, bubble/panel already show waiting*/}catch(Throwable ignored){} /*round23 stage-named toast diagnoses nothing-changed from his video*/
            mainH.postDelayed(this,45000); return; }
        android.util.Log.e("aigfx","no capture frame, stopping");
        try{Toast.makeText(CaptureService.this,"ما وصلت صورة الالتقاط، جرّب مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
        stopSession(); } };
    // Bubble long-press must fire while held, not only on release: a user
    // holding a frozen-looking bubble expects it to stop under his finger.
    final Runnable bubbleLongPress=()->{ long bd=bubbleDownMs;bubbleDownMs=0; if(bd>0&&android.os.SystemClock.uptimeMillis()-bd>1600)return; /*round29 main stall >300ms during hold (panel build) made long-press dead while held; UP queued before timer still removes it*/ /*overdue timer after main freeze stopped session under released finger; UP event-time fallback still handles genuine hold*/ if(!destroyed&&!stopping&&bubble!=null){
        try{bubble.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);}catch(Throwable ignored){}
        try{Toast.makeText(this,"انوقف التحسين",Toast.LENGTH_SHORT).show();}catch(Throwable ignored){}
        if(pendingStart){cancelPending=true;pendingStart=false;} // user stop also cancels a granted-but-undelivered restart
        stopSession(); } };
    static volatile boolean running; static volatile boolean starting; static volatile CaptureService instance;
    // Set when a start intent is actually DELIVERED to onStartCommand.
    // MainActivity resets it before startForegroundService and its
    // post-consent waiter only fails fast once this is true: before
    // delivery, "not running or starting" means HyperOS is still
    // delivering the intent, not that the service gave up, and giving
    // up there re-enabled the start button for a second consent dialog
    // while the first session was still on its way up.
    static volatile boolean startSeen;
    static volatile boolean pendingStart; static volatile boolean cancelPending; static volatile long pendingStartMs;
    static volatile int latestStartGen; long panelAutoOpenMs; // generation-tagged granted starts: a delayed OLD intent must not build with its stale token after a newer consent // granted start not yet delivered: stop must cancel it, start must not stack consent
    static boolean isRunning(){ CaptureService s=instance;
        // detached windows = no escape hatch, not running
        return running&&s!=null&&s.view!=null&&s.bubble!=null&&s.proj!=null&&s.bubble.isAttachedToWindow()&&s.view.isAttachedToWindow()&&!s.vdFailed&&!s.stopping&&!s.destroyed; }
    // Preset the live view is actually showing (-1 = none), so the home
    // screen can detect a selection that never reached the game (card tap
    // during the start-wait, then pause/process-death ate the waiter).
    static boolean hasDrawnFrame(){ CaptureService s=instance; return s!=null&&s.drawnFrame; }
    static long frameAgeSec(){ CaptureService s=instance; return (s==null||s.view==null||!s.drawnFrame)?-1:Math.max(0,(System.currentTimeMillis()-s.view.lastFrameMs)/1000); } /*real capture age: artificial preview stamps removed round 7*/
    static String statusReason(){ CaptureService s=instance; if(s==null||s.view==null)return null;
        if(s.vdFailed)return "انقطع الالتقاط"; if(s.blackCapture)return s.manualHidden?"أخفيت التحسين يدوياً":"اللعبة تمنع الالتقاط، التحسين مخفي";
        if(s.misaligned)return "نافذة منقسمة/عائمة، التحسين مخفي"; if(s.compareOff)return "المقارنة شغالة، التحسين مطفي";
        if(s.strengthOff())return "القوة قريبة من صفر، التحسين مطفي"; if(s.view.thermalFactor<=0f)return "حرارة عالية، التحسين مطفي مؤقتاً";
        if(s.uiDragCount>0&&!s.singleAppProven)return "التحسين يرجع بعد لحظة"; if(s.suppressGhost||s.probeFreshNeeded)return "التحسين يرجع بعد لحظة"; if(s.drawnFrame&&!s.currentSurfaceDrawn)return "الصورة ترجع بعد لحظة"; if(s.overlayAlpha<=0.02f)return "الجهاز مخلي الشفافية صفر"; if(s.contentState==2)return "اللعبة مو ظاهرة للنظام — إذا انت داخلها دوس فقاعة AI وبعدين «أنا داخل اللعبة»"; if(s.overlayAlpha<0.6f)return "شفافية الجهاز منخفضة، التحسين أخف"; /*round31 home said working at alpha0.35, v16 wording*/
        if(!s.drawnFrame){if(s.view.cachedSurface==null)return "بانتظار سطح الصورة"; if(s.vd==null)return "بانتظار بدء الالتقاط"; if(s.boundSurface==null||!s.boundSurface.isValid())return "بانتظار ربط الالتقاط";} /*round23 home collapsed first-frame stages*/
        if(s.view.probeFailed)return "فحص الصورة متعطل"; return null; } /*home claimed working in every hidden/paused state*/
    static int currentPreset(){ CaptureService s=instance;
        return (s==null||s.view==null)?-1:Math.max(0,Math.min(5,s.view.preset)); }
    // true from service start until instance/running are set at the end of
    // startInternal: blocks a second consent dialog in that gap. A stopping
    // session must NOT block: applyPreset would refuse it while the caller
    // reports success, and startInternal already handles stop->start.
    static boolean isRunningOrStarting(){
        // Expire a never-delivered granted start here, not only in
        // MainActivity's waiter: onPause/recreation cancels that waiter,
        // and a HyperOS-dropped FGS intent then left pendingStart true
        // forever -- start button dead until process death. Late
        // delivery after expiry cancels via cancelPending.
        if(pendingStart&&pendingStartMs>0&&System.currentTimeMillis()-pendingStartMs>30000){
            pendingStart=false; cancelPending=true; }
        CaptureService s=instance;
        return pendingStart||(starting&&(s==null||!s.stopping))||isRunning(); }
    // A session object exists but isRunning() is false: stopping,
    // vdFailed, or half-dead (view/projection gone). The home stop
    // button must still stop THAT instead of claiming "not running"
    // while the bubble is still on screen.
    static boolean hasSession(){ CaptureService s=instance;
        return s!=null&&!s.destroyed; }
    // Panel window is added ~60ms after isRunning() turns true; the home
    // waiter must not background the app before that addView, or HyperOS
    // rejects it as a background pop-up and the session is bubble-only.
    static boolean isPanelBuilding(){ CaptureService s=instance;
        return s!=null&&s.panelBuilding&&!s.destroyed; }
    // Switching preset must end A/B compare or strength stays 0 and the
    // new preset looks broken. If the panel (and its switch) failed to
    // build, restore strength directly or compareOff would stick forever.
    void flushSliderPersists(){for(Object[] r:sliderReg)if(r.length>5&&r[5]!=null){mainH.removeCallbacks((Runnable)r[5]);try{((Runnable)r[5]).run();}catch(Throwable ignored){}}}
    void clearCompare(){ flushSliderPersists(); if(!compareOff) return; compareOff=false; needFreshProbe(); reconcileRenderHidden();
        if(compareSw!=null&&compareSw.isChecked()) compareSw.setChecked(false);
        else if(view!=null){ view.strength=Math.max(0,Math.min(200,
            prefInt(getSharedPreferences("aigfx",MODE_PRIVATE),"قوة التحسين",100)))/100f;
            reconcileRenderHidden(); }
        if(blackCapture&&!blackToastShown){blackToastShown=true;
            try{Toast.makeText(this,"اللعبة تمنع الالتقاط (صورة سوداء) — التحسين مخفي حتى ترجع الصورة",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}}
        if(uiMovedWhileHidden&&!blackCapture&&!misaligned){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}
        else if(contentState!=2&&drawnFrame)setOverlayAlpha(overlayWantNow()); }
    static boolean applyPreset(int preset){ CaptureService s=instance;
        if(s==null||s.view==null||s.stopping||s.destroyed||s.vdFailed) return false;
        s.clearCompare();
        int idx=Math.max(0,Math.min(5,preset)); s.view.preset=idx; s.view.wet=EnhanceView.PRESET[idx][5];
        if(s.contentState!=2&&s.drawnFrame){s.grantPreview(30000);
            if(!s.compareOff)s.setOverlayAlpha(s.overlayWant());}
        s.view.poke();
        if(s.wetBar!=null) s.wetBar.setProgress(Math.round(s.view.wet*100));
        try{s.getSharedPreferences("aigfx",MODE_PRIVATE).edit().putInt("preset",idx).apply();}catch(Throwable ignored){}
        s.paintQ();
        return true; }
    static void requestStop(){ CaptureService s=instance;
        if(s!=null) s.stopSession(); }
    static void closePanelIfOpen(){ CaptureService s=instance;
        if(s!=null&&s.panelScroll!=null
            &&s.panelScroll.getVisibility()==android.view.View.VISIBLE)
            s.setPanelVisible(false); }
    android.graphics.drawable.GradientDrawable roundBg(int fill,int stroke,float radius){
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setColor(fill); g.setCornerRadius(radius*dens);
        if(stroke!=0) g.setStroke(Math.max(1,Math.round(dens)),stroke); return g; }
    // Pressed variant for panel buttons: a static background + no state
    // animator meant preset/stop/close/reset gave NO visual response to
    // a press (the bubble and home buttons both do), which reads as
    // "press does nothing" on the exact screen Muhammad uses in-game.
    android.graphics.drawable.StateListDrawable stateBg(int fill,int stroke,float radius){
        int r=Color.red(fill),g=Color.green(fill),b=Color.blue(fill);
        int pressed=Color.argb(Color.alpha(fill),
            r+(255-r)*35/100,g+(255-g)*35/100,b+(255-b)*35/100);
        android.graphics.drawable.StateListDrawable s=
            new android.graphics.drawable.StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed},roundBg(pressed,stroke,radius));
        s.addState(new int[]{},roundBg(fill,stroke,radius));
        return s; }
    // Bubble oval, normal + pressed. The touch listener consumes raw
    // events before Button sees them, so it drives setPressed() itself;
    // without a pressed variant (and with the old alpha dip) a press
    // looked dead or washed-out instead of clearly registering.
    android.graphics.drawable.GradientDrawable bubbleBg(boolean pressed){
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            pressed?new int[]{0xFF5B21B6,0xFF0369A1}:new int[]{0xFF7B2FF7,0xFF00C2FF});
        g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        g.setStroke(Math.max(2,Math.round(1.5f*dens)),pressed?0xFFFFFFFF:0xAAFFFFFF); return g; }
    void paintQ(){ if(qBtns==null||view==null) return;
        for(int j=0;j<qBtns.length;j++){ if(qBtns[j]==null) continue;
            boolean sel=j==view.preset;
            if(sel){ android.graphics.drawable.StateListDrawable s=
                new android.graphics.drawable.StateListDrawable();
                for(int k=0;k<2;k++){ android.graphics.drawable.GradientDrawable g=
                    new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                        k==0?new int[]{0xFF9D6BFF,0xFF4B82F6}
                            :new int[]{0xFF7C3AED,0xFF2563EB});
                    g.setCornerRadius(12*dens);
                    s.addState(k==0?new int[]{android.R.attr.state_pressed}
                                   :new int[]{},g); }
                qBtns[j].setBackground(s); }
            else qBtns[j].setBackground(stateBg(0xFF1B2340,0xFF2A3560,12f));
            qBtns[j].setSelected(sel);
            {String bt=qBtns[j].getText().toString().replace("✓ ","");
             qBtns[j].setText(sel?"✓ "+bt:bt);} // not colour-only
            qBtns[j].setContentDescription(sel?"الوضع الحالي: "+qBtns[j].getText():qBtns[j].getText()); } }
    void styleBtn(Button b,int fill,int stroke){ b.setTextColor(Color.WHITE);
        // Theme Button style is single-line on some skins: the long
        // Silver Palace preset label clipped instead of wrapping.
        b.setSingleLine(false);
        b.setAllCaps(false); b.setBackground(stateBg(fill,stroke,12f));
        // Clear any theme backgroundTint: a tint inherited from the
        // Material button style recolours our gradient/round drawable
        // toward the dark theme colour (near-black button) on OEM skins.
        try{b.setBackgroundTintList(null);b.setForeground(null);}catch(Throwable ignored){}
        b.setPadding(Math.round(12*dens),Math.round(7*dens),Math.round(12*dens),Math.round(7*dens)); b.setMinHeight(Math.round(48*dens)); /*in-game touch target*/ b.setStateListAnimator(null); b.setElevation(0f); }
    int[] captureSize(){ float sc=view==null?1f:Math.max(0.4f,Math.min(1f,view.captureScale));
        // keep aspect: no independent 320 floor stretching one axis
        return new int[]{Math.max(64,Math.round(capW*sc)),Math.max(64,Math.round(capH*sc))}; }
    // Main thread only. Follow the single-app content size only when its
    // aspect matches the display (rotation/fullscreen): a different-
    // aspect window resized into the vd would stretch over the
    // fullscreen overlay, so keeping the display-size vd lets Android
    // letterbox it instead. Clamped to the display: content larger than
    // the screen (same aspect) would only burn GPU on pixels the
    // overlay window downscales away. Called from the content-resize
    // callback AND the display listener, so whichever of the two races
    // second on rotation still lands on the right size.
    void adoptContentSize(){
        if(contentW<=0||contentH<=0||dispW<=0||dispH<=0) return;
        // Android centres captured content on the VD surface, so bounds
        // probe diff~0 for split/floating windows: geometry gate instead.
        // Bar-excluded fullscreen is ~92-98%; <90% either dim cannot align.
        boolean transpose=Math.abs(contentW-dispH)<dispH*0.10f&&Math.abs(contentH-dispW)<dispW*0.10f; /*rotation race: content/display transposed, not split-screen*/
        if(geoOverrideW!=0&&(Math.abs(contentW-geoOverrideW)>Math.max(8,geoOverrideW/100)||Math.abs(contentH-geoOverrideH)>Math.max(8,geoOverrideH/100))){geoOverrideW=0;geoOverrideH=0;}else if(geoOverrideW!=0){/*round47 anchor: following <=1pct steps drifted override 97->50pct, gate bypassed forever*/} /*round44 1px resize cleared override: re-trip+toast loop; round38 genuine resize clears*/ if(singleAppProven&&!transpose&&geoOverrideW==0&&(dispH>dispW?(contentW<dispW*0.98f||contentH<dispH*0.82f):(contentH<dispH*0.98f||contentW<dispW*0.90f))){ /*round46 offset 90-98% split/floating passed centred probe, permanent double edges; bars shrink only portrait height/landscape width*/ geometryMisaligned=true;
            if(!misaligned){misaligned=true;reconcileRenderHidden();setOverlayAlpha(0f);
                if(!misalignToastShown){misalignToastShown=true;
                    try{Toast.makeText(this,"الشاشة منقسمة/نافذة عائمة — التحسين مخفي حتى ترجع اللعبة ملء الشاشة",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}}}
        } else if(dispH>dispW?(contentW>=dispW*0.98f&&contentH>=dispH*0.82f):(contentH>=dispH*0.98f&&contentW>=dispW*0.90f)){ boolean wasGeo=geometryMisaligned;geometryMisaligned=false;
            if(misaligned&&wasGeo){misaligned=false; /*only clear own geometry trip, not probe trip*/misalignToastShown=false;resetRecoveryClocks();grantPreview(30000);reconcileRenderHidden(); /*round34 geometry exit kept watchdog/surface clocks: next tick stopped healthy session*/
            if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else if(drawnFrame)setOverlayAlpha(overlayWant());} }
        float contentAspect=(float)contentW/contentH;
        float displayAspect=(float)dispW/dispH;
        if(Math.abs(contentAspect-displayAspect)/displayAspect>=0.02f){
            // aspect mismatch: letterbox at DISPLAY size, not at a stale
            // adopted size (split-screen/portrait game stretched before)
            if(capW!=dispW||capH!=dispH){capW=dispW;capH=dispH;resizeCapture();}
            return; }
        // Same-aspect but much smaller (floating/split window): adopting it
        // stretches the task over the whole display and the misalignment
        // probe cannot see it (aspect matches). Letterbox at display size.
        if(contentW<dispW*0.98f||contentH<dispH*0.98f){
            if(capW!=dispW||capH!=dispH){capW=dispW;capH=dispH;resizeCapture();}
            return; }
        int nw=Math.min(contentW,dispW),nh=Math.min(contentH,dispH);
        if(nw!=capW||nh!=capH){ capW=nw;capH=nh;resizeCapture(); } }
    // Capture worker only. Bind a (possibly recreated) GL surface to the
    // VirtualDisplay, falling back to the view's latest cached surface:
    // the surface handed to us can already be released if the GL surface
    // recreated again while this task sat in the worker queue, and
    // binding the dead one (or silently swallowing the failure) left
    // capture feeding a released SurfaceTexture forever — frozen last
    // frame, then a zombie session with only the bubble alive.
    boolean bindSurface(VirtualDisplay target,android.view.Surface s,EnhanceView v){
        if(s!=null&&s.isValid()){
            try{target.setSurface(s);boolean wasFailed;synchronized(this){wasFailed=vdFailed;if(view==v){boundSurface=s;if(!wasFailed||(++failRescues<=2&&(failRescueMs=System.currentTimeMillis())>0)) /*round51*/{vdFailed=false;failToken++;failStopToken=0;}} /*round49 bind rescue without drawn frame cancelled fail-stop forever: zombie bubble*/}mainH.post(()->{if(view==v&&!destroyed&&!stopping){if(wasFailed){needFreshProbe();if(view!=null&&view.prog==0){view.progAttempts=0;view.progFailNotified=false;view.progRetry=119;}} /*round55 prog-dead rescued by rebind then zombie to watchdog; re-fail exhausts rescue budget*/ /*round48 bind success != capture recovery: alpha over black/offset/frozen sheet, GL failures defeated fail-stop*/reconcileRenderHidden();setOverlayAlpha(overlayWantNow());if(view!=null)view.poke();}});return true;} /*round45 rebind waited stale tick*/ // unconditional clear could erase a concurrent gen-guarded surfaceFail, zombie session
            catch(Throwable e){android.util.Log.e("aigfx","setSurface",e);} }
        android.view.Surface latest=v==null?null:v.cachedSurface;
        if(latest!=null&&latest!=s&&latest.isValid()){
            try{target.setSurface(latest);boolean wasFailed;synchronized(this){wasFailed=vdFailed;if(view==v){boundSurface=latest;if(!wasFailed||(++failRescues<=2&&(failRescueMs=System.currentTimeMillis())>0)) /*round51*/{vdFailed=false;failToken++;failStopToken=0;}} /*round49 bind rescue without drawn frame cancelled fail-stop forever: zombie bubble*/}mainH.post(()->{if(view==v&&!destroyed&&!stopping){if(wasFailed){needFreshProbe();if(view!=null&&view.prog==0){view.progAttempts=0;view.progFailNotified=false;view.progRetry=119;}} /*round55 prog-dead rescued by rebind then zombie to watchdog; re-fail exhausts rescue budget*/ /*round48*/reconcileRenderHidden();setOverlayAlpha(overlayWantNow());if(view!=null)view.poke();}});return true;}
            catch(Throwable e){android.util.Log.e("aigfx","setSurface latest",e);} }
        return false; }
    // A capture surface that cannot be bound is a dead session, not a
    // working one: fail cleanly (like createVirtualDisplay failure) so
    // Muhammad can restart, instead of leaving a frozen overlay/bubble.
    void forceRebind(){ // renotify re-sent boundSurface and bind path ignored it
        android.os.Handler h=captureWorker(); if(h==null)return;
        final VirtualDisplay target=vd; final EnhanceView v=view; final int gen=sessionGen;
        h.post(()->{ final android.view.Surface s=v==null?null:v.cachedSurface; /*round32 captured surface stale by queue time, newer surface ignored*/ if(target==null||v==null||s==null||!s.isValid()||destroyed||stopping||view!=v||gen!=sessionGen||vd!=target)return; /*queued rebind must not touch newer session*/
            try{target.setSurface(null);}catch(Throwable ignored){}
            if(!bindSurface(target,s,v)){synchronized(CaptureService.this){if(boundSurface==s)boundSurface=null;} /*renotify rescue ignored same surface*/ failCapture(v,gen);} }); }
    void failCapture(EnhanceView v,int gen){
        synchronized(this){
            if(view==v&&gen==sessionGen&&!stopping){vdFailed=true;boundSurface=null;} /*round21 rescue renotify skipped rebind when failed surface was boundSurface*/ }
        mainH.post(()->{if(view==v&&gen==sessionGen){reconcileRenderHidden();setOverlayAlpha(0f);}}); /*hide frozen sheet now, not at stop*/
        // delayed recheck: a recreated GL surface may bind successfully a
        // beat later (bindSurface clears vdFailed); stopping unconditionally
        // killed that recovered healthy session.
        mainH.postDelayed(()->{ if(view==v&&gen==sessionGen&&!destroyed&&!stopping&&vdFailed)v.renotifySurface(); },1000); // rescue attempt before deadline: renotify was 1s pre-first-frame, after the old 750ms stop
        scheduleFailStopOnce(v,gen); } /*round45*/
    void scheduleFailStopOnce(EnhanceView v,int gen){ int tok; synchronized(this){if(view!=v||gen!=sessionGen||stopping||failStopToken!=0||!vdFailed)return; /*round47 concurrent bind cleared vdFailed then token orphaned: next failure never stopped*/ /*round46 round45 guard failStopToken==failToken+1 dead: both set equal, stop postponed forever; old-gen consumed slot*/ tok=++failToken; failStopToken=tok;} scheduleFailStop(v,gen,0,tok); }
    void scheduleFailStop(EnhanceView v,int gen,int tries,int tok){ mainH.postDelayed(()->{ if(view!=v||gen!=sessionGen||destroyed||stopping||!vdFailed||tok!=failToken){synchronized(CaptureService.this){if(failStopToken==tok)failStopToken=0;}return;} /*round47 orphan token*/ /*round38 old chain killed rescued+refailed session early*/ if(!vdCreating||tries>=8){ try{Toast.makeText(this,"انقطعت صورة الالتقاط، شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession(); } else scheduleFailStop(v,gen,tries+1,tok); },2500); } /*round20 vdCreating in flight skipped the only recheck: hung creation = zombie bubble forever; bounded ~20s repeat*/
    boolean promoteForeground(){
      try{ promoteForegroundInner(); return true; }
      catch(Throwable e){ // FGS timeout kills process if startForeground never lands
        android.util.Log.e("aigfx","promote failed, minimal fallback",e);
        try{ NotificationManager nm=getSystemService(NotificationManager.class);
            if(nm!=null)nm.createNotificationChannel(new NotificationChannel("cap","تحسين الجرافك",NotificationManager.IMPORTANCE_LOW));
            Notification n=new Notification.Builder(this,"cap").setContentTitle("محسّن الجرافك AI شغال")
                .setSmallIcon(getResources().getIdentifier("ic_stat_enhance","drawable",getPackageName())).setOngoing(true).build();
            if(android.os.Build.VERSION.SDK_INT>=29)
                startForeground(1,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            else startForeground(1,n);
            return true;
        }catch(Throwable e2){ android.util.Log.e("aigfx","minimal promote failed",e2); return false; } } }
    void promoteForegroundInner(){
        NotificationChannel ch=new NotificationChannel("cap","تحسين الجرافك",NotificationManager.IMPORTANCE_LOW);
        NotificationManager nm=getSystemService(NotificationManager.class);
        if(nm!=null) nm.createNotificationChannel(ch);
        android.app.PendingIntent pi=android.app.PendingIntent.getActivity(this,0,
            new Intent(this,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT|android.app.PendingIntent.FLAG_IMMUTABLE);
        android.app.PendingIntent stopPi=android.app.PendingIntent.getService(this,1,
            new Intent(this,CaptureService.class).setAction("aigfx.STOP"),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT|android.app.PendingIntent.FLAG_IMMUTABLE);
        Notification n=new Notification.Builder(this,"cap").setContentTitle("محسّن الجرافك AI شغال")
            .setContentText("دوس حتى تفتح التطبيق، أو وقّفه من الزر")
            .setSmallIcon(getResources().getIdentifier("ic_stat_enhance","drawable",getPackageName())).setOngoing(true).setContentIntent(pi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel,"إيقاف التحسين",stopPi).build();
        // Android 14: pass the mediaProjection type explicitly or startForeground throws
        if(android.os.Build.VERSION.SDK_INT>=29)
            startForeground(1,n,android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        else startForeground(1,n);
    }
    Intent captureData(Intent intent){
        if(intent==null) return null;
        try{ if(android.os.Build.VERSION.SDK_INT>=33)
                return intent.getParcelableExtra("data",Intent.class);
             return intent.getParcelableExtra("data");
        }catch(Throwable e){ return null; } }
    public IBinder onBind(Intent i){return null;}
    public int onStartCommand(Intent intent,int flags,int startId){
        lastStartId=startId;
        if(intent!=null&&"aigfx.STOP".equals(intent.getAction())){
            if(pendingStart){cancelPending=true;pendingStart=false;} // notification stop also cancels a granted-but-undelivered restart
            if(view!=null||proj!=null)stopSession(); else stopSelf(startId);
            return START_NOT_STICKY; }
        int gen=intent!=null?intent.getIntExtra("gen",0):0;
        if(gen!=0&&gen<latestStartGen){promoteForeground(); // stale delayed delivery: FGS obligation only. stopSelf(startId) here would stop the NEWER healthy session, because this late intent is the most recently delivered startId
            if(view==null&&proj==null&&!starting&&!pendingStart)stopSelf(startId); /*round41 stale start killed queued newer consent, waiter dead 30s*/ return START_NOT_STICKY;}
        if(gen>latestStartGen)latestStartGen=gen;
        startSeen=true; pendingStart=false; // delivered: waiter may now fail fast on give-up
        if(cancelPending){cancelPending=false;promoteForeground(); // stop pressed before delivery: promote first (FGS timeout), build nothing; same guard: never kill a newer live session
            if(view==null&&proj==null&&!starting&&!pendingStart)stopSelf(startId); /*round41 stale start killed queued newer consent, waiter dead 30s*/ return START_NOT_STICKY;}
        try{ return startInternal(intent); }
        catch(Throwable e){ // never crash the app: stop cleanly, user can retry
            android.util.Log.e("aigfx","start failed",e);
            try{Toast.makeText(this,"ما كدر يبدأ التحسين، جرّب مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
            stopping=true; cleanup(); stopSelf(startId); return START_NOT_STICKY; }
    }
    int failStart(String msg){ // already promoted: stop cleanly via onDestroy
        if(msg!=null) try{Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
        // starting=false now, not in cleanup: instance is still null here,
        // so isRunningOrStarting would block an immediate retry until
        // onDestroy happens to run
        starting=false; stopSession(); return START_NOT_STICKY; }
    int startInternal(Intent intent){
        // bubble required too: a session whose bubble window is gone
        // (OEM removed it) has no in-game escape hatch, so a fresh
        // consent start must rebuild it, not just switch preset.
        if(view!=null&&proj!=null&&bubble!=null&&bubble.isAttachedToWindow()&&view.isAttachedToWindow()&&!stopping&&!vdFailed&&!destroyed&&captureData(intent)==null){ // already running + NO fresh consent: keep session, apply preset. Fresh consent (e.g. re-picked single-app Silver Palace after late first delivery) must restart below, not silently keep old capture mode
            boolean promoted=false; try{promoted=promoteForeground();}catch(Throwable ignored){}
            if(!promoted){ try{Toast.makeText(this,"ما كدر يبقى التحسين بالخلفية، انوقف",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
                stopSession(); return START_NOT_STICKY; }
            // a preset-apply failure must not fall into onStartCommand's
            // catch and tear down the healthy running session
            try{ if(intent!=null) applyPreset(prefInt(getSharedPreferences("aigfx",MODE_PRIVATE),"preset",intent.getIntExtra("preset",view.preset))); }
            catch(Throwable ignored){}
            return START_NOT_STICKY; }
        // stop->start race, or a half-dead session (projection alive but
        // view gone): tear the old session down, start fresh here. Without
        // this the old projection/windows would leak under the new session.
        if(stopping||proj!=null||view!=null||bubble!=null||panelScroll!=null) cleanup();
        destroyed=false; stopping=false; drawnFrame=false; boundSurface=null; lastForceRebindMs=0; currentSurfaceDrawn=false; /*round32 boundSurface leaked across sessions*/ previewUntilMs=0; surfaceReadyMs=0; surfaceRecoveryTried=false; vdFailed=false; staleToastShown=false; staleRebindTried=false; /*round41 leaked: next session skipped stall rebind*/ starting=true; watchdogTries=0;overlayFalseCount=0;detachedCount=0;resizeFailCount=0;alphaFailCount=0; /*round25 alpha failures leaked across sessions*/hiddenSinceMs=0;hiddenToastShown=false;lastFpsVal=-1;lastStaleToastMs=0;
        // vdCreating/pendingSurface deliberately NOT reset here: they are
        // generation-tagged (see field), so an in-flight create from the
        // previous session cannot block or duplicate this session's.
        panelBuilding=false; pendingPanelOpen=false;
        contentState=0; singleAppProven=false; contentW=contentH=0; overlayUp=false;
        suppressGhost=false; ghostTries=0; uiMovedWhileHidden=false; uiDragCount=0; bubbleDragCounted=false; panelDragCounted=false; /*round49 panel drag flag leaked across sessions: next drag uncounted, ghost returned*/ probeFreshNeeded=false; surfaceExtends=0;panelExemptSinceMs=0;screenOffSeen=false;failStopToken=0;failRescues=0; /*round50 rescue budget leaked across same-object restart: first rebind of new session never cleared vdFailed*/ /*round45 session leaks*/ sessionStartMs=System.currentTimeMillis(); visibleSinceMs=sessionStartMs; lastStaleTickMs=0; lastWatchdogMs=sessionStartMs; staleTickCount=0; /*round22 stale visible clock from prior session weakened heartbeat guards*/
        mainH.removeCallbacks(ghostCheck);
        blackCapture=misaligned=geometryMisaligned=blackToastShown=misalignToastShown=false;fullBoundsCount=0;panelFailCount=0;geoFailCount=0;manualHidden=false; /*round55 counters leaked across sessions*/
        geoOverrideW=0;geoOverrideH=0;blackCount=1;misalignCount=2; /*round39 override leaked across sessions*/alignCount=blackRecover=0; /*round35 first frame full alpha before classification: one probe trips black/misalign, normal scene unaffected*/
        lastHolderW=lastHolderH=0;
        compareOff=false; scaleInitDone=false; lastCapW=lastCapH=lastCapDpi=0; sessionGen++;
        final int gen=sessionGen;
        // Promote BEFORE validating: a startForegroundService that stops without
        // startForeground crashes with ForegroundServiceDidNotStartInTime on API 31+
        if(!promoteForeground()) return failStart("ما كدر يبدأ التحسين بالخلفية، جرّب مرة ثانية"); // building a session anyway = FGS timeout kill seconds later
        // Overlay permission can be revoked between the consent dialog and
        // here. Check before consuming the one-shot projection token, and
        // say what is actually wrong instead of a generic start failure.
        if(!overlayGranted()) return failStart("فعّل «الظهور فوق التطبيقات» أولاً، بعدين شغّل التحسين");
        Intent data=captureData(intent);
        if(data==null) return failStart("ما وصل إذن الالتقاط، جرّب مرة ثانية");
        int code=intent.getIntExtra("code",0);
        if(code!=android.app.Activity.RESULT_OK)
            return failStart("ما انعطى إذن الالتقاط، التحسين ما اشتغل");
        // Prefs win over the intent extra: a preset card tapped after the
        // consent result but before this service starts writes prefs, and
        // the stale intent value would silently start the old preset
        // while home/prefs show the new one.
        int preset=Math.max(0,Math.min(5,prefInt(
            getSharedPreferences("aigfx",MODE_PRIVATE),"preset",
            intent.getIntExtra("preset",5))));
        MediaProjectionManager m=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        if(m==null) return failStart("جهازك ما يدعم التقاط الشاشة");
        proj=m.getMediaProjection(code,data);
        if(proj==null) return failStart("ما كدر يبدأ الالتقاط، جرّب مرة ثانية");
        // Identity guard: a queued callback from a previous projection
        // (proj.stop() during stop->start cleanup) must never kill or
        // resize the fresh session that replaced it.
        final MediaProjection myProj=proj;
        projCb=new MediaProjection.Callback(){public void onStop(){
            if(proj==myProj&&!destroyed&&!stopping){try{Toast.makeText(CaptureService.this,"انوقف الالتقاط من النظام — شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} stopSession();} }
          // Single-app capture: the captured task can resize/rotate; follow
          // its size so the image is not stretched into the old aspect.
          // Posted to main: capW/capH and the bubble/panel clamps are
          // main-thread state, this callback may arrive on a binder thread.
          public void onCapturedContentResize(int w,int h){ mainH.post(()->{
            if(proj!=myProj||w<=0||h<=0||destroyed||stopping) return;
            // Remember first, adopt second: if this arrives before the
            // display metrics swap on rotation (or before capW/dispW are
            // even set at start), adoptContentSize() is a no-op now and
            // the display listener adopts it when the metrics land.
            contentW=w;contentH=h;
            // Transpose = rotation in flight (content resize beat the
            // display-metrics swap), not single-app proof: misclassifying
            // a whole-screen session disabled ghost suppression and
            // stretched the stale cap to 180s for the whole session.
            boolean transpose=(w==dispH&&h==dispW);
            if(!transpose&&dispW>0&&dispH>0&&(Math.abs((float)w/h-(float)dispW/dispH)/((float)dispW/dispH)>=0.02f
                ||w<dispW*0.98f||h<dispH*0.98f)) singleAppProven=true; // align with adopt >=98%: 92-98% window was neither adopted nor proven, misalignment undetectable
            adoptContentSize(); }); }
          public void onCapturedContentVisibilityChanged(boolean visible){
            if(proj!=myProj) return;
            // Hidden alone is not proof (whole-screen lock/unlock fires
            // it too); only a differing content size proves single-app.
            if(!visible){try{android.os.PowerManager pm2=(android.os.PowerManager)getSystemService(POWER_SERVICE);android.app.KeyguardManager km=(android.app.KeyguardManager)getSystemService(KEYGUARD_SERVICE);if(pm2!=null&&pm2.isInteractive()&&(km==null||!km.isKeyguardLocked()))singleAppProven=true;}catch(Throwable ignored){}} /*round28 fullscreen single-app hidden while unlocked proves single-app; whole-screen lock excluded*/
            if(!visible&&contentW>0&&dispW>0&&(contentW<dispW*0.98f||contentH<dispH*0.98f
                ||Math.abs((float)contentW/contentH-(float)dispW/dispH)/((float)dispW/dispH)>=0.02f)
                &&!(contentW==dispH&&contentH==dispW))singleAppProven=true;
            if(!visible&&contentState!=2)hiddenSinceMs=System.currentTimeMillis(); // stamp at hide, not up to ~1s later in staleCheck: frame-proven restore gate keys off this
            int prevContentState=contentState; contentState=visible?1:2; /*round35 first visible after lost hidden callback: escalation clock ran from consent*/
            mainH.post(()->{ if(proj!=myProj||destroyed||stopping||visible!=(contentState==1)) return; /*round28 superseded hide/show post closed panel*/
              if(!visible){ reconcileRenderHidden(); setOverlayAlpha((currentSurfaceDrawn||drawnFrame)?0f:Math.min(0.02f,overlayAlpha)); /*round28 deliberate-hide floor*/ /*round22 hidden drawn session kept 10% sheet*/ if(panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE)try{setPanelVisible(false);}catch(Throwable ignored){} } /*panel must not float over launcher/other apps; bubble stays escape*/ // hide now, not after
                // the 2.5s stale timeout leaves a frozen frame over the
                // launcher / another app
              else { reconcileRenderHidden(); long hiddenFor=hiddenSinceMs>0?System.currentTimeMillis()-hiddenSinceMs:0; if(prevContentState==0||hiddenFor>2000){watchdogTries=0;visibleSinceMs=System.currentTimeMillis();lastFpsVal=-1;} /*round41 visibility flap starved alpha escalation+watchdog forever*/ if(hiddenFor>0&&hiddenFor<=2000){blackCount=Math.max(blackCount,1);misalignCount=Math.max(misalignCount,2);} /*round41 quick return dark/offset sheet 1.5-2.25s*/ /*round35 badge/FPS stale after resurrection at same fps*/ /*round30 repeated visible callbacks reset watchdog+alpha clocks forever*/ hiddenSinceMs=0; hiddenToastShown=false; boolean had=drawnFrame; if(had&&hiddenFor>2000)needFreshProbe(); /*black/geometry state stale while hidden: return painted dark/misaligned sheet until probes tripped*/ // hidden caps are continuous-hidden: a brief return between 5s stale ticks must not accumulate toward the 10/30min stops
                // A static game may deliver no new frame on return, so
                // lastFrameMs would keep the overlay hidden forever.
                // Visibility is authoritative: grant a fresh stale window.
                if(view!=null){ if(had&&(prevContentState!=1||hiddenFor>0)){ grantPreview(60000); /*round50 repeated visible callback renewed frozen-frame preview forever, stale cap never hid dead capture*/
                    // artificial stamp must not end ghost suppression:
                    // only a real drawn frame after it may
 }
                  view.poke(); if(had&&!currentSurfaceDrawn)forceRebind(); /*round21 recreated surface static game: no frame, alpha 0.10 15s*/ }
                if(had&&!compareOff){ if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);} else setOverlayAlpha(prevContentState==1&&hiddenFor==0?overlayWantNow():overlayWant()); } /*round50 repeated visible bypassed stale-age check*/ /*panel auto-close/bubble drag while hidden left captured ghost on static return*/
                else { // Game only just became visible and nothing drawn
                  // yet: the watchdog may be due in a fraction of a
                  // second (it re-armed every 6s while hidden) and would
                  // kill the session as the game opens. Grant it the
                  // same fresh window as at start.
                  setOverlayAlpha(overlayWant()); /*round36 visible pre-first-frame sat alpha 0.02 until stale tick + escalation restart: exact nothing-changed window*/
                  if(prevContentState==0||hiddenFor>2000){mainH.removeCallbacks(watchdog); /*round42 flap re-armed watchdog forever*/ /*round37 first-ever visible prev0 did not rearm: enter game t44 toast t45 inside game*/ /*round36 repeated visible callbacks deferred watchdog forever*/
                  lastWatchdogMs=System.currentTimeMillis();mainH.postDelayed(watchdog,45000);} } } }); }}; /*round44 stamp re-arm*/
        // Registered BEFORE createVirtualDisplay (required on Android
        // 14+, else it throws) and explicitly on the main handler: a
        // null handler means "calling thread's looper", which is only
        // main by accident of where startInternal happens to run.
        // Single-app vs whole-screen is decided by the consent token
        // (MainActivity uses MediaProjectionConfig.createConfigForUserChoice
        // on API 34+); nothing here may force whole-screen.
        proj.registerCallback(projCb,mainH);
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        if(wm==null||wm.getDefaultDisplay()==null) return failStart("ما كدر يفتح نافذة التحسين، جرّب مرة ثانية");
        DisplayMetrics dm=new DisplayMetrics(); wm.getDefaultDisplay().getRealMetrics(dm); dens=Math.max(1f,dm.density);
        if(dm.widthPixels<=0||dm.heightPixels<=0) return failStart("ما كدر يقرأ حجم الشاشة، جرّب مرة ثانية");
        view=new EnhanceView(this,preset); view.probeGen=probeGen; /*round47 fresh view probeGen0 vs service>=1 rejected every probe after restart: black/offset sheet full-alpha forever*/ view.dispW=dm.widthPixels; view.dispH=dm.heightPixels;
        // thermal factor BEFORE addView/first frame: listener+initial read
        // used to land after bubble/panel setup, so a hot phone snapped
        // controls at HQ/full strength then sagged down visibly.
        try{ if(android.os.Build.VERSION.SDK_INT>=29){ android.os.PowerManager pm0=(android.os.PowerManager)getSystemService(POWER_SERVICE);
          if(pm0!=null){ int st0=pm0.getCurrentThermalStatus();
            view.thermalFactor=st0>=4?0f:st0==3?0.50f:st0==2?0.72f:st0==1?0.92f:1f; } } }catch(Throwable ignored){}
        // Saved capture scale up front: the slider that normally applies
        // it now lives in the deferred panel build, and creating the
        // VirtualDisplay at 100% then resizing to 75% a beat later was a
        // visible hitch (and full-res GPU work) on every start. The
        // one-time 75% migration must run HERE too, before the read:
        // left only in the panel build, an old saved 100% started the
        // capture at full res and then popped down to 75% when the
        // panel built 60ms later.
        {android.content.SharedPreferences sp0=getSharedPreferences("aigfx",MODE_PRIVATE);
         if(!prefBool(sp0,"capScaleV2",false)){sp0.edit().putBoolean("capScaleV2",true)
            .putInt("دقة التحسين (أقل=أخف/أبرد)",75).apply();}
         if(!prefBool(sp0,"visibleV19",false)){android.content.SharedPreferences.Editor ed0=sp0.edit().putBoolean("visibleV19",true);
            if(prefInt(sp0,"دقة التحسين (أقل=أخف/أبرد)",75)<=75)ed0.putInt("دقة التحسين (أقل=أخف/أبرد)",85); /*75% capture: overlay 75% weight, zero energy above 0.75 Nyquist, net softer than game = nothing changed; 85% +28% pixels*/
            if(prefInt(sp0,"Denoise (تنظيف ضجيج)",100)>=100)ed0.putInt("Denoise (تنظيف ضجيج)",70);
            ed0.apply();}}
        view.captureScale=Math.max(0.4f,Math.min(1f,
            prefInt(getSharedPreferences("aigfx",MODE_PRIVATE),"دقة التحسين (أقل=أخف/أبرد)",85)/100f));
        // Every other saved control up front for the same reason: the
        // sliders/toggles that apply them live in the deferred panel
        // build, so the first frames ran at EnhanceView defaults and
        // then popped to the saved values (strength 200% or 0%, temporal
        // off, ...) a beat after start — a visible flicker on every
        // launch. Worse, if the panel build failed, the bubble-only
        // session ran defaults forever while prefs/home claimed the
        // saved values. Same labels/defaults/clamps as slider()/toggle()
        // below; panel construction re-applies identical values.
        {android.content.SharedPreferences sp=getSharedPreferences("aigfx",MODE_PRIVATE);
         if(!prefBool(sp,"visibleV18",false)){ // v17 stronger defaults never reached saved low sliders: floor once, his later choices win
            android.content.SharedPreferences.Editor ed=sp.edit().putBoolean("visibleV18",true);
            for(String k:new String[]{"قوة التحسين","قوة الانعكاسات","Structure Intensity (تفاصيل)","Tone Intensity (إضاءة/ألوان)"})
                if(prefInt(sp,k,100)<100)ed.putInt(k,100);
            if(prefInt(sp,"ثبات الصورة (ضد الوميض)",55)<55)ed.putInt("ثبات الصورة (ضد الوميض)",55);
            ed.apply();}
         view.strength=Math.max(0,Math.min(200,prefInt(sp,"قوة التحسين",100)))/100f;
         view.refl=Math.max(0,Math.min(200,prefInt(sp,"قوة الانعكاسات",100)))/100f;
         view.structure=Math.max(0,Math.min(200,prefInt(sp,"Structure Intensity (تفاصيل)",100)))/100f;
         view.tone=Math.max(0,Math.min(200,prefInt(sp,"Tone Intensity (إضاءة/ألوان)",100)))/100f;
         view.denoise=Math.max(0,Math.min(100,prefInt(sp,"Denoise (تنظيف ضجيج)",70)))/100f;
         view.temporal=Math.max(0,Math.min(100,prefInt(sp,"ثبات الصورة (ضد الوميض)",55)))/100f;
         view.aiDetail=0f; // forceInit in panel: model not bundled
         view.depthAmt=Math.max(0,Math.min(100,prefInt(sp,"ضباب تقريبي (مو MiDaS بعد)",0)))/100f;
         view.charE=prefBool(sp,"تحسين الشخصيات",true)?1f:0f;
         view.buildE=prefBool(sp,"تحسين البنايات",true)?1f:0f;
         view.plantE=prefBool(sp,"تحسين النباتات",true)?1f:0f;}
        final EnhanceView myView=view;
        // FLAG_SECURE: overlay excluded from capture -> no feedback loop
        capW=dispW=dm.widthPixels;capH=dispH=dm.heightPixels;
        capDpi=Math.max(120,dm.densityDpi); // 0 dpi makes createVirtualDisplay throw
        overlayAlpha=android.os.Build.VERSION.SDK_INT>=31?0.35f:0.75f; /*round19 fail-closed until cap read succeeds: failed read left 0.75 over lower device cap, game touches dropped*/
        if(android.os.Build.VERSION.SDK_INT>=31){try{android.hardware.input.InputManager im=(android.hardware.input.InputManager)getSystemService(INPUT_SERVICE);
          // No 0.35 floor: on a device whose maximum obscuring opacity
          // is below 0.36, flooring at 0.35 puts the not-touchable
          // overlay OVER the cap and Android 12+ drops every game touch
          // passing through it (game looks frozen, presses dead). A
          // fainter enhancement that lets touches through beats that.
          if(im!=null){float capRaw=im.getMaximumObscuringOpacityForTouch(); if(Float.isFinite(capRaw))overlayAlpha=Math.max(0f,Math.min(0.75f,capRaw-0.01f));}}catch(Throwable ignored){}} /*round52 NaN cap kept fail-closed 0.35*/
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(dm.widthPixels,dm.heightPixels,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|
            WindowManager.LayoutParams.FLAG_SECURE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT);
        // Gravity.RIGHT/LEFT explicitly, never START: in Arabic RTL, START
        // resolves to the right edge and x grows leftwards, which inverts
        // drag math written as x=ix+delta (bubble/panel move opposite to
        // the finger). Bubble/panel/FPS keep their current right-edge
        // placement via RIGHT, with drag x inverted to match (x=ix-delta).
        p.gravity=Gravity.TOP|Gravity.LEFT;
        p.windowAnimations=0; // no system window animation flash over the game
        // v17 ROOT FIX: alpha 0 here deadlocked v16 on Muhammad's phone:
        // bubble/panel worked, no FPS number, watchdog toast inside the
        // game = GLSurfaceView surface/frames never arrived while the
        // window was fully transparent (HyperOS/SurfaceFlinger can defer
        // an alpha-0 secure overlay surface indefinitely), and every
        // alpha-raise path was gated on drawnFrame. Start at target
        // alpha instead: EnhanceView fail-open clears TRANSPARENT until
        // the first captured frame, so no black sheet can show.
        view.overlayAlpha=overlayAlpha; p.alpha=overlayAlpha<=0.02f?overlayAlpha:Math.min(overlayAlpha,0.10f); /*round20 initial window pre-EGL-proof: 0.10 until alpha config/first frame, stale tick raises; floor must not exceed device obscuring cap*/ viewParams=p; overlayUp=p.alpha>0.01f;
        if(android.os.Build.VERSION.SDK_INT>=28)
            p.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        view.surfaceFail=()->failCapture(myView,gen); view.surfaceGone=()->mainH.post(()->{if(view==myView&&!destroyed&&!stopping){boolean wasDrawn=currentSurfaceDrawn;currentSurfaceDrawn=false;if(wasDrawn){surfaceReadyMs=System.currentTimeMillis();surfaceRecoveryTried=false;} /*round54 destroy flapping refreshed 45s bound forever, alpha cap 0.10/0.35 zombie*/reconcileRenderHidden();setOverlayAlpha(overlayWant());}}); /*round51 surface destruction invisible: sticky drawn, full alpha over undefined buffer, heartbeat stop*/ // producer creation failed after retries: honest fast stop, not zombie bubble
        view.setSurfaceReady(surface->{ // GL thread: snapshot + post only.
            // createVirtualDisplay/setSurface are binder calls; running
            // them here stalled the GL thread (first frame), and running
            // them on main froze the bubble. The capture worker serialises
            // create/setSurface/resize so they can never interleave.
            MediaProjection mp; VirtualDisplay existing; boolean create=false;
            synchronized(CaptureService.this){
                if(view!=myView||destroyed||stopping||proj==null||surface==null||!surface.isValid()) return;
                if(surface!=boundSurface){if(currentSurfaceDrawn){surfaceReadyMs=System.currentTimeMillis();surfaceRecoveryTried=false;surfaceExtends=0;}else if(surfaceExtends<2){surfaceExtends++;surfaceReadyMs=System.currentTimeMillis();surfaceRecoveryTried=false;} /*round44 second recreation near deadline killed 1s-old surface; capped extensions vs flap*/ currentSurfaceDrawn=false;} /*round32 flapping surfaces reset 15/45s recovery deadlines forever*/ /*recreated GL surface must re-prove a drawn frame; drawnFrame alone was sticky zombie*/
                mp=proj; existing=vd;
                if(existing==null){
                    // one VD per projection: second create throws on Android 14+
                    if(vdCreating&&vdCreatingGen==gen){pendingSurface=surface;pendingGen=gen;return;}
                    vdCreating=true; vdCreatingGen=gen; create=true; } }
            if(!drawnFrame&&!myView.eglAlphaOk)mainH.post(()->{if(view==myView&&!drawnFrame&&!myView.eglAlphaOk)setOverlayAlpha(Math.max(overlayWant()>0f?Math.min(0.10f,overlayAlpha):0f,Math.min(0.02f,overlayAlpha))); /*round28 surface-ready re-raised deliberate hide*/}); /*round24 visible EGL-alpha0 flash black sheet up to 1s*/ else if(drawnFrame)mainH.post(()->{if(view==myView&&drawnFrame&&!currentSurfaceDrawn)setOverlayAlpha(overlayWant());}); /*round50 drawn recreate kept full alpha over undefined buffer until stale tick; recreated-surface cap applies now*/
            android.os.Handler h=captureWorker();
            if(h==null){ synchronized(CaptureService.this){
                    if(create&&vdCreatingGen==gen)vdCreating=false; } return; }
            if(existing!=null){ h.post(()->{
                // No surface.isValid() precondition: if this surface was
                // already released by a second recreation, bindSurface
                // falls back to the view's latest cached surface, and a
                // total failure stops the session instead of zombifying.
                if(vd==existing&&view==myView&&proj==mp&&gen==sessionGen
                        &&!destroyed&&!stopping&&surface!=boundSurface
                        &&!bindSurface(existing,surface,myView))
                    failCapture(myView,gen); });
                return; }
            boolean posted=h.post(()->{
                VirtualDisplay created=null; Throwable err=null; android.view.Surface usedSurface=surface;
                int[] cs=captureSize(); int dpi=captureDpi();
                try{ // AUTO_MIRROR only: no PUBLIC (would expose the
                    // display to other apps) and no OWN_CONTENT_ONLY /
                    // PRESENTATION (would break mirroring). Whether the
                    // content is one app (Silver Palace) or the whole
                    // screen comes from the consent token, not these flags.
                    created=mp.createVirtualDisplay("aigfx",cs[0],cs[1],dpi,
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,surface,null,null); }
                catch(Throwable e){ err=e; }
                if(created==null){ // surface may have been released by a GL recreate while this task queued; a newer valid one is already pending/cached (bindSurface path already falls back, creation did not)
                    android.view.Surface alt=null;
                    synchronized(CaptureService.this){ if(pendingGen==gen)alt=pendingSurface; }
                    if(alt==null||alt==surface||!alt.isValid())alt=myView.cachedSurface;
                    if(alt!=null&&alt!=surface&&alt.isValid()){
                        try{ created=mp.createVirtualDisplay("aigfx",cs[0],cs[1],dpi,
                            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,alt,null,null); err=null; usedSurface=alt; }
                        catch(Throwable e){ err=e; } } }
                if(created==null){ synchronized(CaptureService.this){
                        if(vdCreatingGen==gen)vdCreating=false;
                        if(view==myView&&proj==mp&&gen==sessionGen&&!stopping)vdFailed=true; }
                    android.util.Log.e("aigfx","virtual display failed",err);
                    // Not silent: bubble vanishing with no message read
                    // as a crash. Same wording as failCapture.
                    mainH.postDelayed(()->{if(view==myView&&gen==sessionGen&&!destroyed&&!stopping&&vd==null&&vdFailed)myView.renotifySurface();},1000);
                    scheduleFailStopOnce(myView,gen); /*round45*/ /*round20 same bounded recheck as failCapture*/
                    return; }
                boolean keep; android.view.Surface pend;
                synchronized(CaptureService.this){
                    if(vdCreatingGen==gen)vdCreating=false;
                    pend=pendingGen==gen?pendingSurface:null;
                    if(pendingGen==gen){pendingSurface=null;pendingGen=-1;}
                    keep=view==myView&&!destroyed&&!stopping&&proj==mp&&vd==null&&gen==sessionGen;
                    if(keep){ vd=created;
                        // record creation size so the panel slider's first
                        // resizeCapture does not redundantly vd.resize to
                        // the size the VD already has
                        lastCapW=cs[0];lastCapH=cs[1];lastCapDpi=dpi; boundSurface=usedSurface; vdFailed=false;failToken++;failStopToken=0; if(myView!=null)myView.actualCapW=cs[0]; } }
                if(!keep){ // session stopped/restarted during creation
                    try{created.release();}catch(Throwable ignored){} return; }
                // pend is a newer GL surface that arrived during creation;
                // the surface the vd was created with may already be
                // released. bindSurface falls back to the latest cached
                // surface, and failure here is fatal (see failCapture),
                // never a silent zombie feeding a dead SurfaceTexture.
                if(pend!=null&&pend!=usedSurface&&!bindSurface(created,pend,myView)){
                    failCapture(myView,gen); return; }
                // Scale/content may have changed while creating (the
                // resizeCapture for it saw vd==null and was lost).
                int[] now=captureSize();
                if(now[0]!=cs[0]||now[1]!=cs[1]) resizeCapture(); });
            if(!posted) synchronized(CaptureService.this){
                if(vdCreatingGen==gen)vdCreating=false; }
        });
        // FPS + probe listeners BEFORE addView (like surface-ready): a
        // static first frame drawn before they attached left drawnFrame
        // false / alpha 0 until movement, and the watchdog could kill a
        // healthy session. FPS lives inside the bubble text, NOT a
        // separate window (combined obscuring opacity drops game touches).
        view.setFpsListener(f->{ // GL thread
            if(view!=myView||destroyed||stopping) return;
            boolean first=!drawnFrame; if(f>=0){drawnFrame=true; currentSurfaceDrawn=true; surfaceExtends=0; synchronized(CaptureService.this){if(f==0||myView.lastFrameMs>failRescueMs)failRescues=0;} /*round51 stale FPS report replenished rescue budget without post-rescue frame*/ /*round50 unsync reset lost vs worker increment*/ /*round49 drawn frame proves rescue*/} /*f=-1 hidden-alive sentinel: capture flowing != enhancement drawn; it lifted alpha floor/watchdog*/
            long nowMs=System.currentTimeMillis();
            // Throttle main-thread posts, but never throttle away the
            // overlay-alpha restore: after a stale/hidden gap the game
            // often resumes at the exact same FPS value, and the old
            // f==lastFpsVal skip left enhancement invisible until
            // staleCheck's next 1s tick happened to restore it.
            /* Lost visibility callback: flowing capture frames (f>0 =
               real new frames drawn) prove the captured content is
               visible again; without this the overlay stayed alpha 0
               forever and the hidden caps stopped a healthy session. */
            boolean frameProven=contentState==2&&f>0;
            boolean needAlpha=f==0||!currentSurfaceDrawn||frameProven|| /*round40 recreated surface alpha0.10 restore waited stale tick*/(!overlayUp&&overlayAlpha>0.01f&&contentState!=2&&(!probeFreshNeeded||nowMs>=probeFreshDeadlineMs)&&!compareOff&&!strengthOff()&&!blackCapture&&!misaligned&&!suppressGhost&&myView.thermalFactor>0f); // ghost suppression: overlayWant is 0, posting alpha updates at 4/s was pure main-thread wakeups in-game // alpha cap ~0: needAlpha could never clear, flooding main per frame
            // needAlpha bypasses the unchanged-value skip, not all
            // throttling: if the alpha updateViewLayout keeps failing
            // (window rejected by the OEM), overlayUp never sets and
            // the unthrottled version posted a binder call to main on
            // EVERY frame (60-120/s) for the whole session -- the
            // bubble/panel froze exactly while enhancement was down.
            // 250ms spacing still restores promptly after a stale/
            // hidden gap (last post is then seconds old, so the first
            // restore post is immediate) and caps the failure flood.
            if(!first&&f!=0&&nowMs-lastFpsPostMs<(needAlpha?250:500))return; /*round41 recreated-surface f=0 sentinel throttled away, alpha0.10 up to ~1s*/
            if(!first&&!needAlpha&&f==lastFpsVal)return;
            lastFpsPostMs=nowMs;
            mainH.post(()->{
            if(destroyed||stopping||view!=myView) return; if(f>=0)surfaceRecoveryTried=false; /*round35 f=-1 hidden-alive posts reset flag 1/s: forceRebind loop, 45s stop unreachable, alpha 0.10 zombie*/
            // First drawn frame too: excluding it left the bubble at
            // plain "AI" for ~0.5-1s (throttle + unchanged-value skip)
            // after enhancement was already up, reading as half-started.
            if(bubble!=null&&f>0&&f!=lastFpsVal){lastFpsVal=f;if(myView.thermalFactor>0f&&!myView.renderHidden)bubble.setText("AI\n"+f);} // f==0 is the first-drawn sentinel, not 0 FPS
            else if(bubble!=null&&f==0&&first&&myView.thermalFactor>0f&&!myView.renderHidden&&contentState!=2)bubble.setText("AI\n•"); /*round34 dot signalled working while black/misalign-hidden alpha0*/ /*static first frame: plain AI forever read as not started*/
            if(f==0&&!first){if(!blackCapture)blackCount=Math.max(blackCount,1);if(!misaligned)misalignCount=Math.max(misalignCount,2);} /*round42 bind recovery unprimed dark/offset sheet 2-3s*/ if(suppressGhost&&myView.lastFrameMs>ghostFrameMs&&System.currentTimeMillis()-ghostSinceMs>=400) /*round51*/
                suppressGhost=false;
            if(first&&f>=0&&uiMovedWhileHidden&&contentState!=2){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);} /*round38*/
            if(frameProven&&contentState==2&&(hiddenSinceMs==0||System.currentTimeMillis()-hiddenSinceMs>2000)){long hiddenFor=hiddenSinceMs>0?System.currentTimeMillis()-hiddenSinceMs:0;contentState=1;reconcileRenderHidden();hiddenSinceMs=0;hiddenToastShown=false;watchdogTries=0;visibleSinceMs=System.currentTimeMillis();if(drawnFrame&&hiddenFor>2000)needFreshProbe();if(drawnFrame)grantPreview(60000);if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}} /*lost-callback return bypassed ghost/probe: captured panel ghost + stale black sheet*/ // f is a >=1s window: one queued pre-hide frame resurrecting frozen sheet over launcher for up to 180s; lost-callback return after real absence still recovers on later reports
            if(contentState!=2&&!compareOff) setOverlayAlpha(overlayWant()); }); });
        view.probeL=s->{ if(view!=myView||destroyed||stopping)return;
            mainH.post(()->{ if(view==myView&&!destroyed&&!stopping)onProbe(s); }); };
        resizeCapture(); reconcileRenderHidden(); /*round23 holder size/renderHidden after addView raced GL surface creation: full-res surface then shrink, direct-copy frames at strength0/thermal*/
        try{ wm.addView(view,p); }
        catch(Throwable e){ android.util.Log.e("aigfx","overlay window rejected",e);
            return failStart("ما كدر يعرض التحسين فوق اللعبة — فعّل «عرض النوافذ المنبثقة أثناء التشغيل في الخلفية» من إعدادات التطبيق"); }
        // holder fixed size set pre-addView above; vd still null here,
        // creation reads captureSize() itself
        // 12s, not 6: single-app flow needs time to open the game after
        // the consent dialog. EnhanceView reports the first drawn frame
        // immediately, so no extra lag allowance is needed here.
        lastWatchdogMs=System.currentTimeMillis();mainH.postDelayed(watchdog,45000); mainH.postDelayed(staleCheck,1000); /*round44 stamp*/

        // Floating bubble + control panel (Muhammad design)
        bubble=new Button(this); bubble.setText(view.thermalFactor<=0f?"AI\nحرارة":"AI"); bubble.setTextColor(Color.WHITE);
        if(strengthOff()||overlayAlpha<=0.01f)reconcileRenderHidden(); // saved strength 0 / alpha cap ~0: do not burn direct-copy passes until first stale tick
        if(view.thermalFactor<=0f){reconcileRenderHidden(); // start-at-CRITICAL was silent: badge/toast only fired on crossing, initial call old==f==0
          try{Toast.makeText(this,"الهاتف حار هواي — التحسين واقف مؤقتاً حتى يبرد",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}}
        bubble.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        bubble.setContentDescription("فتح خيارات تحسين الجرافك — ضغط طويل يوقف التحسين");
        {android.graphics.drawable.StateListDrawable bg=new android.graphics.drawable.StateListDrawable();
         bg.addState(new int[]{android.R.attr.state_pressed},bubbleBg(true));
         bg.addState(new int[]{},bubbleBg(false));
         bubble.setBackground(bg);bubble.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,14); // DIP not SP: large fontScale clipped "AI\n60" out of the 50dp oval
         // "AI\n60" is two lines: a single-line Button theme collapsed
         // it to one clipped line inside the oval.
         bubble.setSingleLine(false);bubble.setMaxLines(2);
         bubble.setLineSpacing(0f,0.9f);bubble.setPadding(0,0,0,0);
         bubble.setGravity(Gravity.CENTER);bubble.setIncludeFontPadding(false);
         bubble.setMinWidth(0);bubble.setMinimumWidth(0);bubble.setMinHeight(0);bubble.setMinimumHeight(0);
         // Clip to an oval outline: even if an OEM skin draws a
         // rectangular background/shadow behind the Button, the window
         // can only ever show the round bubble, never a black square.
         bubble.setClipToOutline(true);
         bubble.setOutlineProvider(new android.view.ViewOutlineProvider(){
             public void getOutline(android.view.View v,android.graphics.Outline o){
                 o.setOval(0,0,v.getWidth(),v.getHeight()); }});
         // No theme tint (darkens the gradient toward black on OEM
         // skins) and no default rectangular ripple foreground flashing
         // a square over the oval on press.
         try{bubble.setBackgroundTintList(null);bubble.setForeground(null);}catch(Throwable ignored){}
         bubble.setStateListAnimator(null);bubble.setElevation(0f);bubble.setAllCaps(false);}
        bubbleSize=Math.max(96,Math.round(50*dm.density));
        WindowManager.LayoutParams bp=new WindowManager.LayoutParams(bubbleSize,bubbleSize,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NO FLAG_SECURE here or on the panel: Android records
            // secure windows as black boxes in the capture, and the
            // overlay then draws that black square back over the game
            // (Muhammad's video bug). Only the fullscreen overlay is
            // secure (anti feedback-loop); the opaque bubble/panel
            // cover their own captured ghost.
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_SPLIT_TOUCH|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT); // split-touch: second-finger tap while joystick held; hardware: no software-render jank
        // Bubble alpha 1, not 0.79: the 0.8 obscuring cap only governs
        // touches PASSING THROUGH a not-touchable window to the game.
        // The bubble is touchable and consumes its own square anyway, so
        // capping it only dimmed it and let its captured ghost show
        // through under it in whole-screen capture.
        bp.gravity=Gravity.TOP|Gravity.RIGHT; bp.alpha=1f; bp.windowAnimations=0;
        {android.content.SharedPreferences sp0=getSharedPreferences("aigfx",MODE_PRIVATE);
         int mx=Math.round(16*dm.density);bp.x=Math.max(mx,Math.min(Math.max(mx,dispW-bubbleSize-mx),prefInt(sp0,"bubbleX",mx)));
         bp.y=clampWinY(prefInt(sp0,"bubbleY",240),bubbleSize);}
        if(android.os.Build.VERSION.SDK_INT>=28)bp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        bubbleParams=bp;
        try{ wm.addView(bubble,bp); } // escape hatch first: panel build must never delay/kill it
        catch(Throwable e){ android.util.Log.e("aigfx","bubble window rejected",e);
            return failStart("ما كدر يعرض فقاعة AI فوق اللعبة — فعّل «عرض النوافذ المنبثقة أثناء التشغيل في الخلفية» من إعدادات التطبيق"); }
        if(overlayAlpha<0.6f) // device obscuring-touch cap: near-zero OR moderately low (0.3-0.5 looked "started but barely does anything" with no word)
            // enhancement would be invisible while FPS/bubble look
            // healthy, which reads as "started but does nothing".
            try{Toast.makeText(this,overlayAlpha<0.1f?"الجهاز مخلي التحسين شفاف تقريباً حتى لمس اللعبة يوصل — الصورة ما راح تتغير هواي":"الجهاز مخلي التحسين أخف من المعتاد حتى لمس اللعبة يوصل",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
        bubble.setOnClickListener(v->{if(stopping||destroyed)return;
            if(panelScroll!=null&&panelScroll.isAttachedToWindow()){
                // impatient second tap queued during deferred build must not close the panel it just auto-opened
                if(panelScroll.getVisibility()==android.view.View.VISIBLE&&System.currentTimeMillis()-panelAutoOpenMs<100 /*round28 deliberate tap dead press*/)return;
                setPanelVisible(panelScroll.getVisibility()!=android.view.View.VISIBLE); }
            else if(panelScroll!=null&&panelBuildTask!=null){
                // panel window detached/suppressed: setPanelVisible would
                // throw+rollback forever (dead press). Rebuild it.
                try{if(wm!=null)wm.removeView(panelScroll);}catch(Throwable ignored){}
                panelScroll=null;panelStatus=null;showBtn=null;panelParams=null;panel=null;wetBar=null;qBtns=null;clearPanelDragCount(); /*round54 detached rebuild leaked drag counter alpha0 60s*/
                compareSw=null;charSw=null;buildSw=null;plantSw=null;flushSliderPersists();sliderReg.clear(); /*round51 detached rebuild silently cancelled compare; rebuilt switch restores it, clear only on build failure*/
                panelBuilding=true;pendingPanelOpen=true;mainH.post(panelBuildTask); }
            else if(panelBuilding) pendingPanelOpen=true; // tap (never toggle-cancel: a second impatient tap must not read as dead)
                // during the deferred build queues the open instead of
                // reading as a dead press
            else if(panelBuildTask!=null){
                // Panel build failed once (e.g. HyperOS rejected the
                // deferred addView because the app had just backgrounded
                // to the game: separate background pop-up permission).
                // A bubble tap is a user gesture with the session live,
                // so retry the same build task and queue the open
                // instead of leaving the panel dead for the whole
                // session. The task's gen check still guards staleness,
                // and its catch cleared every partial control ref.
                panelBuilding=true; pendingPanelOpen=true;
                mainH.post(panelBuildTask); }
            else try{Toast.makeText(this,"نافذة الخيارات ما فتحت — ضغط طويل على الفقاعة يوقف التحسين",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}});
        // accessibility long-click registered BEFORE the panel build: the
        // touch listener below consumes raw touches, so this is the only
        // long-press path TalkBack can reach, and it must survive a
        // panel-build failure.
        bubble.setOnLongClickListener(v->{ bubbleDownMs=0; bubbleLongPress.run(); return true; });
        // Panel build is best-effort AND deferred: building ~60 views
        // synchronously here blocked the main thread before the bubble's
        // first draw/touch (black square, dead press, frozen game), and
        // any failure used to kill the whole session. Post it 60ms out:
        // the bubble draws and its touch listener (installed below,
        // synchronously) works first; a tap in the gap queues the open
        // via pendingPanelOpen. Failure degrades to bubble-only
        // (long-press/notification stop) instead of killing capture.
        panelBuilding=true; pendingPanelOpen=false;
        panelBuildTask=()->{
          if(gen!=sessionGen||destroyed||stopping){
              panelBuilding=false;pendingPanelOpen=false;return; }
          try{
        panel=new LinearLayout(this); panel.setOrientation(LinearLayout.VERTICAL);
        {android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setColor(0xFF101428);g.setCornerRadius(18*dens);g.setStroke(Math.max(1,Math.round(dens)),0x557B2FF7);panel.setBackground(g);}  panel.setPadding(Math.round(14*dens),Math.round(10*dens),Math.round(14*dens),Math.round(10*dens)); // panel stays VISIBLE; only panelScroll toggles; opaque bg hides its captured ghost
        LinearLayout header=new LinearLayout(this); header.setOrientation(LinearLayout.VERTICAL);
        header.setMinimumHeight(Math.round(48*dens)); header.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView title=new TextView(this); title.setText("جودة وقوة التحسين  ⠿"); title.setTextColor(Color.WHITE); title.setTextSize(18);
        title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); header.addView(title);
        TextView hint=new TextView(this);
        hint.setText("اسحب العنوان لتحريك النافذة • ضغط طويل على فقاعة AI يوقف التحسين");
        hint.setTextColor(0xFF9AA7CC); hint.setTextSize(12); header.addView(hint);
        panel.addView(header);
        panelStatus=new TextView(this); panelStatus.setTextColor(0xFF9FD8FF); panelStatus.setTextSize(12); panelStatus.setMinLines(2); /*round31 1Hz status relayout jumped panel height*/
        panelStatus.setText("الحالة: جاري البدء…"); panel.addView(panelStatus);
        showBtn=new Button(this); showBtn.setText("أنا داخل اللعبة — أظهر التحسين"); styleBtn(showBtn,0xFF123B2A,0xFF1D7F4A);
        showBtn.setVisibility(android.view.View.GONE);
        showBtn.setOnClickListener(v->{boolean blackDeadProbe=blackCapture&&view!=null&&view.probeFailed; boolean probeDead=view!=null&&view.probeFailed; if(contentState!=2&&!geometryMisaligned&&!misaligned&&!probeDead)return; if(probeDead&&!blackCapture&&contentState!=2&&!geometryMisaligned&&!misaligned){blackCapture=true;manualHidden=true;blackSinceMs=System.currentTimeMillis();reconcileRenderHidden();setOverlayAlpha(0f);try{Toast.makeText(this,"أخفيت طبقة التحسين — دوس الزر مرة ثانية حتى ترجع",Toast.LENGTH_SHORT).show();}catch(Throwable ignored){}return;} /*round54 dead probe black sheet no manual escape*/ if(blackDeadProbe){blackCapture=false;manualHidden=false;blackToastShown=false;blackCount=0;} /*round53 manual override, probe dead*/ if(geometryMisaligned||misaligned){geometryMisaligned=false;misaligned=false;misalignToastShown=false;geoOverrideW=contentW;geoOverrideH=contentH;} /*round40 probe-misalign recovery button was dead press / looped*/ /*round38 recovery looped: needFreshProbe->adopt re-tripped stale dims forever*/ /*round37 manual geometry recovery, probe re-decides*/ /*round24 stuck-hidden static scene: exact v16 symptom, manual recovery*/
          contentState=1;hiddenSinceMs=0;hiddenToastShown=false;watchdogTries=0;visibleSinceMs=System.currentTimeMillis();
          needFreshProbe();grantPreview(60000);reconcileRenderHidden();
          if(view!=null)view.poke(); if(drawnFrame&&!currentSurfaceDrawn)forceRebind();
          if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}else setOverlayAlpha(overlayWant());
          showBtn.setVisibility(android.view.View.GONE);});
        panel.addView(showBtn);
        // Stop/close at the TOP: buried after 11 sliders they were below the
        // fold in landscape, so a frozen-looking panel had no visible exit.
        {LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.HORIZONTAL);
         Button stopB=new Button(this); stopB.setText("إيقاف التحسين"); styleBtn(stopB,0xFF3B1220,0xFF7F1D3A);
         stopB.setOnClickListener(v->{if(pendingStart){cancelPending=true;pendingStart=false;}stopSession();}); // user stop cancels pending restart too
         Button close=new Button(this); close.setText("إغلاق النافذة"); styleBtn(close,0xFF1B2340,0xFF2A3560);
         close.setOnClickListener(v->setPanelVisible(false));
         LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f);
         rp.setMarginEnd(8); row.addView(stopB,rp);
         row.addView(close,new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.WRAP_CONTENT,1f));
         panel.addView(row);}
        String[] q={"حدة قصوى","انعكاسات","طبيعة زاهية","شخصيات","إضاءة ذكية","Silver Palace: مطر وانعكاس أرض"};
        // preset is fixed at start in v1; quality buttons restart hint
        qBtns=new Button[q.length];
        LinearLayout qRow=null;
        for(int i=0;i<q.length;i++){final int idx=i;Button b=new Button(this);b.setText(q[i]);qBtns[i]=b;
          b.setOnClickListener(v->{if(view==null||stopping||destroyed||vdFailed)return;
            clearCompare(); // like applyPreset: else strength stays 0 under compare
            if(idx!=view.preset){view.preset=idx;view.wet=EnhanceView.PRESET[idx][5];} // re-tap same preset must not reset the wet slider (home path already guards this)
            if(contentState!=2&&drawnFrame){grantPreview(30000);
                if(!compareOff)setOverlayAlpha(overlayWant());} // no drawn frame yet: alpha over black surface = dark sheet staleCheck cannot hide
            view.poke();
            if(wetBar!=null)wetBar.setProgress(Math.round(view.wet*100));
            try{getSharedPreferences("aigfx",MODE_PRIVATE).edit().putInt("preset",idx).apply();}catch(Throwable ignored){}
            paintQ();});
          styleBtn(b,0xFF1B2340,0xFF2A3560);
          if(i%2==0){qRow=new LinearLayout(this);qRow.setOrientation(LinearLayout.HORIZONTAL);panel.addView(qRow);}
          LinearLayout.LayoutParams qp=new LinearLayout.LayoutParams(0,LinearLayout.LayoutParams.MATCH_PARENT,1f);
          if(i%2==0)qp.setMarginEnd(8); qRow.addView(b,qp);}
        paintQ();
        // compare toggle owns strength while on: moving this slider then
        // must not silently re-enable enhancement under a checked toggle
        panel.addView(slider("قوة التحسين",100,200,v->{boolean wasOff=strengthOff()&&!compareOff; view.strength=compareOff?0f:v/100f;
            if(!compareOff&&(wasOff!=strengthOff())){ if(wasOff){needFreshProbe(); if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}} reconcileRenderHidden(); } })); // crossing 0 hides/shows the sheet; recovery needs a fresh probe like compare (black/misalign state went stale hidden)
        {android.content.SharedPreferences sp0=getSharedPreferences("aigfx",MODE_PRIVATE);
         if(!prefBool(sp0,"capScaleV2",false)){sp0.edit().putBoolean("capScaleV2",true)
            .putInt("دقة التحسين (أقل=أخف/أبرد)",75).apply();}
         if(!prefBool(sp0,"visibleV19",false)){android.content.SharedPreferences.Editor ed0=sp0.edit().putBoolean("visibleV19",true);
            if(prefInt(sp0,"دقة التحسين (أقل=أخف/أبرد)",75)<=75)ed0.putInt("دقة التحسين (أقل=أخف/أبرد)",85); /*75% capture: overlay 75% weight, zero energy above 0.75 Nyquist, net softer than game = nothing changed; 85% +28% pixels*/
            if(prefInt(sp0,"Denoise (تنظيف ضجيج)",100)>=100)ed0.putInt("Denoise (تنظيف ضجيج)",70);
            ed0.apply();}}
        panel.addView(slider("دقة التحسين (أقل=أخف/أبرد)",85,40,100,v->{
            view.captureScale=Math.max(0.4f,Math.min(1f,v/100f));
            if(!scaleInitDone){ scaleInitDone=true; resizeCapture(); }
            else { mainH.removeCallbacks(captureResizeDebounce);
                   resizeDebouncePending=true;
                   mainH.postDelayed(captureResizeDebounce,250); } }));
        panel.addView(slider("قوة الانعكاسات",100,200,v->view.refl=v/100f));
        panel.addView(slider("Structure Intensity (تفاصيل)",100,200,v->view.structure=v/100f));
        panel.addView(slider("Tone Intensity (إضاءة/ألوان)",100,200,v->view.tone=v/100f));
        panel.addView(slider("Denoise (تنظيف ضجيج)",70,100,v->view.denoise=v/100f));
        panel.addView(slider("ثبات الصورة (ضد الوميض)",55,100,v->view.temporal=v/100f));
        // Wet is preset-owned at start (Silver Palace rain vs dry presets):
        // a saved wet from the previous session must not override the
        // preset Muhammad just chose. forceInit ignores the saved value.
        LinearLayout wetRow=slider("أرض مبللة/مطر",Math.round(view.wet*100),0,100,v->view.wet=v/100f,true);
        panel.addView(wetRow);
        wetBar=(SeekBar)wetRow.getChildAt(1); // not sliderReg tail: reorder-safe
        {LinearLayout aiRow=slider("تفاصيل AI (Real-ESRGAN — غير مضمّن بعد)",0,0,100,v->view.aiDetail=v/100f,true); // forceInit: a saved value from an older build must not apply while the model is not bundled and the slider is disabled
         aiRow.setAlpha(0.45f); ((SeekBar)aiRow.getChildAt(1)).setEnabled(false); panel.addView(aiRow);}
        panel.addView(slider("ضباب تقريبي (مو MiDaS بعد)",0,100,v->view.depthAmt=v/100f));
        // honest AI status: probe bundled model assets, never claim absent AI
        try{TextView aiSt=new TextView(this);aiSt.setTextColor(0xFF9FD8FF);aiSt.setTextSize(12);
         java.util.HashSet<String> assets=new java.util.HashSet<>();
         try{String[] mf=getAssets().list("models");
             if(mf!=null)for(String f:mf)assets.add("models/"+f);}catch(Exception ignored){}
         StringBuilder sb=new StringBuilder();
         for(AiModels.Spec s:AiModels.all())
             sb.append(AiModels.statusAr(s,AiModels.probe(s,assets,false,false))).append("\n");
         aiSt.setText(sb.toString().trim());panel.addView(aiSt);}catch(Throwable ignored){}
        compareSw=toggle("مقارنة قبل/بعد (إطفاء التحسين)",v->{flushSliderPersists();boolean wasCompare=compareOff;compareOff=v;if(wasCompare&&!v){needFreshProbe();if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);}} /*round29 compare-off recovery raised alpha over captured ghost*/ // panel-build init v=false blanked enhancement ~0.8s for no reasonreconcileRenderHidden(); // immediate: stale tick lag left compare recovery absent ~1s / hidden entry burning passes
            // clamp + type-guard: the raw pref bypassed the slider's
            // 0..200 clamp, so a stale/corrupt value restored strength
            // far outside the UI range when compare was switched off
            view.strength=v?0f:Math.max(0,Math.min(200,
                prefInt(getSharedPreferences("aigfx",MODE_PRIVATE),"قوة التحسين",100)))/100f;
            reconcileRenderHidden(); // after strength restore: reconcile above saw strength 0 and left renderHidden stuck until stale tick
            if(contentState!=2&&(v||drawnFrame))setOverlayAlpha(v?0f:overlayWant());}); // panel-build init (v=false) must not raise alpha before first drawn frame
        panel.addView(compareSw);
        charSw=toggle("تحسين الشخصيات",v->view.charE=v?1f:0f); panel.addView(charSw);
        buildSw=toggle("تحسين البنايات",v->view.buildE=v?1f:0f); panel.addView(buildSw);
        plantSw=toggle("تحسين النباتات",v->view.plantE=v?1f:0f); panel.addView(plantSw);
        Button resetB=new Button(this); resetB.setText("إعادة ضبط القيم"); styleBtn(resetB,0xFF1B2340,0xFF2A3560);
        resetB.setOnClickListener(v->{if(stopping)return;
          // One batched editor for all sliders: an edit().apply() per
          // slider copied/committed the whole prefs map ~11 times on
          // the main thread for a single reset tap.
          android.content.SharedPreferences.Editor ed=
            getSharedPreferences("aigfx",MODE_PRIVATE).edit();
          for(Object[] r:sliderReg){SeekBar sb=(SeekBar)r[0];int init=(Integer)r[1];
            sb.setProgress(init); // listener fires only if value changed...
            ((java.util.function.IntConsumer)r[3]).accept(init); // ...so always apply
            ((TextView)r[4]).setText(r[2]+"  "+init+"%");
            ed.putInt((String)r[2],init);}
          if(view!=null&&wetBar!=null){int wv=Math.round(EnhanceView.PRESET[Math.max(0,Math.min(5,view.preset))][5]*100);
            wetBar.setProgress(wv);view.wet=wv/100f;view.poke();
            ed.putInt("أرض مبللة/مطر",wv);}
          ed.apply(); // before toggles: compare-off reads reset strength pref
          // reset means toggles too, else compare stays on with the
          // strength slider showing 100% while strength is really 0.
          // Unchecking compare last restores strength from the reset pref.
          if(charSw!=null)charSw.setChecked(true);
          if(buildSw!=null)buildSw.setChecked(true);
          if(plantSw!=null)plantSw.setChecked(true);
          if(compareSw!=null)compareSw.setChecked(false);
          if(view!=null){if(contentState!=2&&drawnFrame){grantPreview(30000);setOverlayAlpha(overlayWant());}view.poke();} /*already-default reset fired no listeners: stale-hidden sheet stayed invisible*/
          Toast.makeText(this,"رجعت القيم الافتراضية",Toast.LENGTH_SHORT).show();}); panel.addView(resetB);
        // LinearLayout children default to WRAP_CONTENT: sliders/buttons
        // would hug the start edge at their minimum width inside the panel.
        for(int i=0;i<panel.getChildCount();i++){
            android.view.View ch=panel.getChildAt(i);
            LinearLayout.LayoutParams clp=new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.topMargin=i==0?0:Math.round(4*dens); ch.setLayoutParams(clp); }
        panelMaxH=Math.min(Math.min((int)(dispH*0.85f),2400),Math.max(240,dispH-32));
        // Cap measured height so the window wraps content: a fixed 85%-tall
        // transparent window would swallow game touches where no panel is drawn.
        panelScroll=new ScrollView(this){
            protected void onMeasure(int w,int h){ super.onMeasure(w,
                MeasureSpec.makeMeasureSpec(panelMaxH,MeasureSpec.AT_MOST)); } };
        // MATCH_PARENT width: ScrollView's default child params are
        // WRAP_CONTENT, so the panel shrank to its widest child and
        // sliders/buttons hugged a narrow column on wide screens.
        panelScroll.addView(panel,new android.widget.FrameLayout.LayoutParams(
            android.view.ViewGroup.LayoutParams.MATCH_PARENT,
            android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        panelScroll.setVisibility(android.view.View.GONE);
        // No rectangular overscroll glow / fading edge over the rounded
        // panel corners.
        panelScroll.setOverScrollMode(android.view.View.OVER_SCROLL_NEVER);
        panelScroll.setVerticalFadingEdgeEnabled(false); panelScroll.setVerticalScrollBarEnabled(false); // grey rectangular thumb over rounded corner = black-square class artifact
        panelWanted=Math.max(560,Math.round(300*dens)); // dens, not the start-time dm: rotation may precede this deferred build
        WindowManager.LayoutParams pp=new WindowManager.LayoutParams(
            Math.min(panelWanted,Math.max(280,dispW-Math.round(32*dens))) /*16dp margins both sides: dispW-24 let panel extend offscreen-left on narrow/high-density*/,
            WindowManager.LayoutParams.WRAP_CONTENT,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            // NOT_TOUCHABLE while hidden; setPanelVisible clears it on
            // show. A GONE/alpha-0 window must never eat game touches.
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE|WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN|WindowManager.LayoutParams.FLAG_SPLIT_TOUCH|WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT); // split-touch + hardware, NO FLAG_SECURE (see bubble)
        // alpha 0 while GONE (setPanelVisible raises it on show): a
        // hidden 0.98-alpha window must not obscure game touches.
        pp.gravity=Gravity.TOP|Gravity.RIGHT; pp.alpha=0f; pp.x=24; pp.windowAnimations=0;
        pp.y=clampWinY(bp.y+bubbleSize+12,panelMaxH);
        if(android.os.Build.VERSION.SDK_INT>=28)pp.layoutInDisplayCutoutMode=WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        panelParams=pp;
        wm.addView(panelScroll,pp);
        // Drag panel by its title/hint so it never permanently covers game
        // controls. The panel lives in a ScrollView, which intercepts
        // vertical moves and would scroll instead of dragging (sending us
        // ACTION_CANCEL): disallow intercept for the whole gesture.
        class PanelDrag implements android.view.View.OnTouchListener{float dx,dy;int ix,iy;boolean moved;int pid=-1; /*round44 split-touch: header finger lift = POINTER_UP only, counter leaked alpha0 forever*/ // separate instance per view: shared dx/ix made title+hint two-finger drag jump
          public boolean onTouch(android.view.View v,MotionEvent e){
            int a=e.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){ // title/hint are rectangles: no bubble ellipse test here (corners scrolled instead of dragging)
              dx=e.getRawX();dy=e.getRawY();moved=false;pid=e.getPointerId(0);
              if(panelParams==null) return false;
              ix=panelParams.x;iy=panelParams.y;
              if(panelScroll!=null)panelScroll.requestDisallowInterceptTouchEvent(true);
              return true;}
            if(a==MotionEvent.ACTION_POINTER_DOWN) return true; // keep dragging with finger 1
            if(a==MotionEvent.ACTION_POINTER_UP&&e.getPointerId(e.getActionIndex())==pid){
              pid=-1; if(panelScroll!=null)panelScroll.requestDisallowInterceptTouchEvent(false);
              if(moved){moved=false;if(panelDragCounted){panelDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);}if(drawnFrame&&contentState!=2)grantPreview(30000);suppressGhostAfterUiMove(true); /*round47 panel moved pre-first/hidden left ghost*/} return true;}
            if(a==MotionEvent.ACTION_POINTER_UP&&panelParams!=null){
              // Rebase onto the remaining finger: getRawX() switches to
              // it after the lift, and without rebasing the panel jumps
              // by the distance between the two fingers.
              int rem=e.getActionIndex()==0?1:0;
              if(e.getPointerCount()>rem){
                dx=e.getRawX()+(e.getX(rem)-e.getX(0));
                dy=e.getRawY()+(e.getY(rem)-e.getY(0));
                ix=panelParams.x;iy=panelParams.y; }
              return true;}
            if(a==MotionEvent.ACTION_MOVE&&pid>=0&&panelParams!=null&&panelScroll!=null){
              int nx=clampPanelX(ix-(int)(e.getRawX()-dx),panelParams.width);
              int ph=panelScroll.getHeight()>0?panelScroll.getHeight():panelMaxH;
              int ny=clampWinY(iy+(int)(e.getRawY()-dy),ph); // clamp by real height + system-bar margins
              if(Math.abs(nx-panelParams.x)>=2||Math.abs(ny-panelParams.y)>=2){
              // commit only on success: mutating first left params
              // claiming a position the window never reached, and the
              // >=2px diff check then suppressed every retry
              int ox=panelParams.x,oy=panelParams.y;panelParams.x=nx;panelParams.y=ny;
              try{wm.updateViewLayout(panelScroll,panelParams);if(!panelDragCounted){panelDragCounted=true;if(uiDragCount==0)uiDragSinceMs=System.currentTimeMillis();uiDragCount++;}moved=true; /*round48 re-count after expiry*/uiDragSinceMs=System.currentTimeMillis(); /*round45 long drag expiry ghost*/ /*round42*/if(!singleAppProven&&drawnFrame&&contentState!=2)setOverlayAlpha(0f); /*round41 captured panel ghost trail during drag*/}
              catch(Throwable ignored){panelParams.x=ox;panelParams.y=oy;}} return true;}
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){ pid=-1;
              if(panelScroll!=null)panelScroll.requestDisallowInterceptTouchEvent(false);
              if(moved){moved=false;if(panelDragCounted){panelDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);}if(drawnFrame&&contentState!=2)grantPreview(30000);suppressGhostAfterUiMove(true); /*round47 panel moved pre-first/hidden left ghost*/ /*round42*/ /*round28 panel drag ghost*/ /*round26 panel drag end static stale*/} // whole-screen static scene: captured panel copy ghosted at old spot (bubble drag/close already suppressed)
              return true;}
            return false;}};
        header.setOnTouchListener(new PanelDrag());
          panelBuilding=false;
          // Separate try: a transient updateViewLayout failure on this
          // first open must not fall into the build-failure catch below
          // and destroy a successfully built panel for the whole
          // session. setPanelVisible already rolls its params back on
          // failure, so the next bubble tap simply retries the open.
          if(pendingPanelOpen){pendingPanelOpen=false;panelAutoOpenMs=System.currentTimeMillis();
              try{setPanelVisible(true);}catch(Throwable ignored){}}
          }catch(Throwable panelErr){
            panelBuilding=false;pendingPanelOpen=false;
            android.util.Log.e("aigfx","panel build failed, bubble-only",panelErr);
            try{if(panelScroll!=null&&wm!=null)wm.removeView(panelScroll);}catch(Throwable ignored){}
            panelScroll=null;panelStatus=null;showBtn=null;panelParams=null;panel=null;wetBar=null;qBtns=null;compareSw=null;charSw=null;buildSw=null;plantSw=null;flushSliderPersists();sliderReg.clear();clearCompare();
            if(gen==sessionGen&&!destroyed&&!stopping)
              try{Toast.makeText(this,"نافذة الخيارات ما فتحت — فعّل «عرض النوافذ المنبثقة أثناء التشغيل في الخلفية» والتشغيل التلقائي من إعدادات التطبيق، بعدين دوس فقاعة AI. ضغط طويل يوقف التحسين",Toast.LENGTH_LONG).show();}catch(Throwable ignored){} } };
        mainH.postDelayed(panelBuildTask,60);
        // drag bubble (installed synchronously, before the panel build runs)
        bubble.setOnTouchListener(new android.view.View.OnTouchListener(){
          float dx,dy;int ix,iy,sx,sy;long downEvent;double maxDist;boolean dragging,longCancelled,downInside;
          public boolean onTouch(android.view.View v,MotionEvent e){
            // Use v/bp, never the bubble/bubbleParams fields: cleanup
            // nulls the fields and removes the window while a finger is
            // still down (long-press stop, notification stop), and the
            // ACTION_CANCEL delivered afterwards used to NPE on
            // bubble.setAlpha() — a crash right as it stopped.
            int a=e.getActionMasked();
            double slop=Math.max(48,bubbleSize*0.45f);
            // Long-press cancels on a much smaller movement than tap:
            // a slow drag is a drag, not a hold, and must not stop the
            // session under the finger.
            double holdSlop=Math.max(32,bubbleSize*0.25f);
            if(a==MotionEvent.ACTION_DOWN){float cx=v.getWidth()/2f,cy=v.getHeight()/2f;
              double nx=(e.getX()-cx)/Math.max(1f,cx),ny=(e.getY()-cy)/Math.max(1f,cy);
              if(nx*nx+ny*ny>1.0){downInside=false;return true;} // corner: consume, else Button consumes DOWN and stale dx/downEvent make MOVE jump / UP long-press-stop
              downInside=true;
              dx=e.getRawX();dy=e.getRawY();ix=sx=bp.x;iy=sy=bp.y;
              downEvent=e.getEventTime();bubbleDownMs=android.os.SystemClock.uptimeMillis();maxDist=0;dragging=false;longCancelled=false;
              v.setPressed(true); // pressed oval variant = press registered
              mainH.removeCallbacks(bubbleLongPress);
              mainH.postDelayed(bubbleLongPress,600); return true;}
            if(!downInside) return true; // corner gesture: ignore rest
            if(a==MotionEvent.ACTION_POINTER_DOWN){ // second finger: not a tap
              maxDist=Double.MAX_VALUE;longCancelled=true;
              mainH.removeCallbacks(bubbleLongPress); return true;}
            if(a==MotionEvent.ACTION_POINTER_UP){
              // Rebase onto the remaining finger (see panel drag):
              // otherwise the bubble jumps when finger 1 lifts.
              int rem=e.getActionIndex()==0?1:0;
              if(e.getPointerCount()>rem){
                dx=e.getRawX()+(e.getX(rem)-e.getX(0));
                dy=e.getRawY()+(e.getY(rem)-e.getY(0));
                ix=bp.x;iy=bp.y; }
              return true;}
            if(a==MotionEvent.ACTION_MOVE){
              double dist=Math.hypot(e.getRawX()-dx,e.getRawY()-dy);
              if(dist>maxDist)maxDist=dist;
              if(dist>=holdSlop&&!longCancelled){
                longCancelled=true;mainH.removeCallbacks(bubbleLongPress); }
              if(dist>=holdSlop){dragging=true;uiDragSinceMs=System.currentTimeMillis();if(!bubbleDragCounted){bubbleDragCounted=true;if(uiDragCount==0)uiDragSinceMs=System.currentTimeMillis();uiDragCount++;}} /*round42*/ // visual drag starts early
              // Tap eligibility uses the larger slop, NOT dragging: the
              // old code set moved=true as soon as the visual drag
              // started (~12dp), so ordinary finger roll during a tap
              // silently ate the press and the panel never opened.
              // maxDist is sticky: dragging out and back must not turn
              // into a tap (or long-press stop) on release.
              if(dragging){int mx=Math.round(16*dens);int nx=Math.max(mx,Math.min(Math.max(mx,dispW-bubbleSize-mx),ix-(int)(e.getRawX()-dx)));
              int ny=clampWinY(iy+(int)(e.getRawY()-dy),bubbleSize);
              if(Math.abs(nx-bp.x)>=2||Math.abs(ny-bp.y)>=2){
              int ox=bp.x,oy=bp.y;bp.x=nx;bp.y=ny;
              // commit only on success (see panel drag): a failed
              // update otherwise saved a bubble position the window
              // never reached and suppressed retries via the diff check
              try{if(wm==null)throw new IllegalStateException("no wm");
                  wm.updateViewLayout(v,bp);if(!singleAppProven&&drawnFrame&&contentState!=2)setOverlayAlpha(0f); /*round41 captured bubble ghost crescent during drag*/}
              catch(Throwable ignored){bp.x=ox;bp.y=oy;}}} return true;}
            if(a==MotionEvent.ACTION_CANCEL){
              downInside=false;
              v.setPressed(false); saveBubblePos(bp);
              mainH.removeCallbacks(bubbleLongPress); if(bubbleDragCounted){bubbleDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);} /*round43 duplicate cancel decrement removed*/
              if(dragging&&!stopping&&!destroyed) /*round46 tap-roll 32-58px displaced bubble ghost; round42 out-and-back*/ /*round28 bubble ghost even panel open*/
                  {if(drawnFrame&&contentState!=2)grantPreview(30000); suppressGhostAfterUiMove(false);} else if(dragging&&drawnFrame&&contentState!=2)setOverlayAlpha(overlayWant()); /*round41 drag alpha0 restore*/
              return true;}
            if(a==MotionEvent.ACTION_UP){
              downInside=false;
              v.setPressed(false);
              if(maxDist<slop&&(bp.x!=sx||bp.y!=sy)){ // tap finger-roll displaced it; snap back, don't persist drift
                  int ox=bp.x,oy=bp.y;bp.x=sx;bp.y=sy;
                  try{if(wm!=null)wm.updateViewLayout(v,bp);}catch(Throwable ignored){bp.x=ox;bp.y=oy;} }
              saveBubblePos(bp);
              mainH.removeCallbacks(bubbleLongPress);
              if(bubbleDragCounted){bubbleDragCounted=false;uiDragCount=Math.max(0,uiDragCount-1);} /*round43 P0: UP never decremented drag counter, one drag/tap-roll killed enhancement forever (alpha0, whole-screen never proven)*/
              // Dragged bubble on a static whole-screen scene: its
              // captured copy still sits at the old spot in the overlay
              // frame. Suppress until a new frame (panel open keeps
              // preview instead; closing it suppresses then).
              if(dragging&&!stopping&&!destroyed) /*round46 tap-roll 32-58px displaced bubble ghost; round42 out-and-back*/ /*round34 UP missed round28 CANCEL fix: ghost survived panel-open drag*/
                  {if(drawnFrame&&contentState!=2)grantPreview(30000); suppressGhostAfterUiMove(false);} else if(dragging&&drawnFrame&&contentState!=2)setOverlayAlpha(overlayWant()); /*round41*/
              if(maxDist<slop&&!stopping&&!destroyed){
                // Held >=600ms with no movement already fired the timer
                // above; this is only its main-thread-busy fallback.
                // Event time, not wall clock: if main was busy between
                // DOWN and UP processing, a quick tap must not read as
                // a hold. A hold cancelled by small movement (between
                // holdSlop and tap slop) falls through to a normal
                // click, which opens the panel with its stop button —
                // never a dead press.
                if(e.getEventTime()-downEvent>=600&&!longCancelled){bubbleDownMs=0; /*event-time verified hold: bypass overdue-timer guard*/ bubbleLongPress.run();}
                else v.performClick(); } }
            return true;}});
        // rotation / resize: follow display size, resize capture + overlay.
        // Compare against dispW/dispH, not capW/capH: a single-app content
        // resize changes cap* without any display change, and a later
        // unrelated display event must not undo it back to display size.
        try{ dispL=new android.hardware.display.DisplayManager.DisplayListener(){
          public void onDisplayAdded(int id){}
          public void onDisplayRemoved(int id){}
          public void onDisplayChanged(int id){
            if(id!=android.view.Display.DEFAULT_DISPLAY) return; // ignore our own VirtualDisplay
            // Post to main: this mutates window layout state and calls
            // requestLayout; on a non-main callback thread that throws
            // and the outer catch would skip resizeCapture entirely,
            // leaving capture stretched after rotation.
            mainH.post(()->{ try{
            if(gen!=sessionGen||destroyed||stopping||wm==null||wm.getDefaultDisplay()==null) return;
            DisplayMetrics m2=new DisplayMetrics();
            wm.getDefaultDisplay().getRealMetrics(m2);
            // Density-only change too (display-size zoom: same pixels,
            // new density): the size-only test left bubble/panel at
            // the old density's pixel size and capDpi stale all session.
            if(m2.widthPixels>0&&m2.heightPixels>0&&(m2.widthPixels!=dispW||m2.heightPixels!=dispH
                    ||Math.abs(m2.density-dens)>0.01f)){
              dispW=m2.widthPixels;dispH=m2.heightPixels;
              // No content size reported yet (visibility arrived before
              // the first content-resize): adoptContentSize() would
              // no-op and capture stayed at the OLD orientation's size,
              // stretched over the rotated overlay until a resize
              // callback that may never come (size unchanged). Display
              // size letterboxes correctly; a later content resize
              // still adopts the real task size.
              if(contentState==0||contentW<=0||contentH<=0){capW=dispW;capH=dispH;}
              else adoptContentSize(); // single-app: content size is
              // authoritative, and its resize callback may have beaten
              // this metrics swap on rotation (see contentW/contentH)
              capDpi=Math.max(120,m2.densityDpi);
              if(view!=null){view.dispW=dispW;view.dispH=dispH;}
              // density can change with the display (fold/resolution switch)
              float oldDens=dens;
              dens=Math.max(1f,m2.density);
              bubbleSize=Math.max(96,Math.round(50*m2.density));
              panelWanted=Math.max(560,Math.round(300*m2.density));
              panelMaxH=Math.min(Math.min((int)(dispH*0.85f),2400),Math.max(240,dispH-32));
              // Commit params only on a successful update (same rule
              // as setOverlayAlpha/setPanelVisible): mutating first
              // and swallowing the failure left params claiming the
              // new size/position while the window kept the old one
              // -- overlay stretched, bubble possibly offscreen and
              // unreachable -- with nothing ever retrying it.
              // staleCheck reconciles overlay/bubble from the rolled-
              // back params; the panel re-clamps on its next show.
              if(viewParams!=null&&view!=null){int ow=viewParams.width,oh=viewParams.height;
                viewParams.width=dispW;viewParams.height=dispH;
                try{wm.updateViewLayout(view,viewParams);}
                catch(Throwable e){viewParams.width=ow;viewParams.height=oh;}}
              if(bubbleParams!=null&&bubble!=null){ // keep bubble reachable after rotation
                int ow=bubbleParams.width,oh=bubbleParams.height,ox=bubbleParams.x,oy=bubbleParams.y;
                bubbleParams.width=bubbleSize;bubbleParams.height=bubbleSize;
                {int mx=Math.round(16*dens);bubbleParams.x=Math.max(mx,Math.min(Math.max(mx,dispW-bubbleSize-mx),bubbleParams.x));}
                bubbleParams.y=clampWinY(bubbleParams.y,bubbleSize);
                try{wm.updateViewLayout(bubble,bubbleParams);}
                catch(Throwable e){bubbleParams.width=ow;bubbleParams.height=oh;
                    bubbleParams.x=ox;bubbleParams.y=oy;} }
              if(panelParams!=null&&panelScroll!=null){
                int ow=panelParams.width,ox=panelParams.x,oy=panelParams.y;
                panelParams.width=Math.min(panelWanted,Math.max(280,dispW-Math.round(32*dens))) /*16dp margins both sides: dispW-24 let panel extend offscreen-left on narrow/high-density*/;
                panelParams.x=clampPanelX(panelParams.x,panelParams.width);
                panelParams.y=clampWinY(panelParams.y,panelMaxH);
                panelScroll.requestLayout();
                try{wm.updateViewLayout(panelScroll,panelParams);}
                catch(Throwable e){panelParams.width=ow;panelParams.x=ox;panelParams.y=oy;} }
              resizeCapture();
              // Density-only change: window sizes above use the new
              // density, but panel internals (padding, text px, 44/48dp
              // touch targets) were baked at build time. Rebuild the
              // panel at the new density, preserving open/compare state
              // (compare toggle re-inits from compareOff; sliders from
              // flushed prefs). Bubble text likewise re-sized in px.
              if(Math.abs(dens-oldDens)>0.01f){
                if(bubble!=null)try{bubble.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,14*dens);}catch(Throwable ignored){}
                if(panelScroll!=null&&panelBuildTask!=null&&!panelBuilding){
                  boolean wasOpen=panelScroll.getVisibility()==android.view.View.VISIBLE;
                  try{if(wm!=null)wm.removeView(panelScroll);}catch(Throwable ignored){}
                  panelScroll=null;panelStatus=null;showBtn=null;panelParams=null;panel=null;wetBar=null;qBtns=null;clearPanelDragCount(); /*round54 density rebuild leaked drag counter*/
                  compareSw=null;charSw=null;buildSw=null;plantSw=null;
                  flushSliderPersists();sliderReg.clear();
                  panelBuilding=true;pendingPanelOpen=wasOpen;
                  mainH.post(panelBuildTask); } }
              } }catch(Throwable ignored){} }); } };
          android.hardware.display.DisplayManager dms=
            (android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE);
          if(dms!=null){ dms.registerDisplayListener(dispL,null);
            try{
            // rotation between metrics read (start) and registration
            // produced no callback: dispW/H stale all session, bubble
            // possibly offscreen. Reconcile once now.
            DisplayMetrics m3=new DisplayMetrics();
            if(wm!=null&&wm.getDefaultDisplay()!=null){wm.getDefaultDisplay().getRealMetrics(m3);
              if(m3.widthPixels>0&&(m3.widthPixels!=dispW||m3.heightPixels!=dispH
                  ||Math.abs(m3.density-dens)>0.01f))
                dispL.onDisplayChanged(android.view.Display.DEFAULT_DISPLAY);} }catch(Throwable ignored){} }
        }catch(Throwable ignored){ dispL=null; } // optional: never kill capture for this
        // thermal governor: hotter phone -> gentler enhancement; at
        // CRITICAL+ (4/5/6) Android is asking apps to stop adding heat,
        // so enhancement cuts to the exact-copy bypass instead of
        // running all three passes at LQ indefinitely.
        try{ if(android.os.Build.VERSION.SDK_INT>=29){
          android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
          if(pm!=null){ thermL=status->{ float f=status>=4?0f:status==3?0.50f:status==2?0.72f:status==1?0.92f:1f;
              // identity: a queued callback from a previous session must
              // not overwrite this session's freshly-read thermal factor
              if(gen==sessionGen&&view==myView){float old=myView.thermalFactor;myView.thermalFactor=f;
                if((old<=0f)!=(f<=0f)) mainH.post(()->{ if(gen==sessionGen&&view==myView&&!destroyed&&!stopping){
                  if(myView.thermalFactor>0f){needFreshProbe(); if(uiMovedWhileHidden){uiMovedWhileHidden=false;suppressGhostAfterUiMove(false);} if(drawnFrame)grantPreview(60000);} // recovery on a static scene re-hid within 1s (stale age) right after the recovery toast
                  reconcileRenderHidden();
                  if(drawnFrame&&contentState!=2)setOverlayAlpha(overlayWant());
                  // Thermal cut/recovery was fully silent: enhancement
                  // vanishing with no word read as "broke". Toast once
                  // per crossing + bubble badge (FPS listener repaints
                  // it on recovery frames).
                  try{if(System.currentTimeMillis()-lastThermalToastMs>30000){lastThermalToastMs=System.currentTimeMillis();Toast.makeText(CaptureService.this,myView.thermalFactor<=0f
                      ?"الهاتف حار هواي — انوقف التحسين مؤقتاً حتى يبرد"
                      :"برد الهاتف — رجع التحسين",Toast.LENGTH_LONG).show();}}catch(Throwable ignored){} // boundary flapping 3<->4 spammed toasts
                  lastFpsVal=-1; if(bubble!=null)bubble.setText(myView.thermalFactor<=0f?"AI\nحرارة":"AI");
                  myView.poke(); }}); else if(old!=f)myView.poke(); /*round51 MODERATE/SEVERE stale on static frame until motion*/ } };
            pm.addThermalStatusListener(thermL);
            // Separate try: if reading the initial status throws, the
            // listener is still registered; nulling thermL here would
            // leak it (cleanup could never unregister it).
            try{thermL.onThermalStatusChanged(pm.getCurrentThermalStatus());}
            catch(Throwable ignored){} } }
        }catch(Throwable ignored){ thermL=null; } // optional governor
        try{int pi=getSharedPreferences("aigfx",MODE_PRIVATE).getInt("preset",view.preset);
          if(pi>=0&&pi<EnhanceView.PRESET.length&&pi!=view.preset){view.preset=pi;view.wet=EnhanceView.PRESET[pi][5];view.poke();}}catch(Throwable ignored){}
        instance=this; running=true; starting=false; // isRunning covers it now
        return START_NOT_STICKY;
    }
    int captureDpi(){ float sc=view==null?1f:Math.max(0.4f,Math.min(1f,view.captureScale));
        return Math.max(120,Math.round(capDpi*sc)); }
    void saveBubblePos(){ saveBubblePos(bubbleParams); }
    void saveBubblePos(WindowManager.LayoutParams lp){ if(lp==null)return;
        try{getSharedPreferences("aigfx",MODE_PRIVATE).edit()
            .putInt("bubbleX",lp.x).putInt("bubbleY",lp.y).apply();}
        catch(Throwable ignored){} }
    void resizeCapture(){
        mainH.removeCallbacks(captureResizeDebounce);
        resizeDebouncePending=false;
        if(destroyed||stopping) return;
        // Render at capture resolution, not full display: holder fixed size
        // makes all 3 shader passes + FBOs run at the scaled size and
        // SurfaceFlinger upscales. Without this the slider saved only
        // capture bandwidth while the GPU still shaded 2712x1220 x3.
        // Size is read when the holder task RUNS, not when posted, so
        // coalesced requests land on the latest scale/content. On the
        // main thread it runs synchronously instead of posting: at
        // start that sets the fixed size before the GL surface is even
        // created (no full-res surface, then shrink, then FBO realloc),
        // and on rotation it coalesces with the window-params update in
        // the same frame instead of a second surfaceChanged a beat
        // later (visible flicker). Deduped via lastHolderW/H, committed
        // only on success so a throwing call is retried next time.
        final EnhanceView v=view;
        if(v!=null){ Runnable applyHolder=()->{ if(view==v&&!destroyed&&!stopping){
            int[] cs=captureSize(); v.setCaptureBufferSize(cs[0],cs[1]); // producer buffer geometry must follow VD/holder on rotation/scale/content resize
            if(cs[0]!=lastHolderW||cs[1]!=lastHolderH){
                try{v.getHolder().setFixedSize(cs[0],cs[1]);
                    lastHolderW=cs[0];lastHolderH=cs[1];}
                catch(Throwable ignored){} } } };
            if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())
                applyHolder.run();
            else mainH.post(applyHolder); }
        final VirtualDisplay target=vd;
        if(target==null||v==null) return; // creation reads captureSize() itself
        final int gen=sessionGen;
        android.os.Handler h=captureWorker(); if(h==null) return;
        // vd.resize is a binder call: it used to run on main under
        // synchronized(this), so a slow resize froze the bubble/panel
        // and blocked cleanup/surface-ready behind the same lock.
        Runnable task=()->{
            int[] cs=captureSize(); int dpi=captureDpi();
            synchronized(CaptureService.this){
                if(vd!=target||view!=v||gen!=sessionGen||destroyed||stopping) return;
                if(cs[0]==lastCapW&&cs[1]==lastCapH&&dpi==lastCapDpi) return; }
            try{ target.resize(cs[0],cs[1],dpi);
                synchronized(CaptureService.this){
                    if(vd==target&&gen==sessionGen){
                        lastCapW=cs[0];lastCapH=cs[1];lastCapDpi=dpi;resizeFailCount=0; v.actualCapW=cs[0]; } } }
            catch(Throwable e){ boolean dead=false; synchronized(CaptureService.this){
                    if(vd==target&&gen==sessionGen){ lastCapW=lastCapH=lastCapDpi=0;
                        dead=++resizeFailCount>=5; } }
                android.util.Log.e("aigfx","virtual display resize",e);
                if(dead) mainH.post(()->{ if(!destroyed&&!stopping&&gen==sessionGen&&vd==target){ // unguarded post could kill a newer healthy session started before it ran
                    try{Toast.makeText(CaptureService.this,"انقطعت صورة الالتقاط، شغّل التحسين مرة ثانية",Toast.LENGTH_LONG).show();}catch(Throwable ignored){}
                    stopSession(); } }); } };
        synchronized(this){
            if(pendingResize!=null&&captureH!=null)
                captureH.removeCallbacks(pendingResize);
            pendingResize=task; }
        h.post(task); }
    // Type-guarded pref reads: a wrong-type value (backup restore, older
    // build) throws ClassCastException from getInt/getBoolean, which
    // during panel construction killed every start until data clear.
    static int prefInt(android.content.SharedPreferences sp,String k,int def){
        try{return sp.getInt(k,def);}catch(Throwable e){return def;} }
    static boolean prefBool(android.content.SharedPreferences sp,String k,boolean def){
        try{return sp.getBoolean(k,def);}catch(Throwable e){return def;} }

    java.util.ArrayList<Object[]> sliderReg=new java.util.ArrayList<>();
    LinearLayout slider(String label,int init,int max,java.util.function.IntConsumer cb){
        return slider(label,init,0,max,cb,false); }
    LinearLayout slider(String label,int init,int min,int max,java.util.function.IntConsumer cb){
        return slider(label,init,min,max,cb,false); }
    LinearLayout slider(String label,int init,int min,int max,
            java.util.function.IntConsumer cb,boolean forceInit){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);
        android.content.SharedPreferences sp=getSharedPreferences("aigfx",MODE_PRIVATE);
        // clamp stale/out-of-range saved values before they reach the shader;
        // forceInit (preset-owned wet) ignores the saved value entirely
        int saved=forceInit?Math.max(min,Math.min(max,init))
            :Math.max(min,Math.min(max,prefInt(sp,label,init)));
        // poke: RENDERMODE_WHEN_DIRTY + a static game frame means a slider
        // change would otherwise not show until the game moves again
        java.util.function.IntConsumer safe=v->{if(view!=null&&!stopping){cb.accept(v);
            // Static scene past the stale cap: overlay was hidden and a
            // same-frame poke never refreshes lastFrameMs, so staleCheck
            // re-hid within 1s and slider preview stayed dead. Interaction
            // while panel open grants a fresh preview window.
            if(panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE
                &&contentState!=2&&drawnFrame){grantPreview(15000);
                if(!compareOff)setOverlayAlpha(overlayWant());}
            view.poke();}}; safe.accept(saved);
        TextView t=new TextView(this);t.setText(label+"  "+saved+"%");t.setTextColor(Color.WHITE);
        t.setTextSize(14);l.addView(t);
        SeekBar sb=new SeekBar(this);sb.setMin(min);sb.setMax(max);sb.setProgress(saved);
        // In-game finger target: default SeekBar height is thumb-sized
        // on some skins, hard to grab while playing.
        sb.setMinimumHeight(Math.round(44*dens));
        sb.setContentDescription(label); // label TextView is not associated
        try{sb.setProgressTintList(android.content.res.ColorStateList.valueOf(0xFF8B5CF6));
            sb.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF2A3560));
            sb.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFF67E8F9));}catch(Throwable ignored){}
        sliderReg.add(new Object[]{sb,init,label,safe,t,null});
        // Persist debounced, not per tick: every SeekBar tick used to
        // edit().putInt().apply() (whole-map copy + commit on the main
        // thread) while dragging, janking the panel/game. Preview
        // (safe.accept + label) still applies per tick; the value is
        // written on release, or 400ms after the last change for
        // keyboard/accessibility/programmatic changes with no tracking.
        final int[] pendingVal={saved};
        final Runnable persist=()->{try{sp.edit().putInt(label,pendingVal[0]).apply();}
            catch(Throwable ignored){}};
        sliderReg.get(sliderReg.size()-1)[5]=persist;
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
          public void onProgressChanged(SeekBar s,int v,boolean u){if(stopping)return;
            safe.accept(v);t.setText(label+"  "+v+"%");pendingVal[0]=v;
            mainH.removeCallbacks(persist);mainH.postDelayed(persist,400);}
          public void onStartTrackingTouch(SeekBar s){}
          public void onStopTrackingTouch(SeekBar s){
            mainH.removeCallbacks(persist);persist.run();}});
        l.addView(sb);return l;}
    Switch toggle(String label,java.util.function.Consumer<Boolean> cb){
        Switch sw=new Switch(this);sw.setText(label);sw.setTextColor(Color.WHITE);
        sw.setTextSize(15);sw.setMinimumHeight(Math.round(48*dens));
        try{int[][] st={{android.R.attr.state_checked},{}};
            sw.setThumbTintList(new android.content.res.ColorStateList(st,new int[]{0xFF67E8F9,0xFF8A93A6}));
            sw.setTrackTintList(new android.content.res.ColorStateList(st,new int[]{0xFF5B3DF0,0xFF2A2F3D}));}catch(Throwable ignored){} // state lists: on/off differed only by thumb position before
        android.content.SharedPreferences sp=getSharedPreferences("aigfx",MODE_PRIVATE);
        boolean init=label.startsWith("مقارنة")?compareOff:prefBool(sp,label,true); // rebuilt panel preserves compare state
        java.util.function.Consumer<Boolean> safe=v->{if(view!=null&&!stopping){cb.accept(v);
            if(panelScroll!=null&&panelScroll.getVisibility()==android.view.View.VISIBLE
                &&contentState!=2&&drawnFrame){grantPreview(15000);
                if(!compareOff)setOverlayAlpha(overlayWant());}
            view.poke();}};
        sw.setChecked(init); safe.accept(init);
        sw.setOnCheckedChangeListener((b,v)->{if(stopping)return;safe.accept(v);try{sp.edit().putBoolean(label,v).apply();}catch(Throwable ignored){}});return sw;}
    void cleanup(){ // idempotent: partial-start failure, restart race and onDestroy all land here
        mainH.removeCallbacks(watchdog); mainH.removeCallbacks(staleCheck);
        mainH.removeCallbacks(ghostCheck); suppressGhost=false;
        mainH.removeCallbacks(captureResizeDebounce); resizeDebouncePending=false;
        mainH.removeCallbacks(bubbleLongPress); // a held bubble must not
        if(panelBuildTask!=null) mainH.removeCallbacks(panelBuildTask);
        panelBuildTask=null; panelBuilding=false; pendingPanelOpen=false;
        synchronized(this){ if(pendingResize!=null&&captureH!=null)
                captureH.removeCallbacks(pendingResize); pendingResize=null; }
        // Flush (not just cancel) debounced slider persists: stopping
        // within 400ms of a slider drag used to lose the new value.
        for(Object[] r:sliderReg) if(r.length>5&&r[5]!=null){
            mainH.removeCallbacks((Runnable)r[5]);
            try{((Runnable)r[5]).run();}catch(Throwable ignored){} }
        saveBubblePos(); // long-press stop mid-drag never saw ACTION_UP
        sessionGen++; boundSurface=null; contentState=0; singleAppProven=false; contentW=contentH=0; overlayUp=false; /*round32 cleanup boundSurface leak*/ synchronized(this){pendingSurface=null;pendingGen=-1;} // pair read/written under lock elsewhere; torn pair possible
        blackCapture=misaligned=geometryMisaligned=blackToastShown=misalignToastShown=false;fullBoundsCount=0;panelFailCount=0;geoFailCount=0;manualHidden=false; /*round55 counters leaked across sessions*/
        geoOverrideW=0;geoOverrideH=0;blackCount=1;misalignCount=2; /*round39 override leaked across sessions*/alignCount=blackRecover=0; /*round35 first frame full alpha before classification: one probe trips black/misalign, normal scene unaffected*/
        lastHolderW=lastHolderH=0; compareOff=false; uiMovedWhileHidden=false; uiDragCount=0; bubbleDragCounted=false; panelDragCounted=false; /*round49*/ probeFreshNeeded=false; surfaceExtends=0;panelExemptSinceMs=0;screenOffSeen=false;failStopToken=0;failRescues=0; /*round50*/ // stop the NEXT session
        if(instance==this){ instance=null; running=false; } starting=false;
        try{if(dispL!=null){android.hardware.display.DisplayManager dms=
            (android.hardware.display.DisplayManager)getSystemService(DISPLAY_SERVICE);
            if(dms!=null)dms.unregisterDisplayListener(dispL);}}catch(Throwable ignored){}
        dispL=null;
        try{if(thermL!=null&&android.os.Build.VERSION.SDK_INT>=29){
            android.os.PowerManager pm=(android.os.PowerManager)getSystemService(POWER_SERVICE);
            if(pm!=null)pm.removeThermalStatusListener(thermL);}}catch(Throwable ignored){}
        thermL=null;
        if(wm!=null){ // controls first, then the fullscreen overlay
            try{if(bubble!=null)wm.removeView(bubble);}catch(Throwable ignored){}
            try{if(panelScroll!=null)wm.removeView(panelScroll);}catch(Throwable ignored){}
            try{if(view!=null)wm.removeView(view);}catch(Throwable ignored){} }
        // Snapshot + null under the lock, binder calls OUTSIDE it:
        // vd.release()/proj.stop() under synchronized(this) blocked the
        // capture worker (create/resize) and surface-ready for their
        // whole duration. Still synchronous on this thread, after the
        // windows are already gone, so a stop->start restart can never
        // create a second projection while the old one is still active.
        VirtualDisplay oldVd; MediaProjection oldProj; MediaProjection.Callback oldCb;
        synchronized(this){ oldVd=vd; vd=null; oldProj=proj; proj=null;
            oldCb=projCb; projCb=null; }
        try{if(oldVd!=null)oldVd.release();}catch(Throwable ignored){}
        try{if(oldProj!=null&&oldCb!=null)oldProj.unregisterCallback(oldCb);}catch(Throwable ignored){}
        try{if(oldProj!=null)oldProj.stop();}catch(Throwable ignored){}
        view=null; bubble=null; wetBar=null; panel=null; panelScroll=null;panelStatus=null;showBtn=null; qBtns=null;
        compareSw=null; charSw=null; buildSw=null; plantSw=null;
        viewParams=null; bubbleParams=null; panelParams=null; sliderReg.clear();
        wm=null; // stale callbacks must not update a dead session's windows
        try{stopForeground(true);}catch(Throwable ignored){}
    }
    public void onDestroy(){ destroyed=true; stopping=true; cleanup();
        // Quit the capture worker only here, not in cleanup(): a
        // stop->start restart reuses this service object and its worker.
        // quitSafely lets an in-flight create finish into its keep-check
        // (which releases the VD); captureWorker() refuses new work once
        // destroyed, so nothing can resurrect the thread afterwards.
        android.os.HandlerThread t;
        synchronized(this){ t=captureThread; captureThread=null; captureH=null; }
        if(t!=null) try{t.quitSafely();}catch(Throwable ignored){}
        super.onDestroy(); }
}
