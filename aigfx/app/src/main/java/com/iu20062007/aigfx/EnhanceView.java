package com.iu20062007.aigfx;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * v20 picture pipeline, our own structure.
 *
 * Muhammad's v19 verdict: everything freezes, and the wet mirror copied
 * the Silver Palace logo/UI upside-down. v19 drew through GLSurfaceView
 * with frame notifications on the MAIN thread and composited at full
 * display resolution; Realism Lens (which runs clean on the same phone)
 * uses a plain SurfaceView with its own GL thread. v20 follows that
 * proven shape in our own code:
 *   - plain SurfaceView + one private GL HandlerThread; frame-available
 *     callbacks land on the GL thread, never the main thread;
 *   - drop-if-behind coalescing, pacing to ~60 draws/s on the GL thread;
 *   - grade copy at capture resolution, bloom from a capture/4 target,
 *     composite into a capture-sized overlay buffer (holder fixed size)
 *     so SurfaceFlinger upscales instead of us shading 2712x1220;
 *   - wet reflection OFF by default and, when enabled, only a faint
 *     blurred glow on dark ground in the lowest band — never a readable
 *     mirrored copy of text/logos/UI;
 *   - brightness meter every 90 frames (rare readback), stall safety is
 *     the service hiding the overlay, stop always works from the bubble.
 */
public class EnhanceView extends SurfaceView implements SurfaceHolder.Callback {

    // preset params {sharp, sat, con, bloom, refl, wet}; index 5 = Silver
    // Palace. Wet is 0 in every preset: reflection is opt-in via slider.
    static final float[][] PRESET = {
        {1.7f, 1.30f, 1.16f, 0.45f, 0f, 0f}, {1.35f, 1.24f, 1.16f, 0.95f, 0.5f, 0f},
        {1.45f, 1.60f, 1.12f, 0.55f, 0f, 0f}, {2.2f, 1.16f, 1.20f, 0.3f, 0f, 0f},
        {1.85f, 1.38f, 1.20f, 0.75f, 0.65f, 0f}, {1.35f, 1.42f, 1.26f, 1.15f, 0.65f, 0f}};

    volatile int preset = 5;
    volatile float strength = 1f, refl = 0.6f, wet = 0f, structure = 1f, tone = 1f;
    volatile float captureScale = 0.75f;
    volatile boolean renderHidden;
    volatile boolean firstDrawn;
    volatile long lastFrameMs;
    volatile int capBufW, capBufH;
    volatile float thermalFactor = 1f;

    volatile Consumer<Surface> ready;
    volatile Runnable surfaceFail, surfaceGone;
    volatile Consumer<Integer> fpsL;
    volatile Consumer<Float> brightnessL;

    private final HandlerThread glThread = new HandlerThread("aigfx-gl");
    private final Handler gh;
    private final AtomicBoolean drawQueued = new AtomicBoolean();
    private volatile boolean dead;
    private volatile Surface cachedSurface;
    private int fixedW, fixedH;

    // GL-thread-only state below.
    private EGLDisplay dpy = EGL14.EGL_NO_DISPLAY;
    private EGLContext ectx = EGL14.EGL_NO_CONTEXT;
    private EGLConfig ecfg;
    private EGLSurface pbuf = EGL14.EGL_NO_SURFACE;
    private EGLSurface win = EGL14.EGL_NO_SURFACE;
    private Surface pendingOut;
    private int pendingOutW, pendingOutH;
    private SurfaceTexture st;
    private int tex, prog, progComp, progCopy;
    private int sceneFbo, sceneTex, bloomFbo, bloomTex, meterFbo, meterTex;
    private int outW = 2, outH = 2, sceneW, sceneH;
    private final float[] mtx = new float[16];
    private final HashMap<String, Integer> uni = new HashMap<>();
    private final HashMap<String, Integer> att = new HashMap<>();
    private FloatBuffer quadBuf;
    private final ByteBuffer meterBuf = ByteBuffer.allocateDirect(32 * 18 * 4).order(ByteOrder.nativeOrder());
    private long lastDrawNs, fpsWindowStartNs;
    private int frames, fpsCount;
    private boolean notifiedFirst, failNotified;

