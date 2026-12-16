package com.iu20062007.aigfx;

import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;

/**
 * v19 lean pipeline (see REALISM-LENS-LESSONS.md).
 *
 * v18 ran three full-resolution passes with a ~131-fetch enhance shader at
 * 2712x1220 and froze the phone. This version does the minimum that still
 * looks clearly better:
 *   pass 1 (FS)  : captured frame -> grade copy at CAPTURE resolution
 *                  (default 50% of the display), 1 fetch/px.
 *   pass 2 (FSC) : bright-pass blur at capture/4 for bloom, 5 fetches/px
 *                  on a tiny target.
 *   pass 3 (FSK) : composite at output resolution, ~12 fetches/px
 *                  (sharpen rings + bloom + cheap wet mirror).
 * Total ~12.3 fetches per output pixel, roughly 10x less GPU work than v18.
 * No temporal history, no governor, no settling redraws. Frame-available
 * notifications are coalesced and drawing is paced to at most ~60/s; the
 * newest captured frame is always latched so capture never stalls. A tiny
 * 32x18 brightness meter every 20 frames lets the service detect black /
 * self-capture and fail open.
 */
public class EnhanceView extends GLSurfaceView implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {

    // preset params {sharp, sat, con, bloom, refl, wet}; index 5 = Silver Palace.
    static final float[][] PRESET = {
        {1.7f, 1.30f, 1.16f, 0.45f, 0f, 0f}, {1.35f, 1.24f, 1.16f, 0.95f, 0.5f, 0f},
        {1.45f, 1.60f, 1.12f, 0.55f, 0f, 0f}, {2.2f, 1.16f, 1.20f, 0.3f, 0f, 0f},
        {1.85f, 1.38f, 1.20f, 0.75f, 0.65f, 0f}, {1.35f, 1.42f, 1.26f, 1.15f, 1.25f, 1f}};

    volatile int preset = 5;
    volatile float strength = 1f, refl = 1f, wet = 1f, structure = 1f, tone = 1f;
    volatile float captureScale = 0.5f;
    volatile boolean renderHidden;          // overlay invisible: latch + meter only
    volatile boolean firstDrawn;
    volatile long lastFrameMs;              // last captured frame drawn (wall ms)
    volatile int capBufW, capBufH;          // capture buffer size (service-owned)
    volatile float thermalFactor = 1f;      // 1 = cool, lower = shed bloom/wet

    volatile Consumer<Surface> ready;
    volatile Runnable surfaceFail, surfaceGone;
    volatile Consumer<Integer> fpsL;        // 0 = first frame, else fps
    volatile Consumer<Float> brightnessL;   // mean luma 0..1, every 20 frames