    private int U(int pr, String n) {
        String k = pr + ":" + n;
        Integer v = uni.get(k);
        if (v == null) { v = GLES20.glGetUniformLocation(pr, n); uni.put(k, v); }
        return v;
    }
    private int A(int pr, String n) {
        String k = pr + ":" + n;
        Integer v = att.get(k);
        if (v == null) { v = GLES20.glGetAttribLocation(pr, n); att.put(k, v); }
        return v;
    }

    // vUv = SurfaceTexture-transformed sampling coords; vScr = screen coords
    // (0,0 bottom-left) for screen-space effects (wet floor, vignette).
    static final String VS =
        "attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;varying vec2 vScr;uniform mat4 uMtx;" +
        "void main(){gl_Position=aPos;vScr=aUv;vUv=(uMtx*vec4(aUv,0.,1.)).xy;}";
    static final String VS2 =
        "attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;varying vec2 vScr;" +
        "void main(){gl_Position=aPos;vUv=aUv;vScr=aUv;}";
    static final String PREC = "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";

    // Pass 1: grade copy at capture resolution. One fetch. Saturation,
    // contrast, warm/cool balance, shadow lift and a soft highlight
    // roll-off, all scaled by strength*tone so 0 = untouched picture.
    static final String FS = "#extension GL_OES_EGL_image_external : require\n" + PREC +
        "varying vec2 vUv;varying vec2 vScr;uniform samplerExternalOES uTex;" +
        "uniform float uSat;uniform float uCon;uniform float uWarm;uniform float uAmt;" +
        "void main(){vec3 c=texture2D(uTex,vUv).rgb;vec3 orig=c;" +
        "float l=dot(c,vec3(0.2126,0.7152,0.0722));" +
        "c=mix(vec3(l),c,uSat);" +
        "c=mix(c,c*c*(3.0-2.0*c),clamp(uCon-1.0,0.0,1.0));" +
        "c+=vec3(0.030,0.026,0.020)*(1.0-smoothstep(0.0,0.35,l));" +      // shadow lift
        "c=c/(1.0+max(c-0.86,0.0)*0.9);" +                                 // highlight roll-off
        "c.r*=1.0+uWarm;c.b*=1.0-uWarm*1.25;" +
        "c=mix(orig,clamp(c,0.0,1.0),uAmt);" +
        "gl_FragColor=vec4(c,1.0);}";

    // Pass 2: bright-pass + 5-tap blur at capture/4 (bloom source).
    static final String FSC = PREC +
        "varying vec2 vUv;varying vec2 vScr;uniform sampler2D uTex;uniform vec2 uTexel;" +
        "vec3 bright(vec3 c){float b=max(c.r,max(c.g,c.b));float s=clamp(b-0.62,0.0,0.38);" +
        "return c*(s*s/(0.38*max(b,0.001)));}" +
        "void main(){vec2 t=uTexel*2.0;" +
        "vec3 c=bright(texture2D(uTex,vUv).rgb)*0.4" +
        "+bright(texture2D(uTex,vUv+vec2(t.x,0.0)).rgb)*0.15" +
        "+bright(texture2D(uTex,vUv-vec2(t.x,0.0)).rgb)*0.15" +
        "+bright(texture2D(uTex,vUv+vec2(0.0,t.y)).rgb)*0.15" +
        "+bright(texture2D(uTex,vUv-vec2(0.0,t.y)).rgb)*0.15;" +
        "gl_FragColor=vec4(c,1.0);}";