    private final Handler main = new Handler(Looper.getMainLooper());
    private final AtomicBoolean drawQueued = new AtomicBoolean();
    private volatile SurfaceTexture st;
    private volatile Surface cachedSurface;
    private int tex, prog, progComp, progCopy;
    private int sceneFbo, sceneTex, bloomFbo, bloomTex, meterFbo, meterTex;
    private int outW, outH, sceneW, sceneH;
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
        "if(wetAmt>0.01&&vScr.y<0.42){" +
        "float dist=0.42-vScr.y;" +
        "float ripple=sin(vScr.y*90.0+vScr.x*14.0+uTime*1.7)*0.0022*smoothstep(0.0,0.25,dist);" +
        "vec2 ruv=vec2(uv.x+ripple,uv.y+(0.42+dist*0.85-vScr.y)*(uv.y>0.5?-1.0:1.0));" +
        "vec3 mir=texture2D(uTex,clamp(ruv,0.001,0.999)).rgb;" +
        "vec3 glow=texture2D(uBloomTex,clamp(ruv,0.001,0.999)).rgb;" +
        "float dark=1.0-smoothstep(0.28,0.72,lum(c));" +
        "c+=(mir*smoothstep(0.55,0.98,lum(mir))*0.35+glow*2.4)*dark*smoothstep(0.0,0.03,dist)*exp(-dist*3.2)*wetAmt;}" +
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
        setEGLContextClientVersion(2);
        setEGLConfigChooser(new EGLConfigChooser() {
            public EGLConfig chooseConfig(EGL10 egl, EGLDisplay d) {
                int[] alpha = {8, 1, 0};
                for (int a : alpha) {
                    int[] at = {EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                        EGL10.EGL_ALPHA_SIZE, a, EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE};
                    EGLConfig[] cf = new EGLConfig[1];
                    int[] n = new int[1];
                    if (egl.eglChooseConfig(d, at, cf, 1, n) && n[0] > 0) return cf[0];
                }
                return null;
            }
        });
        setPreserveEGLContextOnPause(true);
        setRenderer(this);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    // ---- service-facing API ----
    void setSurfaceReady(Consumer<Surface> r) {
        ready = r;
        Surface s = cachedSurface;
        if (r != null && s != null) try { r.accept(s); } catch (Throwable ignored) { }
    }
    void renotifySurface() {
        Surface s = cachedSurface;
        Consumer<Surface> r = ready;
        if (s != null && s.isValid() && r != null) try { r.accept(s); } catch (Throwable ignored) { }
        poke();
    }
    void setCaptureBufferSize(int bw, int bh) {
        if (bw <= 0 || bh <= 0) return;
        capBufW = bw; capBufH = bh;
        try {
            queueEvent(() -> {
                SurfaceTexture s = st;
                if (s != null) try { s.setDefaultBufferSize(bw, bh); } catch (Throwable ignored) { }
                sceneW = 0; // force target realloc at new capture size
            });
        } catch (Throwable ignored) { }
        poke();
    }
    void poke() { try { requestRender(); } catch (Throwable ignored) { } }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        SurfaceTexture oldSt = st; st = null;
        Surface oldSurface = cachedSurface; cachedSurface = null;
        firstDrawn = false;
        if (oldSt != null) { try { oldSt.setOnFrameAvailableListener(null); oldSt.release(); } catch (Throwable ignored) { } }
        if (oldSurface != null) { try { oldSurface.release(); } catch (Throwable ignored) { } }
    }

    @Override public void surfaceDestroyed(android.view.SurfaceHolder h) {
        super.surfaceDestroyed(h);
        Runnable r = surfaceGone;
        if (r != null) try { r.run(); } catch (Throwable ignored) { }
    }

    public void onFrameAvailable(SurfaceTexture s) {
        if (s != st) return;
        // Coalesce: never queue a backlog behind a saturated GL thread.
        if (!drawQueued.compareAndSet(false, true)) return;
        long now = System.nanoTime();
        long waitMs = lastDrawNs == 0 ? 0 : 16 - (now - lastDrawNs) / 1_000_000L;
        if (waitMs <= 0) {
            poke();
        } else {
            // Pace to ~60 draws/s; the latch in onDrawFrame takes the
            // newest frame, so skipped notifications lose nothing.
            main.postDelayed(this::poke, waitMs);
        }
    }

    // ---- GL thread ----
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

    public void onSurfaceCreated(GL10 gl, EGLConfig cfg) {
        uni.clear(); att.clear();
        if (prog != 0) GLES20.glDeleteProgram(prog);
        if (progComp != 0) GLES20.glDeleteProgram(progComp);
        if (progCopy != 0) GLES20.glDeleteProgram(progCopy);
        prog = progComp = progCopy = 0;
        freeTargets();
        if (tex != 0) { GLES20.glDeleteTextures(1, new int[]{tex}, 0); tex = 0; }
        prog = makeProg(VS, FS);
        progComp = makeProg(VS2, FSC);
        progCopy = makeProg(VS2, FSK);
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        tex = t[0];
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, tex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        SurfaceTexture oldSt = st;
        Surface oldSurface = cachedSurface;
        st = null; cachedSurface = null;
        if (oldSt != null) { try { oldSt.setOnFrameAvailableListener(null); oldSt.release(); } catch (Throwable ignored) { } }
        if (oldSurface != null) { try { oldSurface.release(); } catch (Throwable ignored) { } }
        try {
            SurfaceTexture nst = new SurfaceTexture(tex);
            if (capBufW > 0 && capBufH > 0) nst.setDefaultBufferSize(capBufW, capBufH);
            nst.setOnFrameAvailableListener(this, main);
            st = nst;
            cachedSurface = new Surface(nst);
        } catch (Throwable e) {
            android.util.Log.e("aigfx", "SurfaceTexture: " + e);
        }
        notifiedFirst = false;
        failNotified = false;
        Consumer<Surface> r = ready;
        Surface s = cachedSurface;
        if (r != null && s != null) try { r.accept(s); } catch (Throwable ignored) { }
    }

    public void onSurfaceChanged(GL10 gl, int width, int height) {
        outW = width; outH = height;
        GLES20.glViewport(0, 0, width, height);
    }

    private void clearTransparent() {
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        GLES20.glViewport(0, 0, Math.max(1, outW), Math.max(1, outH));
        GLES20.glClearColor(0f, 0f, 0f, 0f);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
    }

    private void readMeter() {
        // Reuse the bloom program into the tiny meter target: its bright
        // pass would bias luma, so instead sample scene with composite
        // program at zero amounts via a dedicated cheap path: bind meter,
        // draw scene with progComp texel 0 (bright() of average-ish taps).
        // Simpler and honest: read the bloom target's centre region is not
        // representative; do a direct 32x18 draw of scene using FSC with
        // uTexel=0 gives bright(center) only. So use glReadPixels on the
        // meter after drawing scene through progCopy with amt=0 (exact
        // copy, but 12 fetches on 576 px is nothing).
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, meterFbo);
        GLES20.glViewport(0, 0, 32, 18);
        GLES20.glUseProgram(progCopy);
        bindQuad(progCopy);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, sceneTex);
        GLES20.glUniform1i(U(progCopy,"uTex"), 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, bloomTex);
        GLES20.glUniform1i(U(progCopy,"uBloomTex"), 1);
        GLES20.glUniform2f(U(progCopy,"uTexel"), 0f, 0f);
        GLES20.glUniform1f(U(progCopy,"uSharp"), 0f);
        GLES20.glUniform1f(U(progCopy,"uBloom"), 0f);
        GLES20.glUniform1f(U(progCopy,"uWet"), 0f);
        GLES20.glUniform1f(U(progCopy,"uRefl"), 0f);
        GLES20.glUniform1f(U(progCopy,"uAmt"), 0f);
        GLES20.glUniform1f(U(progCopy,"uTime"), 0f);
        GLES20.glUniform1f(U(progCopy,"uAspect"), 1.78f);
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

    public void onDrawFrame(GL10 gl) {
        drawQueued.set(false);
        SurfaceTexture s = st;
        if (s == null || prog == 0 || progComp == 0 || progCopy == 0) {
            clearTransparent();
            if (!failNotified) {
                failNotified = true;
                Runnable sf = surfaceFail;
                if (sf != null) try { sf.run(); } catch (Throwable ignored) { }
            }
            return;
        }
        try {
            s.updateTexImage(); // always latch newest frame, even when hidden
            s.getTransformMatrix(mtx);
        } catch (Throwable e) {
            clearTransparent();
            return;
        }
        int capW = capBufW > 0 ? capBufW : Math.max(2, Math.round(outW * captureScale));
        int capH = capBufH > 0 ? capBufH : Math.max(2, Math.round(outH * captureScale));
        if (sceneW != capW || sceneH != capH) {
            if (!allocate(capW, capH)) { clearTransparent(); return; }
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

        if (renderHidden) {
            if (frames % 20 == 0) readMeter();
            clearTransparent();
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

        // Pass 3: composite at output resolution.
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
        GLES20.glUniform1f(U(progCopy,"uBloom"), p[3] * 1.6f * refl * therm);
        GLES20.glUniform1f(U(progCopy,"uWet"), wet * therm);
        GLES20.glUniform1f(U(progCopy,"uRefl"), p[4] * refl);
        GLES20.glUniform1f(U(progCopy,"uAmt"), amt);
        GLES20.glUniform1f(U(progCopy,"uTime"), (System.currentTimeMillis() % 100000L) / 1000f);
        GLES20.glUniform1f(U(progCopy,"uAspect"), outH > 0 ? outW / (float) outH : 1.78f);
        drawQuad();

        lastFrameMs = System.currentTimeMillis();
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
        if (frames % 20 == 0) readMeter();
    }
}