    // Pass 3: composite at output resolution. Sharpen (near ring) + local
    // contrast (far diagonal ring) + bloom + cheap wet-floor mirror of
    // bright things + vignette. ~12 fetches/px; wet mirror taps only run
    // in the lower screen band when wet is on.
    static final String FSK = PREC +
        "varying vec2 vUv;varying vec2 vScr;uniform sampler2D uTex;uniform sampler2D uBloomTex;" +
        "uniform vec2 uTexel;uniform float uSharp;uniform float uBloom;uniform float uWet;" +
        "uniform float uRefl;uniform float uAmt;uniform float uTime;uniform float uAspect;" +
        "float lum(vec3 c){return dot(c,vec3(0.2126,0.7152,0.0722));}" +
        "void main(){vec2 uv=vUv;vec3 c=texture2D(uTex,uv).rgb;vec3 orig=c;vec2 t=uTexel;" +
        "vec3 near=(texture2D(uTex,uv+vec2(0.0,t.y)).rgb+texture2D(uTex,uv-vec2(0.0,t.y)).rgb" +
        "+texture2D(uTex,uv+vec2(t.x,0.0)).rgb+texture2D(uTex,uv-vec2(t.x,0.0)).rgb)*0.25;" +
        "vec2 r=t*3.5;" +
        "vec3 far=(texture2D(uTex,uv+r).rgb+texture2D(uTex,uv-r).rgb" +
        "+texture2D(uTex,uv+vec2(r.x,-r.y)).rgb+texture2D(uTex,uv+vec2(-r.x,r.y)).rgb)*0.25;" +
        "float hi=1.0-0.6*smoothstep(0.75,1.0,lum(c));" +
        "c+=(clamp(c-near,vec3(-0.22),vec3(0.22))*1.15+clamp(c-far,vec3(-0.30),vec3(0.30))*0.6)*uSharp*hi;" +
        "c=max(c,0.0);" +
        "float wetAmt=uWet*uRefl;" +
        "if(wetAmt>0.01&&vScr.y<0.30){" +
        "float dist=0.30-vScr.y;" +
        "float ripple=sin(vScr.y*70.0+vScr.x*11.0+uTime*1.4)*0.004*smoothstep(0.0,0.2,dist);" +
        "vec2 ruv=vec2(uv.x+ripple,uv.y+(0.30+dist*0.8-vScr.y)*(uv.y>0.5?-1.0:1.0));" +
        "vec3 mir=texture2D(uTex,clamp(ruv,0.001,0.999)).rgb;" +
        "vec3 glow=texture2D(uBloomTex,clamp(ruv,0.001,0.999)).rgb;" +
        "float dark=1.0-smoothstep(0.16,0.38,lum(c));" +
        "float brightOnly=smoothstep(0.72,1.0,lum(mir));" +
        "c+=(glow*1.5+mir*brightOnly*0.07)*dark*smoothstep(0.0,0.02,dist)*exp(-dist*6.0)*wetAmt;}" +
        "c+=texture2D(uBloomTex,uv).rgb*uBloom;" +
        "c=c/(1.0+max(c-0.88,0.0)*0.9);" +
        "vec2 q=(vScr-0.5)*vec2(uAspect,1.0);" +
        "float vr=length(q)/(0.5*sqrt(uAspect*uAspect+1.0));" +
        "c*=1.0-0.16*smoothstep(0.45,1.0,vr)*smoothstep(0.45,1.0,vr)*uAmt;" +
        "c=mix(orig,clamp(c,0.0,1.0),uAmt);" +
        "gl_FragColor=vec4(c,1.0);}";

    public EnhanceView(Context ctx, int preset) {
        super(ctx);
        this.preset = Math.max(0, Math.min(PRESET.length - 1, preset));
        wet = PRESET[this.preset][5];
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        getHolder().addCallback(this);
        glThread.start();
        gh = new Handler(glThread.getLooper());
        gh.post(this::initGl);
    }

    // ---- service-facing API (any thread) ----
    void setSurfaceReady(Consumer<Surface> r) {
        ready = r;
        Surface s = cachedSurface;
        if (r != null && s != null) try { r.accept(s); } catch (Throwable ignored) { }
    }
    /** Overlay buffer = capture size; SurfaceFlinger upscales to the window. */
    void setOutputFixedSize(int w, int h) {
        if (w <= 0 || h <= 0 || (w == fixedW && h == fixedH)) return;
        fixedW = w; fixedH = h;
        try { getHolder().setFixedSize(w, h); } catch (Throwable ignored) { }
    }
    void setCaptureBufferSize(int bw, int bh) {
        if (bw <= 0 || bh <= 0) return;
        capBufW = bw; capBufH = bh;
        gh.post(() -> {
            if (st != null) try { st.setDefaultBufferSize(bw, bh); } catch (Throwable ignored) { }
            sceneW = 0; // force target realloc at new capture size
        });
        poke();
    }
    void poke() {
        if (dead) return;
        if (drawQueued.compareAndSet(false, true)) gh.post(this::draw);
    }
    void release() {
        dead = true;
        gh.post(() -> {
            try {
                if (st != null) { st.setOnFrameAvailableListener(null); st.release(); st = null; }
                if (cachedSurface != null) { cachedSurface.release(); cachedSurface = null; }
                releaseWindow();
                freeTargets();
                if (dpy != EGL14.EGL_NO_DISPLAY) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (pbuf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, pbuf);
                    if (ectx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(dpy, ectx);
                    EGL14.eglTerminate(dpy);
                    dpy = EGL14.EGL_NO_DISPLAY;
                }
            } catch (Throwable ignored) { }
            glThread.quitSafely();
        });
    }

    // ---- SurfaceHolder.Callback (main thread) ----
    @Override public void surfaceCreated(SurfaceHolder holder) { }
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int w, int h) {
        final Surface s = holder.getSurface();
        gh.post(() -> {
            if (dead) return;
            if (dpy == EGL14.EGL_NO_DISPLAY) { pendingOut = s; pendingOutW = w; pendingOutH = h; return; }
            try { attachOutput(s, w, h); } catch (Throwable t) { notifyFail(); }
        });
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        // Bounded wait: never let a stuck GL thread freeze the main thread.
        final CountDownLatch latch = new CountDownLatch(1);
        gh.post(() -> { pendingOut = null; releaseWindow(); latch.countDown(); });
        try { latch.await(600, TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        Runnable r = surfaceGone;
        if (r != null) try { r.run(); } catch (Throwable ignored) { }
    }

    // ---- GL thread ----
    private void notifyFail() {
        if (failNotified) return;
        failNotified = true;
        Runnable sf = surfaceFail;
        if (sf != null) try { sf.run(); } catch (Throwable ignored) { }
    }

    private void initGl() {
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] ver = new int[2];
            if (dpy == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(dpy, ver, 0, ver, 1))
                throw new RuntimeException("EGL init");
            int[] attrs = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE};
            EGLConfig[] cfgs = new EGLConfig[1];
            int[] n = new int[1];
            if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) || n[0] < 1)
                throw new RuntimeException("EGL config");
            ecfg = cfgs[0];
            ectx = EGL14.eglCreateContext(dpy, ecfg, EGL14.EGL_NO_CONTEXT,
                new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            if (ectx == null || ectx == EGL14.EGL_NO_CONTEXT) throw new RuntimeException("EGL context");
            pbuf = EGL14.eglCreatePbufferSurface(dpy, ecfg,
                new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            if (!EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ectx)) throw new RuntimeException("eglMakeCurrent");

            prog = makeProg(VS, FS);
            progComp = makeProg(VS2, FSC);
            progCopy = makeProg(VS2, FSK);
            if (prog == 0 || progComp == 0 || progCopy == 0) throw new RuntimeException("shader");
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            tex = t[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);

            SurfaceTexture nst = new SurfaceTexture(tex);
            int bw = capBufW > 0 ? capBufW : 1356;
            int bh = capBufH > 0 ? capBufH : 610;
            nst.setDefaultBufferSize(bw, bh);
            // Frame callbacks on the GL thread, never the main thread.
            nst.setOnFrameAvailableListener(s -> {
                if (dead || s != st) return;
                if (!drawQueued.compareAndSet(false, true)) return; // drop if behind
                long now = System.nanoTime();
                long waitMs = lastDrawNs == 0 ? 0 : 16 - (now - lastDrawNs) / 1_000_000L;
                if (waitMs <= 0) gh.post(this::draw);
                else gh.postDelayed(this::draw, waitMs); // pace ~60/s, latch newest
            }, gh);
            st = nst;
            cachedSurface = new Surface(nst);
            if (pendingOut != null) {
                Surface s = pendingOut; int w = pendingOutW, h = pendingOutH;
                pendingOut = null;
                attachOutput(s, w, h);
            }
            Consumer<Surface> r = ready;
            if (r != null) try { r.accept(cachedSurface); } catch (Throwable ignored) { }
        } catch (Throwable e) {
            android.util.Log.e("aigfx", "initGl: " + e);
            notifyFail();
        }
    }

    private void attachOutput(Surface s, int w, int h) {
        releaseWindow();
        win = EGL14.eglCreateWindowSurface(dpy, ecfg, s, new int[]{EGL14.EGL_NONE}, 0);
        if (win == null || win == EGL14.EGL_NO_SURFACE) {
            win = EGL14.EGL_NO_SURFACE;
            throw new RuntimeException("eglCreateWindowSurface");
        }
        if (!EGL14.eglMakeCurrent(dpy, win, win, ectx)) throw new RuntimeException("eglMakeCurrent(window)");
        EGL14.eglSwapInterval(dpy, 1);
        outW = Math.max(2, w);
        outH = Math.max(2, h);
    }
    private void releaseWindow() {
        if (dpy == EGL14.EGL_NO_DISPLAY || win == EGL14.EGL_NO_SURFACE) return;
        EGL14.eglMakeCurrent(dpy, pbuf, pbuf, ectx);
        EGL14.eglDestroySurface(dpy, win);
        win = EGL14.EGL_NO_SURFACE;
    }

    private int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        if (s == 0) return 0;
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            android.util.Log.e("aigfx", "shader: " + GLES20.glGetShaderInfoLog(s));
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }
    private int makeProg(String vs, String fs) {
        int v = shader(GLES20.GL_VERTEX_SHADER, vs);
        int f = shader(GLES20.GL_FRAGMENT_SHADER, fs);
        if (v == 0 || f == 0) {
            if (v != 0) GLES20.glDeleteShader(v);
            if (f != 0) GLES20.glDeleteShader(f);
            return 0;
        }
        int pr = GLES20.glCreateProgram();
        if (pr == 0) { GLES20.glDeleteShader(v); GLES20.glDeleteShader(f); return 0; }
        GLES20.glAttachShader(pr, v);
        GLES20.glAttachShader(pr, f);
        GLES20.glLinkProgram(pr);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(pr, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        if (ok[0] == 0) {
            android.util.Log.e("aigfx", "link: " + GLES20.glGetProgramInfoLog(pr));
            GLES20.glDeleteProgram(pr);
            return 0;
        }
        return pr;
    }
    private int[] makeTarget(int w, int h) {
        int[] f = new int[1], t = new int[1];
        GLES20.glGenFramebuffers(1, f, 0);
        GLES20.glGenTextures(1, t, 0);
        if (f[0] == 0 || t[0] == 0) return null;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, f[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, t[0], 0);
        boolean ok = GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        if (!ok) {
            GLES20.glDeleteFramebuffers(1, f, 0);
            GLES20.glDeleteTextures(1, t, 0);
            return null;
        }
        return new int[]{f[0], t[0]};
    }
    private void freeTargets() {
        int[] fbos = {sceneFbo, bloomFbo, meterFbo};
        int[] texs = {sceneTex, bloomTex, meterTex};
        GLES20.glDeleteFramebuffers(3, fbos, 0);
        GLES20.glDeleteTextures(3, texs, 0);
        sceneFbo = sceneTex = bloomFbo = bloomTex = meterFbo = meterTex = 0;
        sceneW = sceneH = 0;
    }
    private boolean allocate(int capW, int capH) {
        freeTargets();
        int[] scene = makeTarget(capW, capH);
        int[] bloom = makeTarget(Math.max(2, capW / 4), Math.max(2, capH / 4));
        int[] meter = makeTarget(32, 18);
        if (scene == null || bloom == null || meter == null) { freeTargets(); return false; }
        sceneFbo = scene[0]; sceneTex = scene[1];
        bloomFbo = bloom[0]; bloomTex = bloom[1];
        meterFbo = meter[0]; meterTex = meter[1];
        sceneW = capW; sceneH = capH;
        return true;
    }
    private FloatBuffer quad() {
        if (quadBuf == null) {
            float[] verts = {-1, -1, 0, 0, 1, -1, 1, 0, -1, 1, 0, 1, 1, 1, 1, 1};
            quadBuf = ByteBuffer.allocateDirect(verts.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            quadBuf.put(verts);
        }
        quadBuf.position(0);
        return quadBuf;
    }
    private void bindQuad(int pr) {
        FloatBuffer buf = quad();
        int aPos = A(pr, "aPos"), aUv = A(pr, "aUv");
        if (aPos >= 0) {
            GLES20.glEnableVertexAttribArray(aPos);
            buf.position(0);
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, buf);
        }
        if (aUv >= 0) {
            GLES20.glEnableVertexAttribArray(aUv);
            buf.position(2);
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, 16, buf);
        }
    }
    private void drawQuad() { GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4); }

    private void readMeter() {
        // RAW capture luma (amt=0 exact copy of the OES frame). Metering
        // the graded scene was v19's dead rescue: shadow lift puts pure
        // black at ~0.026, above the service's 0.006 black threshold.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, meterFbo);
        GLES20.glViewport(0, 0, 32, 18);
        GLES20.glUseProgram(prog);
        bindQuad(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
        GLES20.glUniform1i(U(prog,"uTex"), 0);
        GLES20.glUniformMatrix4fv(U(prog,"uMtx"), 1, false, mtx, 0);
        GLES20.glUniform1f(U(prog,"uSat"), 1f);
        GLES20.glUniform1f(U(prog,"uCon"), 1f);
        GLES20.glUniform1f(U(prog,"uWarm"), 0f);
        GLES20.glUniform1f(U(prog,"uAmt"), 0f);
        drawQuad();
        meterBuf.clear();
        GLES20.glReadPixels(0, 0, 32, 18, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, meterBuf);
        double sum = 0;
        for (int i = 0; i < 32 * 18; i++) {
            int r = meterBuf.get(i * 4) & 255, g = meterBuf.get(i * 4 + 1) & 255, b = meterBuf.get(i * 4 + 2) & 255;
            sum += (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0;
        }
        Consumer<Float> l = brightnessL;
        if (l != null) try { l.accept((float) (sum / (32 * 18))); } catch (Throwable ignored) { }
    }

    private void draw() {
        drawQueued.set(false);
        if (dead) return;
        SurfaceTexture s = st;
        if (s == null || prog == 0 || progComp == 0 || progCopy == 0) { notifyFail(); return; }
        try {
            s.updateTexImage(); // always latch newest frame, even when hidden
            s.getTransformMatrix(mtx);
        } catch (Throwable e) {
            return;
        }
        lastFrameMs = System.currentTimeMillis();
        int capW = capBufW > 0 ? capBufW : Math.max(2, Math.round(outW * captureScale));
        int capH = capBufH > 0 ? capBufH : Math.max(2, Math.round(outH * captureScale));
        if (sceneW != capW || sceneH != capH) {
            if (!allocate(capW, capH)) { notifyFail(); return; }
        }
        lastDrawNs = System.nanoTime();
        frames++;
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        float[] p = PRESET[Math.max(0, Math.min(PRESET.length - 1, preset))];
        float amt = Math.max(0f, Math.min(1f, strength));
        float therm = Math.max(0.25f, Math.min(1f, thermalFactor));

        // Pass 1: grade copy at capture resolution.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, sceneFbo);
        GLES20.glViewport(0, 0, sceneW, sceneH);
        GLES20.glUseProgram(prog);
        bindQuad(prog);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
        GLES20.glUniform1i(U(prog,"uTex"), 0);
        GLES20.glUniformMatrix4fv(U(prog,"uMtx"), 1, false, mtx, 0);
        float sat = 1f + (p[1] - 1f) * tone;
        float con = 1f + (p[2] - 1f) * tone;
        GLES20.glUniform1f(U(prog,"uSat"), sat);
        GLES20.glUniform1f(U(prog,"uCon"), con);
        GLES20.glUniform1f(U(prog,"uWarm"), preset == 5 ? -0.02f : 0.03f);
        GLES20.glUniform1f(U(prog,"uAmt"), amt);
        drawQuad();

        if (renderHidden || win == EGL14.EGL_NO_SURFACE) {
            if (frames % 90 == 0) readMeter();
            return;
        }

        // Pass 2: bloom source at capture/4.
        int bw = Math.max(2, sceneW / 4), bh = Math.max(2, sceneH / 4);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, bloomFbo);
        GLES20.glViewport(0, 0, bw, bh);
        GLES20.glUseProgram(progComp);
        bindQuad(progComp);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex);
        GLES20.glUniform1i(U(progComp,"uTex"), 0);
        GLES20.glUniform2f(U(progComp,"uTexel"), 1f / sceneW, 1f / sceneH);
        drawQuad();

        // Pass 3: composite into the capture-sized overlay buffer;
        // SurfaceFlinger upscales it to the window.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, outW, outH);
        GLES20.glUseProgram(progCopy);
        bindQuad(progCopy);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex);
        GLES20.glUniform1i(U(progCopy,"uTex"), 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bloomTex);
        GLES20.glUniform1i(U(progCopy,"uBloomTex"), 1);
        GLES20.glUniform2f(U(progCopy,"uTexel"), 1f / sceneW, 1f / sceneH);
        GLES20.glUniform1f(U(progCopy,"uSharp"), p[0] * 0.55f * structure);
        GLES20.glUniform1f(U(progCopy,"uBloom"), p[3] * 1.15f * therm);
        GLES20.glUniform1f(U(progCopy,"uWet"), wet * therm);
        GLES20.glUniform1f(U(progCopy,"uRefl"), p[4] * refl);
        GLES20.glUniform1f(U(progCopy,"uAmt"), amt);
        GLES20.glUniform1f(U(progCopy,"uTime"), (System.currentTimeMillis() % 100000L) / 1000f);
        GLES20.glUniform1f(U(progCopy,"uAspect"), outH > 0 ? outW / (float) outH : 1.78f);
        drawQuad();
        EGL14.eglSwapBuffers(dpy, win);

        if (!notifiedFirst) {
            notifiedFirst = true;
            firstDrawn = true;
            Consumer<Integer> l = fpsL;
            if (l != null) try { l.accept(0); } catch (Throwable ignored) { }
        }
        fpsCount++;
        long now = System.nanoTime();
        if (fpsWindowStartNs == 0) fpsWindowStartNs = now;
        if (now - fpsWindowStartNs >= 1_000_000_000L) {
            Consumer<Integer> l = fpsL;
            if (l != null) try { l.accept(fpsCount); } catch (Throwable ignored) { }
            fpsCount = 0;
            fpsWindowStartNs = now;
        }
        if (frames % 90 == 0) readMeter();
    }
}
