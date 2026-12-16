package com.iu20062007.aigfx;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.Surface;
import android.view.SurfaceHolder; /*round51*/
import java.nio.*;
import java.util.function.Consumer;
import javax.microedition.khronos.egl.EGL10;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.egl.EGLDisplay;
import javax.microedition.khronos.opengles.GL10;
public class EnhanceView extends GLSurfaceView implements GLSurfaceView.Renderer, SurfaceTexture.OnFrameAvailableListener {
    volatile int preset; volatile float wet=0f; volatile float strength=1f,refl=1f,charE=1f,buildE=1f,plantE=1f,structure=1f,tone=1f,denoise=1f,temporal=0.55f;
    float sStrength=1f,sRefl=1f,sChar=1f,sBuild=1f,sPlant=1f,sStruct=1f,sTone=1f,sDenoise=1f;
    // Smoothed copies of every control that used to step instantly (preset
    // switch, wet slider, thermal governor, AI/depth amounts): a step in any
    // of them read as a one-frame pop/flicker, worst in Silver Palace rain.
    float sWet,sThermal=1f,sTemporal=0.55f,sDepth=0f,sAiDetail=0f,sDepthModel=0f,sTexel=1f;
    float sSharp,sSat,sCon,sBloom,sPresetRefl;
    // preset params {sharp,sat,con,bloom,refl,wet}; index 5 = Silver Palace.
    // Kept in Java (not shader branches) so switching presets can be smoothed.
    static final float[][] PRESET={
        {1.7f,1.30f,1.16f,0.45f,0f,0f},{1.35f,1.24f,1.16f,0.95f,0.5f,0f},
        {1.45f,1.60f,1.12f,0.55f,0f,0f},{2.2f,1.16f,1.20f,0.3f,0f,0f},
        {1.85f,1.38f,1.20f,0.75f,0.65f,0f},{1.12f,1.38f,1.24f,1.15f,1.25f,1f} /*Silver sharp 1.12 + wide structure: visible detail, walking shimmer bounded*/};
    volatile SurfaceTexture st; volatile SurfaceTexture frameSt; int tex, prog, progComp, progCopy;
    volatile boolean frame; boolean fboOk,lowQ,thermalMq,thermalHeavyLq,notifiedFirst /*round49*/,hiddenAliveNotified,progFailNotified; volatile boolean eglAlphaOk; float lowQDwell,thermalMqDwell,thermalRetestDwell; int thermalHeavySets; /*round50*/ /*60fps-frame units (dt60)*/ volatile boolean hasFrame,hasPrev,firstDrawn; volatile Surface cachedSurface;
    // GL thread only. Smoothed controls start at constructor defaults, but
    // the service applies saved sliders/toggles/thermal AFTER construction
    // and before the first frame: without a snap the first ~0.5s visibly
    // ramped from 100% defaults to the saved values (and a hot phone got
    // full strength until sThermal caught up). Snap on the first drawn
    // frame of each surface; later changes still smooth as before.
    boolean snapControls=true; boolean settlePokePending; /*round41*/
    int[] fbo=new int[3]; int[] fboTex=new int[3]; int hist=1,out=2; // 0=enhance, hist=prev blended, out=new blended
    // volatile: written on main, read on GL thread (and vice versa for
    // firstDrawn). Without it the first-frame/surface-ready signals could
    // be lost to a stale read and the overlay never raised its alpha.
    volatile Consumer<Surface> ready; volatile Runnable surfaceFail; volatile Runnable surfaceGone; /*round51*/ volatile Consumer<Integer> fpsL; long lastT; int frames; long lastDrawNs; float dt60=1f; float ctrlDt=1f; /*elapsed 60fps-units for control smoothing/dwell: capture interval on new frames (to 6 = 10fps), redraw interval capped 2 on same-frame*/
    // Probe listener: {meanLum,brightFrac,left,bottom,right,top,outsideLum} of the
    // enhanced frame, bounds as screen fractions (bottom origin).
    // Service uses it for black/secure-capture detection and split-
    // screen misalignment fail-open; see renderProbe()/readProbe().
    volatile Consumer<float[]> probeL;
    // Frame-time governor (GL thread): thermal status alone reacts
    // minutes late and says nothing about a heavy scene on a cool
    // phone. Tier 2=HQ,1=MQ,0=LQ tap sets in both shaders; thermal
    // lowQ still forces 0. Draw-submit EMA + capture-interval EMA:
    // a native-30fps game alone must NOT step down (more budget per
    // frame, not less), so interval only counts when draw submit is
    // also heavy, i.e. the overlay itself is part of the cost.
    static int lastGovTier=2; static int lastGovBackoff=1; static int lastGovTrialBackoff=1; /*round31 trial backoff reset each session, native-30 quality pops repeated*/ static long lastGovMs; /* session restart in same hot/heavy game must not repeat HQ burst -> step-down pop */
    int govTier=lastGovTier; float govDwell,govCooldown,govProbeDwell; /*round29 probe dwell shared with light dwell: single-frame false revert*/ int govDir; int govBackoff=lastGovBackoff; float govBaseCap=-1f,govBaseEntry,govBasePickup,govProbe; int govProbeTier=-1; float govTrialDwell,govTrialProbe,govTrialBaseCap,govTrialBaseEntry,govTrialBasePickup,govTrialHold; boolean govPartialTrial; float govPartialAge; /*round54 partial MQ lock*/ /*round53*/ /*round32 trial-keep stepped back up 6s later, 16s pop cycle*/ int govTrialTier=-1; int govTrialBackoff=lastGovTrialBackoff; /*round30 trial step-down probe*/ float sCas=-1f,sSpark=-1f,sSharpF=-1f; volatile int qualityTier=govTier; float tempCap=2f; /*round28 temporal fps-cap hysteresis state*/ /*status claimed HQ before first frame on remembered-LQ restart*/ int drawFails; int latchFails; /*+1 heavy dwell, -1 light: flip resets, else light dwell instantly satisfies heavy threshold*/ /*60fps-frame units (dtCap), not frame counts*/ float drawEmaMs,capEmaMs,entryEmaMs,pickupEmaMs,lastPickupMs; long lastEntryNs; volatile long frameAvailNs; boolean govInit,probeThisFrame; volatile boolean forceProbe; volatile boolean discardProbe; volatile int probeGen; int probeSampleGen; boolean tempFarRing; boolean lowFpsCap; /*round56*/ /*round45*/ long lastSettleMs; /*round44*/ /*round43*/
    int probeFbo,probeTex,probeFails; long probeRetryMs; volatile boolean probeFailed; ByteBuffer probeBuf;
    // Deferred probe readback (GL thread): probePending = a 64x36 probe
    // was rendered into probeFbo and not yet read; read on the NEXT
    // drawn frame, before pass 1 (see renderProbe/readProbe).
    boolean probePending; long probeRenderNs,lastProbeNs;
    float[] probeRow=new float[36],probeCol=new float[64];
    ByteBuffer uploadBuf; // GL thread only, reused by uploadSlotTex
    volatile boolean renderHidden; volatile boolean probeWhileHidden; int hiddenClears; long hiddenSinceNs; boolean govHiddenCleared; /*round42*/ volatile long lastFrameMs; volatile long lastDrawMs; volatile int capBufW,capBufH; boolean commitPending; final java.util.concurrent.atomic.AtomicInteger forceCommitGen=new java.util.concurrent.atomic.AtomicInteger(); int forceCommitSeen; float shaderTime; float sFreshDetail,sFreshDepth; boolean timeInit; volatile float captureScale=1f; volatile int dispW,dispH,actualCapW; float dtSmooth=1f; long lastCaptureNs,lastTs; int sameTsCount; boolean tsStuck; float dtCap=1f; float rawDtCap=1f; /*raw interval for age/time and retention exponent min(raw,dtCap) (see pass 2); EMA dtCap also search/governor*/ int fboRetry,fboAttempts; int[] slotW=new int[2],slotH=new int[2]; volatile float thermalFactor=1f; volatile float overlayAlpha=0.75f; volatile float aiDetail=0f, depthAmt=0f; int detailTex, depthTex; int lastPreset=-1;
    // AI model slots (AiModels): engines exist, models NOT bundled yet.
    // depthModelAmt stays 0 until a benchmarked MiDaS backend uploads depth;
    // detail amount is scaled by engine freshness so stale AI fades out.
    final AiDetailEngine detailEngine=new AiDetailEngine();
    final DepthEngine depthEngine=new DepthEngine();
    volatile float depthModelAmt=0f;
    // GL thread: a slot texture holds neutral grey until the first
    // real upload after (re)creation. Freshness must not ramp up
    // while neutral is bound, or that first upload pops in at full
    // amount over the rotated/resumed scene.
    boolean detailUploaded,depthUploaded; volatile int slotGen; // queued AI uploads from a dead session must not land after detach/recreate
    java.util.HashMap<String,Integer> uni=new java.util.HashMap<>();
    int U(int pr,String n){String k=pr+":"+n;Integer v=uni.get(k);if(v==null){v=GLES20.glGetUniformLocation(pr,n);uni.put(k,v);}return v;}
    float[] mtx=new float[16]; float[] prevMtx=new float[16]; boolean hasPrevMtx; int progRetry,progAttempts;
    // vUv = SurfaceTexture-transformed coords (sampling only; orientation is
    // producer-dependent, often Y-flipped/rotated). vScr = screen coords
    // (0,0 bottom-left .. 1,1 top-right) for every screen-space effect:
    // ground, streak direction, HUD mask, depth proxy.
    // vTexX/vTexY = texture-uv delta per screen-uv unit, so tap offsets can
    // be specified in screen pixels and stay correct under flip/rotation.
    static final String VS="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;varying vec2 vScr;varying vec2 vTexX;varying vec2 vTexY;uniform mat4 uMtx;"+
      "void main(){gl_Position=aPos;vScr=aUv;vUv=(uMtx*vec4(aUv,0.,1.)).xy;"+
      "vTexX=(uMtx*vec4(1.,0.,0.,0.)).xy;vTexY=(uMtx*vec4(0.,1.,0.,0.)).xy;}";
    // highp where available: mediump (fp16 on Mali/Adreno) quantises vUv to
    // ~1px at 2400 wide and destroys sin-hash / variance maths -> shimmer
    // and banding. Fallback keeps mediump-only GPUs working.
    static final String PREC="#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";
    static final String FS="#extension GL_OES_EGL_image_external : require\n"+PREC+
      "varying vec2 vUv;varying vec2 vScr;varying vec2 vTexX;varying vec2 vTexY;uniform samplerExternalOES uTex;uniform vec2 uRes;uniform vec2 uDispRes;"+
      "uniform float uSharp;uniform float uSat;uniform float uCon;uniform float uBloom;uniform float uPresetRefl;"+
      "uniform float uStrength;uniform float uRefl;uniform float uChar;uniform float uBuild;uniform float uPlant;"+
      "uniform float uStruct;uniform float uTone;uniform float uDenoise;uniform float uTime;uniform float uWet;uniform float uQuality;uniform float uTexel;uniform float uSpark;uniform float uDepth;uniform sampler2D uDetail;uniform float uDetailAmt;uniform sampler2D uDepthTex;uniform float uDepthModel;uniform float uAlphaComp;uniform float uSharpF;"+
      // tap offset d is in screen-uv units, clamped to the screen first so
      // edge taps replicate the edge pixel instead of sampling outside the
      // SurfaceTexture crop (dark streaks along borders).
      "vec3 sampOff(vec2 d){vec2 ins=0.5/uRes;vec2 dd=clamp(vScr+d,ins,1.0-ins)-vScr;"+
      "return texture2D(uTex,vUv+vTexX*dd.x+vTexY*dd.y).rgb;}"+
      "vec3 sampSoft(vec2 d,float dy){float dyC=dy;vec2 hx=vec2(1.0/max(uDispRes.x,1.0),0.0); /*round29 hx 2.5 overlay px = 3.33 display px: thin vertical sign reflected as 3 ghost stripes walking; 1 display px merges ghosts, peak/valley 0.625/0.469*/ /*round25 hx up to 11px diluted small sign reflection ~49pct; cap 2.5px, vertical marginal unchanged*/vec2 hy=vec2(0.0,dyC); /*round18: 1.4px kernel cap left 4-11px dead gaps between reflection taps, thin signs strobed walking; kernel=dy=stride/2 flat marginal*/return sampOff(d)*0.5+(sampOff(d-hy-hx)+sampOff(d-hy+hx)+sampOff(d+hy-hx)+sampOff(d+hy+hx))*0.125; /*marginal [0.25,0.5,0.25] at dy=stride/2: thin-line response flat aligned vs midway, no walking comb*/ /*flat marginal: thin strip comb 2:1 removed*/ /*kernel [0.25,0.5,0.25] vertical: valley=peak, thin reflection no +-20% comb while walking; wet gain below compensates peak*/ /*centre 0.5->0.6: thin lamp 0.8 over 0.1 sampled 0.45, quadratic softHi lost 7.8x; tent shape kept vs comb flicker*/}"+
      "float hudAtM(vec2 q){if(q.y>=0.22&&q.y<=0.76)return 1.0;if(q.y>=0.22&&min(q.x,1.0-q.x)>=0.16&&(q.y<=0.86||abs(q.x-0.5)>=0.28))return 1.0-smoothstep(0.965,0.998,q.y); /*round44 top-centre HUD mirrored ~40/255 into foreground puddles*/ /*round35 exact fast path: mirror sources paid 7 smoothsteps/px, -78pct wet ALU*/float corner=(1.0-smoothstep(0.14,0.22,q.y))*(1.0-smoothstep(0.10,0.17,min(q.x,1.0-q.x)));float top=1.0-smoothstep(0.965,0.998,q.y);float centreHud=(1.0-smoothstep(0.10,0.18,q.y))*(1.0-smoothstep(0.13,0.20,abs(q.x-0.5)));float mapHud=smoothstep(0.76,0.86,q.y)*(1.0-smoothstep(0.10,0.16,min(q.x,1.0-q.x)));float topCentre=smoothstep(0.86,0.94,q.y)*(1.0-smoothstep(0.18,0.28,abs(q.x-0.5)));return (1.0-corner)*(1.0-0.85*centreHud)*(1.0-0.85*mapHud)*(1.0-0.85*topCentre)*top;} /*round29 hudAtM was identically 1 for mirror sources y0.64-0.94: minimap core reflected ~37/255 in foreground puddles; x>0.16 signs unaffected*/ /*round27 mirror source top-corner signs killed by minimap exclusion x0.44; bottom/centre HUD still excluded*/"+"float hudAt(vec2 q){if((q.y>=0.22&&q.y<=0.76)||(q.y<=0.965&&min(q.x,1.0-q.x)>=0.17&&abs(q.x-0.5)>=0.20))return 1.0; /*round35 widened exact fast path, grid-verified diff 0*/float corner=(1.0-smoothstep(0.14,0.22,q.y))*(1.0-smoothstep(0.10,0.17,min(q.x,1.0-q.x)));float top=1.0-smoothstep(0.965,0.998,q.y);float centreHud=(1.0-smoothstep(0.10,0.18,q.y))*(1.0-smoothstep(0.13,0.20,abs(q.x-0.5)));float mapHud=smoothstep(0.76,0.86,q.y)*(1.0-smoothstep(0.10,0.16,min(q.x,1.0-q.x)));return (1.0-corner)*(1.0-0.85*centreHud)*(1.0-0.8*mapHud)*top; /*round32 side sign reflection ramped 4.5x crossing outer quarter*/ /*round22 centre-bottom skill icons and top-corner minimap sourced fake wet reflections*/} /*old formula excluded TOP sources and let bottom skill icons streak into wet ground; corner box kills HUD icons, top signs reflect*/"+ // bottom source is ground/puddle, corner HUD excluded by x; bottom distance cut bottom smear 78%; reflection SOURCE exclusion wider than destination hud band (0.035): bottom skill icons ~55px from edge sourced streaks up to ~0.11 into wet ground; 0.08*minRes ~86px at 1080p covers the HUD strip, destination fade unchanged
      // Uchimura GT tonemap. Shoulder must pass through (m+l0, m+a*l0) with
      // slope a: S=P-(P-S0)*exp(-a*(x-L0)/(P-S0)). The old S used (P-m) and
      // dropped 0.531 -> 0.221 at x=0.532: hard dark contour bands + colour
      // fringing on every bright surface (sky/lights in Silver Palace).
      "vec3 gt(vec3 x){x=max(x,0.0);float P=1.0;float a=1.0;float m=0.22;float l=0.4;float cc=1.33;float b=0.0;"+
      "float l0=((P-m)*l)/a;float L0=m+l0;float S0=m+a*l0;"+
      "vec3 w0=vec3(1.0)-smoothstep(vec3(0.0),vec3(m),x);vec3 w2=step(vec3(L0),x);vec3 w1=vec3(1.0)-w0-w2;"+
      "vec3 T=m*pow(max(x,0.001)/m,vec3(cc))+b;vec3 S=vec3(P)-(P-S0)*exp(-a*(x-L0)/(P-S0));vec3 L=vec3(m)+a*(x-m);"+
      "return clamp(T*w0+L*w1+S*w2,0.0,1.0);}"+
      // colour-cell hash for rain sparkle (see sparkle block): factored
      // out so the four neighbouring cells can be interpolated.
      // capVec/softCap: per-channel min() caps clipped the strongest
      // channel first, so a blue/orange reflection desaturated toward
      // white as it brightened while walking (hue blowout), and the
      // hard plateau edge moved as a contour band. capVec scales the
      // whole vector (hue kept); softCap is exact below the knee and
      // asymptotes to cap above it.
      "vec3 softHi(vec3 s,float t){float l=dot(s,vec3(0.299,0.587,0.114));float le=mix(l,max(s.r,max(s.g,s.b)),0.5);float x=max(le-t*0.55,0.0);return s*(x*(0.80*x+0.0232)/((x+0.04)*max(le,0.001))); /*round38 one division exact, wet HQ 32->16 div/px*/ /*round33 dim sign threshold cliff max0.14 invisible/pop walking*/ /*round31 dim source 0.15 +13pct elasticity 3.7->2.6, bright 0.8 unchanged; quadratic knee made dim neon dead*/ /*round28 one division, exact*/ /*round21 dim-source elasticity 1.6->1.27: 5% source wobble no longer 26% reflection flicker; gain comp keeps dim +8% bright -13%*/} /*saturated neon penalised by luminance: blue sign reflected ~0, white only; grey identical*/ /*dim wet source response ~3x at x=0.04; softCap still bounds peaks, dry false-positive risk lower than threshold cut*/"+"vec3 capVec(vec3 v,float cap){float m=max(v.r,max(v.g,v.b));return m>cap?v*(cap/m):v;}"+"vec3 softCap(vec3 v,float knee,float cap){cap=max(cap,knee+0.01);float m=max(v.r,max(v.g,v.b));if(m<=knee)return v;float y=knee+(cap-knee)*(1.0-exp(-(m-knee)/(cap-knee)));return v*(y/m);}"+"float hashC(vec2 c){vec2 q=fract(c*vec2(0.1031,0.1030));q+=dot(q,q.yx+33.33);return fract((q.x+q.y)*q.x);}"+
      "void main(){vec2 px=1.0/uRes;vec2 spx=px*uTexel;vec2 dpx=1.0/max(uDispRes,vec2(1.0));vec3 c=sampOff(vec2(0.0));"+
      "float s01=clamp(uStrength,0.0,1.0);float g=clamp(uStrength,0.0,2.0);"+ // strength 0 must really bypass adds below
      // A/B compare / thermal-zero: exact copy, skip every mask/tonemap
      // ALU block too (taps were already gated, the maths was not --
      // full-res ALU heat for a frame that must look untouched). The
      // 0.01 crossing pop is <=1% of the enhance amount, invisible.
      "if(s01<=0.04){ /*round47 near-off 84 fetches/px for ~0.8/255*/gl_FragColor=vec4(clamp(c,0.0,1.0),1.0);return;}"+
      "float hudPx=min(min(vScr.x,1.0-vScr.x)*uRes.x,min(vScr.y,1.0-vScr.y)*uRes.y);float hud=smoothstep(0.0,0.018*min(uRes.x,uRes.y),hudPx);float hudWet=(1.0-0.9*(1.0-smoothstep(0.18,0.30,vScr.y))*(1.0-smoothstep(0.16,0.26,min(vScr.x,1.0-vScr.x))))*(1.0-0.7*(1.0-smoothstep(0.14,0.26,vScr.y))*(1.0-smoothstep(0.16,0.26,abs(vScr.x-0.5)))); /*round55 wet reflection/sparkle painted +35/255 onto inset bottom HUD icons: destination factor, grade untouched*/"+ // isotropic overlay-px band, identical formula to temporal/CAS: the old uDispRes version matched only whole-screen; in single-app pillarbox it faded enhance over a narrower band than temporal/CAS suppressed, so the zones disagreed at the seam
      // ...and bypass their taps too: at s01~0 every blur/denoise/smear/
      // streak consumer is multiplied by ~0, so fetching them was pure heat
      "vec3 bxp=sampOff(vec2(spx.x,0.));vec3 bxm=sampOff(vec2(-spx.x,0.));vec3 byp=sampOff(vec2(0.,spx.y));vec3 bym=sampOff(vec2(0.,-spx.y));vec3 blur=(bxp+bxm+byp+bym)*0.25; /*round20 denoise reuses these taps: -4 fetches/px heat, identical output*/"+
      // masks (skin/puddle/leaf/glass) read mc, not raw c: single-pixel
      // capture noise flipped mask factors frame to frame while walking,
      // which read as flicker on faces, foliage and wet ground.
      "vec3 mc=(c+blur)*0.5;"+
      "float sharp=uSharp;float sat=uSat;float con=uCon;float bloom=uBloom;float refl=uPresetRefl;float wet=uWet;"+
      // bilateral denoise (ray-reconstruction approximation); centre tap
      // included (weight 1) instead of continue: same result, safer GLSL ES 1.0
      // Cross taps only in BOTH qualities (5 taps): HQ corners made the
      // thermal quality flip pop on diagonal edges.
      "vec3 dn=vec3(0.0);float wsum=0.0;if(uDenoise>0.06&&s01>0.01){"+ // governor LQ (uQuality 0) skips denoise taps entirely: it is 4 of the ~74 HQ taps and the least visible at speed; MQ/HQ keep it so only the LQ flip changes it, under dwell+hysteresis
      "for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){"+
      "if(i!=0&&j!=0){}else{"+
      "vec3 s=(i==0&&j==0)?c:(i==1?bxp:(i==-1?bxm:(j==1?byp:bym))); /*round20 reuse blur cross taps*/"+
      "float w=exp(-dot(s-blur,s-blur)*28.0);dn+=s*w;wsum+=w;}}}else{dn=c;wsum=1.0;}dn/=wsum;"+ // weight vs blur, not centre: impulse-noise centre made all neighbour weights ~0, dn=c, speckle passed denoise then sharpening amplified it into per-pixel flicker
      "vec3 base=mix(c,dn,clamp(uDenoise,0.0,1.0)*0.32*s01*smoothstep(0.06,0.18,uDenoise)); /*round28 denoise gate pop*/"+ // s01: true bypass at strength 0
      // cap sharpening products: slider extremes (strength/struct 200%) hit
      // 7.6x and the halo clamp turned that into clipped contour bands
      "vec3 db=base-blur;db=sign(db)*max(abs(db)-(0.001+0.003*smoothstep(0.02,0.20,dot(mc,vec3(0.333)))),0.0); /*round20 fixed 0.004 deadzone erased dim texture; luminance-scaled*/float imp=clamp(length(dn-blur)/max(length(c-blur),0.001)*2.0,0.30,1.0); /*round50 ratio for periodic texture ~0.20 (dn centre weight 1/5) sat on 0.30 floor: flat 70pct tax on all texture sharpening, imp distinguished nothing; x2 texture imp 0.40, impulse ratio 0.097 stays floored, edges unchanged*/db*=mix(1.0,imp,clamp(uDenoise/0.25,0.0,1.0)*smoothstep(0.06,0.18,uDenoise)); /*round39 imp step at denoise gate*/ /*round21 denoise branch off at uDenoise 0.06 jumped impulse sharpening 2.86x one frame in LQ flip*/ /*round19 impulse pixel gain 2.1x: neighbours agree, centre deviates*/ /*deadzone: capture noise sharpened into per-pixel flicker*/;vec3 col=base+db*min(sharp*uStrength*uStruct,4.5)*mix(0.3,1.0,hud);"
      +"col=clamp(col,min(base,blur)-(min(0.09,0.026*clamp(sharp*uStrength*uStruct,1.7,4.5))) /*round20 halo cap: max sliders added Nyquist amplitude, not structure*/ /*halo scales with sharpen coeff: default 0.066, max 0.157; fixed 0.06 saturated strong edges, max sliders barely moved them*/,max(base,blur)+(min(0.09,0.026*clamp(sharp*uStrength*uStruct,1.7,4.5))) /*round20 halo cap: max sliders added Nyquist amplitude, not structure*/ /*halo scales with sharpen coeff: default 0.066, max 0.157; fixed 0.06 saturated strong edges, max sliders barely moved them*/);" // CAS halo guard: no ringing edges
      +"float lc=dot(db,vec3(0.333));col+=lc*min(0.12*uStruct*uStrength,0.24)*uSharpF*mix(0.3,1.0,hud);float halo=min(0.09,max(0.045+0.05*clamp(uStruct*uStrength-1.0,0.0,2.0)/2.0,0.026*clamp(sharp*uStrength*uStruct,1.7,4.5))); /*round20 halo cap*/col=clamp(col,min(base,blur)-halo,max(base,blur)+halo);"
      +"float bwF=clamp(max(uSpark,(uSharpF-0.5)*2.0),0.0,1.0); /*round50 blurW hung on HQ-only uSpark: MQ lost wide structure entirely, lambda8 softer than source, tier pop + gate pop; sharpF is 1 in MQ/HQ, 0.5 LQ, already smoothed*/vec3 blurW=blur;if(uStrength*uStruct>0.02&&bwF>0.05)blurW=mix(blur,(sampOff(vec2(spx.x*2.0,0.))+sampOff(vec2(-spx.x*2.0,0.))+sampOff(vec2(0.,spx.y*2.0))+sampOff(vec2(0.,-spx.y*2.0)))*0.25,smoothstep(0.05,0.35,bwF)); /*round49 blurW taps shed in LQ; blur fallback keeps puddle flatness; mix makes gate closure continuous*/blurW=mix(base,blurW,smoothstep(0.02,0.10,uStrength*uStruct)); /*round28 blurW gate bloom pop*/vec3 dbW=base-blurW;dbW=sign(dbW)*max(abs(dbW)-0.003,0.0);float impW=mix(1.0,imp,smoothstep(0.06,0.18,uDenoise));dbW=clamp(dbW*impW,vec3(-0.045*impW),vec3(0.045*impW)) /*round39*/ /*round23 clamp unscaled by imp*/;col+=dbW*min(0.60*uStrength*uStruct,1.1)*mix(0.25,1.0,bwF) /*round50 dbW gain follows blurW fade, MQ full wide structure*/ /*round49 blurW fallback=blur would double-count db in LQ*/ /*wide structure carries visible detail instead of Nyquist checker gain*/*uSharpF*mix(0.3,1.0,hud);if(uStrength*uStruct>0.02)col=clamp(col,min(base,blurW)-halo-0.03,max(base,blurW)+halo+0.03);"+ // lc edge lift was the one sharpen term not HUD-faded: HUD text edges got full lift while the main sharpen term above faded to 0.3 in the band
      "float cb=-0.1687*mc.r-0.3313*mc.g+0.5*mc.b+0.5;float cr=0.5*mc.r-0.4187*mc.g-0.0813*mc.b+0.5;"
      +"float skin=(1.0-smoothstep(0.0,0.08,abs(cb-0.42)))*(1.0-smoothstep(0.0,0.085,abs(cr-0.60)))*smoothstep(0.04,0.12,mc.r)*smoothstep(-0.03,0.03,mc.r-mc.g)*smoothstep(-0.03,0.03,mc.g-mc.b);"
      +"float mx=max(mc.r,max(mc.g,mc.b));float mn=min(mc.r,min(mc.g,mc.b));float satv=(mx-mn)/max(mx,0.001);"
      +"float leaf=smoothstep(0.0,0.34, /*round23 leaf mask slope flicker +-2.7/255 walking*/blur.g-max(blur.r,blur.b))*smoothstep(0.12,0.35,satv);"
      +"float edge=length(base-blur);float cLum=dot(mc,vec3(0.299,0.587,0.114));float notBar=smoothstep(0.0005,0.003,cLum);"
      +"float glass=smoothstep(0.02,0.40, /*round23 glass slope flicker*/blur.b-blur.r)*smoothstep(0.35,0.75,cLum)*(1.0-smoothstep(0.55,0.85,vScr.y)*(1.0-smoothstep(0.02,0.08,edge)));" // leaf/glass/edge early: puddle mask excludes foliage/glass
      +"float lum=dot(col,vec3(0.299,0.587,0.114));"+
      "float satF=min(1.0+(sat-1.0)*clamp(uStrength*uTone,0.0,2.5),1.75); /*max sliders clipped saturated neon gradation to flat primary*/satF=1.0+(satF-1.0)*(1.0-0.80*smoothstep(0.55,0.95,max(mc.r,max(mc.g,mc.b)))); /*round23 blue neon b>=0.75 clipped flat at defaults*/satF=1.0+(satF-1.0)*(1.0-0.45*smoothstep(0.6,0.95,satv)); /*round28 saturated neon minor channels crushed*/satF=mix(satF,1.0,skin*0.85*s01*uChar);satF=1.0+(satF-1.0)*mix(0.65,1.0,hud);col=mix(vec3(lum),col,satF);col=0.22+(col-0.22)*(1.0+(con-1.0)*0.90*clamp(uStrength*uTone,0.0,1.6)*mix(0.65,1.0,hud));col+=vec3(0.045,0.046,0.051)*(1.0-lum)*(1.0-lum)*min(g,1.4)*smoothstep(0.0,0.035,cLum) /*round55 lift gate slope 3.7x crawled near-black contour walking; wider gate + floor below*/ /*round41 sharpened lum gate crawled near-black contour walking*/* /*round29 lift gate 0.015-0.09 was ~1pct where needed: lum0.01-0.035 crushed near-black; notBar already excludes bars*/ /*round28 dark street net +0.3/255, lift only cancelled contrast crush*/ /*round18 max sliders crushed dark rain shadows -5/255: contrast 1.54 + GT toe beat capped lift*/ /*round17 dim facades net-darkened 4-6/255 despite lift*/mix(0.65,1.0,hud)*notBar; /*shadow lift: 0.02 grey crushed to 0.003 by contrast+GT, dim street detail gone*/ /*pivot at GT mid: 0.5 pivot crushed Silver shadows <0.069 to black before GT toe*/"+ // skin sat used to scale satF by 0.45 -> 0.55 absolute at Silver defaults: grey faces, below source saturation. Protect toward neutral 1.0. Sat/contrast also fade in the HUD band like every other add
      // fake reflection: smear bright areas from ABOVE on screen (+vScr.y)
      // smear/streak offsets are SCREEN pixels (px), not source texels
      // (spx): with spx the reflection length and streak wiggle grew up
      // to 2.5x when the capture-scale slider dropped to 40%, so the
      // same Silver Palace scene changed look with capture resolution.
      // Blur/denoise above keep spx=px*uTexel (radius in source texels;
      // uTexel=overlay px per source texel, smoothed in Java; holder is
      // fixed at capture size so it is 1.0 in normal operation).
      "float ground=smoothstep(0.25,0.85,1.0-vScr.y);"+ // was 0.45..0.95: mid-ground (feet/distant puddles, y~0.4) got ~0.15 factor, reflections only at the very bottom edge
            // flatness from base-blur, not mc-blur=(c-blur)/2: raw centre
      // capture noise flipped the puddle factor frame to frame on
      // dark wet ground (reflection flicker while walking); the
      // bilateral base suppresses isolated noise but keeps real
      // texture edges (dn~c there), so segmentation is unchanged.
      // At denoise 0 base=c and this is the old mask, by user choice.
      "float pud=0.0;if(vScr.y<=0.66){float puddle=ground*(1.6-0.6*ground)*  /*distant puddle mask lifted, bottom unchanged*/(1.0-0.65*smoothstep(0.18,0.50,cLum)*(1.0-0.6*smoothstep(0.02,0.08,mc.b-mc.r)))*(1.0-mix(0.65,0.60,wet)*smoothstep(0.12,0.35,length(mc-vec3(cLum))))*(1.0-mix(0.60,0.25,wet)*smoothstep(mix(0.04,0.08,wet),0.36,length(base-blur)))*(1.0-mix(0.40,0.15,wet)*smoothstep(mix(0.06,0.10,wet),mix(0.22,0.32,wet),length(base-blurW))) /*round49 puddle phase pumping 32-46pct reflection dip on cobble/tile while walking*/*(1.0-0.8*leaf)*(1.0-0.8*smoothstep(0.02,0.10,mc.g-max(mc.r,mc.b))) /*round25 grass pud 0.97: leaf ramp too shallow; asphalt g-max~0 unchanged*/*(1.0-0.6*glass)*(mix(0.62,0.70,wet)+(1.0-mix(0.62,0.70,wet))*smoothstep(-0.14,0.10,mc.b-mc.r)) /*round36 blue-ramp slope flickered pud 4pct per 0.01 colour drift, warm puddles dimmer*/ /*wider mask ramps: frame noise swung pud 5-10%, reflection flicker*/*(1.0-0.85*skin);" // warm dry surfaces/dark clothing read as puddles; wet ground reflects cool sky. Mild floor keeps warm-lit puddles
      +"pud=clamp(1.15*puddle,0.0,1.0)*(1.0-smoothstep(0.52,0.66,vScr.y));} /*round50 puddle mask ~8 smoothsteps ran on top 34pct where pud is exactly 0: bit-identical skip, pass1 ALU heat*/ /*round29 dark lower facade/wall pud~0.32 at y0.60 got ~18/255 fake reflection; distant ground y<=0.5 unchanged*/" // 1.6 saturated dry pale ground (concrete/snow/fog read as puddle, streaks+sparkle on dry)
      // Pure-black letterbox/cutscene bars read as perfect puddles
      // (dark+desaturated+flat), so smear/streak painted reflections
      // into the bar below the game and wet lift/fog/detail tinted it.
      // Near-black gate: bars are exactly 0, real wet ground is not.
      +"vec3 smear=vec3(0.0);vec3 smearMx=vec3(0.0);if(refl*uRefl*s01>0.02&&cLum>0.0005 /*round42 smear taps at strength0.02: 30 fetches for ~1/255*/&&pud>0.02&&vScr.y>0.10) /*round25 foreground smear taps sampled dark ground, 30 fetches for zero*/{if(uQuality>1.5||uSpark>0.45 /*round52 MQ spark0.4 re-enabled HQ 6-tap smear: MQ wet 114 vs HQ131 fetches, MODERATE shed only 13pct; MQ 4-tap branch restores shed, uniform unchanged*/){for(int i=1;i<=6;i++){vec3 t=softHi(sampSoft(vec2(0.0,dpx.y*float(i)*7.0) /*round43 down-flip branch switch vanished 21/35px taps before spark fade, -4.4/255 one frame*/,dpx.y*3.5),0.11)*1.08*hudAt(vScr+vec2(0.0,dpx.y*float(i)*7.0));smear+=t*((i==3||i==5)?smoothstep(0.4,1.0,uSpark):1.0); /*round56 HQ taps appeared weight0.4 MQ->HQ, cut 0.45 exit: thin-sign pop ~4/255*/ /*round42 HQ-only 21/35px avg taps popped 3.5-5.8/255 tier flip*/if((i==1||i==4||i==6)&&dot(t,vec3(0.299,0.587,0.114))>dot(smearMx,vec3(0.299,0.587,0.114)))smearMx=t*(1.0-float(i)*7.0/56.0); /*round30 mx common-subset taps only: HQ-only taps popped reflection 13/255 on tier flip*/}smear=max(smear/(4.0+2.0*smoothstep(0.4,1.0,uSpark)),0.72*smearMx /*round46 peak floor pumped thin sign 10.7/255 walking; uniform avg unchanged*/); /*round42 uniform unchanged*/}else if(uQuality>0.5||(uSharpF-0.5)*2.0>0.05){float mp[4]; /*round43 MQ->LQ 14px tap vanished before sharpF fade -6.2/255*/mp[0]=7.0;mp[1]=14.0;mp[2]=28.0;mp[3]=42.0;for(int i=0;i<4;i++){vec3 t=softHi(sampSoft(vec2(0.0,dpx.y*mp[i]),dpx.y*3.5),0.11)*1.08*hudAt(vScr+vec2(0.0,dpx.y*mp[i]));smear+=t*(mp[i]==14.0?clamp((uSharpF-0.5)*2.0,0.0,1.0):1.0); /*round42 MQ 14px avg popped 7.6-12.7/255 to LQ*/if(mp[i]!=14.0&&dot(t,vec3(0.299,0.587,0.114))>dot(smearMx,vec3(0.299,0.587,0.114)))smearMx=t*(1.0-mp[i]/56.0); /*round32 MQ mx included 14px tap HQ excludes: tier flip brightened 16.5/255*/}smear=max(smear/(3.0+clamp((uSharpF-0.5)*2.0,0.0,1.0)),0.72*smearMx /*round46 peak floor pumped thin sign 10.7/255 walking; uniform avg unchanged*/); /*round42*/ /*round28 nested HQ positions, tier flip cannot brighten/shift*/}else{float lp[3];lp[0]=7.0;lp[1]=28.0;lp[2]=42.0;for(int i=0;i<3;i++){vec3 t=softHi(sampSoft(vec2(0.0,dpx.y*lp[i]),dpx.y*3.5),0.11)*1.08*hudAt(vScr+vec2(0.0,dpx.y*lp[i]));smear+=t;if(dot(t,vec3(0.299,0.587,0.114))>dot(smearMx,vec3(0.299,0.587,0.114)))smearMx=t*(1.0-lp[i]/56.0);}smear=max(smear/3.0,0.72*smearMx /*round46 peak floor pumped thin sign 10.7/255 walking; uniform avg unchanged*/); /*round28 nested*/}}smear=capVec(smear,0.42);"+ // dy=stride/2 flat thin-line coverage; MQ 4 taps // max term sparse strip
      "vec3 streak=vec3(0.0);vec3 streakMx=vec3(0.0);if(wet*uRefl*s01>0.02&&pud>0.03 /*round42 streak taps near-off*/&&vScr.y>0.10 /*round40 fgFade(0.16)=0.259: round39 gate seamed streak 3-5/255 at y0.16*/&&(uQuality>1.5||uSpark>0.05) /*round40 streak term dead below spark0.05, taps shed ~10f sooner*/ /*round36 MQ streak taps actually shed (gate was quality>0.5, spark fade saved nothing in MQ)*/ /*round35 gate closure popped streak up to 2.5/255 at max sliders*/ /*round25 foreground streak taps zero add, mirror band carries foreground*/ /*round24 streak taps stop 13f into LQ not 22, pop <0.5/255*/ /*LQ sheds streak taps after uSpark fade: wet taps were biggest remaining hot-tier cost*/ /*pud floor made gate vacuous: 50 taps for <=0.003 add*/&&cLum>0.0005){float wig=sin(uTime*1.5+cLum*3.0 );if(uQuality>1.5||uSpark>0.45){for(int i=1;i<=6;i++){float fi=float(i); /*round56 HQ streak cut 144px tap instantly HQ->MQ*/ /*round23 streak 50 fetches worst value, foreground ~0; 6 taps stride15 same 90px reach*/"+
      "vec2 d=vec2(sin(fi*1.7)*wig*dpx.x*0.35,dpx.y*fi*24.0);"+ // round36 144px reach (90px = 3.3pct of 2712h, signs above puddle contributed nothing); same fetches, dy=stride/2 wiggle phase from local puddle luminance only, NOT vScr and NOT pud (pud contains the screen-anchored ground mask + noisy flatness term, so its phase rotated/jittered as a puddle crossed the screen). Slow+sub-pixel: 1.5rad/s, 0.8px, else the whole reflection field swam sideways while walking/running
      "vec3 t=softHi(sampSoft(d,dpx.y*12.0),0.10)*1.05*hudAt(vScr+d);streak+=t*(1.0-fi*24.0/173.0)*(fi>5.5?smoothstep(0.4,1.0,uSpark):1.0); /*round56 144px tap fade*/if(fi<5.5&&dot(t,vec3(0.299,0.587,0.114))>dot(streakMx,vec3(0.299,0.587,0.114)))streakMx=t*(1.0-fi*24.0/187.0);}streak=max(streak/(2.919+0.168*smoothstep(0.4,1.0,uSpark)),0.78*streakMx /*round46*/); /*round30 streak mx common subset*/ /*round23 distance weights/divisor rescaled, flat marginal dy=stride/2*/}else if(uQuality>0.5){for(int i=1;i<=5;i++){float fi=float(i);"+
      "float sp=fi<4.5?fi*24.0:120.0;vec2 d=vec2(sin(fi*1.7)*wig*dpx.x*0.35,dpx.y*sp); /*round28 nested HQ streak positions*/"+
      "vec3 t=softHi(sampSoft(d,dpx.y*12.0),0.10)*1.05*hudAt(vScr+d);streak+=t*(1.0-sp/173.0);if(sp<132.0&&dot(t,vec3(0.299,0.587,0.114))>dot(streakMx,vec3(0.299,0.587,0.114)))streakMx=t*(1.0-sp/187.0); /*round36 mx intersection: MQ 120 = HQ fi5 included both*/}streak=max(streak/2.919,0.78*streakMx /*round46*/);}else{for(int i=1;i<=5;i++){float fi=float(i);"+
      "float sp=fi<4.5?fi*24.0:120.0;vec2 d=vec2(sin(fi*1.7)*wig*dpx.x*0.35,dpx.y*sp); /*round28 nested HQ streak positions*/"+ // LQ phase = HQ pair mean, not pair second: wiggle popped sideways on quality flip
      "vec3 t=softHi(sampSoft(d,dpx.y*12.0),0.10)*1.05*hudAt(vScr+d);streak+=t*(1.0-sp/173.0);if(sp<132.0&&dot(t,vec3(0.299,0.587,0.114))>dot(streakMx,vec3(0.299,0.587,0.114)))streakMx=t*(1.0-sp/187.0); /*round36 mx intersection all tiers*/}streak=max(streak/2.919,0.78*streakMx /*round46*/); /*round28 nested divisor uniform response*/}}streak=capVec(streak,0.48);"+
      // Reflection gains recalibrated (simulated, uniform bright
      // above a full puddle, Silver refl 0.9/wet 1): old 2.2/1.6
      // gains + 0.42 streak threshold saturated the 0.22 cap already
      // at source brightness 0.6 (add 0.27 before cap, 1.15 at 0.9),
      // so reflections were a flat plateau, preset refl 0.35/0.5/0.9
      // all clipped to the same add, and the reflection slider was
      // dead above ~0.35. New 0.65/0.45 gains + 0.48 threshold grade
      // the add 0.05/0.15/0.21 at brightness 0.6/0.7/0.85 (peak
      // preserved via softCap asymptote 0.22); dry presets keep a
      // subtle smear (0.06/0.09 at refl 0.35/0.5, brightness 0.85)
      // instead of the same plateau. Bloom: softHi knee (was linear
      // max(base-0.72): slope pop as a light crossed 0.72 while
      // walking) from (base+mc)/2, so an isolated specular pixel
      // (base~1, mc~0.6) blooms ~0.04 not 0.24 at Silver bloom 0.85,
      // while a uniform bright area keeps the old peak
      // (softHi(1,0.72)*1.28 = 0.28, the old linear peak). mc alone
      // killed bloom at bright-area edges.
      "vec3 mirror=vec3(0.0);float mSrcY=0.62+(0.58-vScr.y)*0.55; /*round27 fold mapping duplicated same sign at y0.18+0.31, derivative jump swam; single monotonic compressed mirror*/if(wet>0.01&&uRefl>0.01&&s01>0.02&&pud>0.03 /*round42 mirror taps near-off*/&&cLum>0.0005&&mSrcY<0.98&&vScr.y<0.55) /*round28 mirror fade zero 0.55-0.58, 15 fetches wasted*/ /*round26 mirror gate: mid-screen triple-count + 15 fetches*/ /*round23 mirror is ONLY foreground reflection; uSpark gate zeroed it in LQ/SEVERE*/{vec3 mC=softHi(sampSoft(vec2(0.0,mSrcY-vScr.y),dpx.y*9.0),0.10)*hudAtM(vec2(vScr.x,mSrcY));mirror=mC;if(uSpark>0.02){mirror=mix(mC,max((mC+softHi(sampSoft(vec2(0.0,mSrcY-vScr.y+dpx.y*18.0),dpx.y*9.0),0.10)*hudAtM(vec2(vScr.x,mSrcY+dpx.y*18.0))+softHi(sampSoft(vec2(0.0,mSrcY-vScr.y-dpx.y*18.0),dpx.y*9.0),0.10)*hudAtM(vec2(vScr.x,mSrcY-dpx.y*18.0)))*0.333333,mC*0.80 /*round51 floor 0.72: MQ thin-sign mirror +18pct brighter than HQ, tier flip pumped opposite by sign size; 0.80 near tier-invariant with MQ spark 0.4*/ /*round46*/) /*round40 thin-centre sign HQ0.75 vs MQ0.85 brightened 13pct on tier drop; 0.85 exact invariance, uniform unchanged*/,clamp(uSpark,0.0,1.0));}mirror*= /*round31 LQ mirror 15 fetches never shed: centre band only when spark faded, crossfade no pop, -10 fetches/px hot*/ /*round29 per-band HUD mask: band tap sampled HUD icon centre excluded ~12/255*/ /*round26 equal bands: 0.5/0.25/0.25 comb strobed thin signs ~10/255 walking; flat kernel, uniform response unchanged*/ /*round25 single mirror tap = blurred blob, no streak elongation; band funded by foreground smear/streak gate*/ /*round20 mirror kernel 3->9px: sharp screen-anchored sign image swam on ground while walking*/(1.0-smoothstep(0.93,0.99,mSrcY)) /*round27 monotonic src foreground 0.88-0.94 was faded 0.45-0.83 nearest weakest*/*smoothstep(0.0,0.025,vScr.y) /*round24 foreground mirror 0.07->0.35 at y=0.01, only reflection there*/*smoothstep(0.02,0.12,mSrcY-vScr.y)*(1.0-smoothstep(0.35,0.55,vScr.y));} /*round26 mirror foreground-only: full smear+streak+mirror mid-screen saturated softCap, gradation compressed*/float charZone=(1.0-smoothstep(0.04,0.22,abs(vScr.x-0.5))) /*round36 centre band cut 45pct: world reflections pumped crossing centre panning*/ /*round25 off-centre legs full reflection*/ /*wider: off-centre legs collected full reflection*/*smoothstep(0.20,0.40,1.0-vScr.y)*(1.0-0.45*smoothstep(0.80,0.98,1.0-vScr.y));float smearFade=clamp((pud-0.02)/0.03,0.0,1.0);float streakFade=clamp((pud-0.03)/0.03,0.0,1.0);float graze=mix(1.35,1.0,ground);float fgFade=smoothstep(0.10,0.28,vScr.y); /*round25 hard foreground gate would pop at y0.10 pitched-down*/vec3 reflAdd=(smear*fgFade*smearFade*refl*0.22*(1.0+0.45*(1.0-uSpark)) /*round37 1.8x smear comp brightened MQ uniform reflection +6pct while far streak died: tier-flip pop sign depended on distance*/* /*LQ streak/mirror shed: smear compensates, reflection -56%->~-25% hot, softCap bounds*/mix(mix(0.25,0.05,wet),1.0,pud)*(1.0-0.30*charZone) /*round25 coat pud 0.92, cut was 30pct max*/ /*round23 centre band halved world reflections crossing centre; legs still cut*/*mix(0.25,1.0,wet) /*round22 wet slider 0 kept ~49pct reflection via smear; dry means dry, wet1 unchanged*/ /*round20 dark coat kept ~73% reflection; centre-bottom cut stronger*/+streak*fgFade*streakFade*wet*sqrt(pud)*0.14*graze*min(1.0,uSpark*1.6) /*round52 MQ pays full streak taps for 40pct signature; 64pct at same cost, HQ unchanged*/*smoothstep(0.0,0.10,uSpark)*(1.0-0.30*charZone) /*round25 coat pud 0.92, cut was 30pct max*/ /*round23 centre band halved world reflections crossing centre; legs still cut*/ /*round20 dark coat kept ~73% reflection; centre-bottom cut stronger*/+mirror*streakFade*wet*sqrt(pud)*0.22*graze*mix(0.85,1.0,uSpark) /*round23 foreground 22->32/255, LQ keeps 85%*/*(1.0-0.30*charZone) /*round25 coat pud 0.92, cut was 30pct max*/ /*round23 centre band halved world reflections crossing centre; legs still cut*/ /*round20 dark coat kept ~73% reflection; centre-bottom cut stronger*/) /*ground^2 falloff (pud contains ground) made feet/distant puddles 6x weaker than bottom edge; charZone screen-anchored dimming softened*/*(1.0-0.8*skin*(1.0-pud));reflAdd*=mix(1.35,0.70,smoothstep(0.02,0.35,vScr.y)); reflAdd=max(mix(vec3(dot(reflAdd,vec3(0.299,0.587,0.114))),reflAdd,1.35),vec3(0.0)); /*round31 saturated reflection minor channel negative, hue clipping*/col*=1.0-0.12*wet*pud*smoothstep(0.02,0.25,lum); /*round28 wet albedo darkening, reflection contrast*/col+=softCap(reflAdd*uRefl*clamp(uRefl/0.03,0.0,1.0)*min(g,1.6),0.12*clamp(uRefl,0.5,1.8),0.24*clamp(uRefl,0.5,1.8))*hudWet*notBar;col+=softHi(mc,0.35)*bloom*0.10* /*round29 bloom blurW knee0.60: zero halo, inner contour band crawled walking, small lamps 0; mc knee0.35 same uniform peak, onset 1px*/ /*round20 bloom knee up: neon cores clipped, gradation flattened*/ /*round17 bloom was core lift clipping signs, halo <=4px; blurW-only + lower gain*/mix(0.3,1.0,hud)*min(g,1.6)*notBar; /*bottom puddle zone faded to 0 by hud; dim lamps bloomed 0 at 0.72 knee, white peak kept*/"+ // bloom from denoised base, not raw c: per-pixel specular noise bloomed as flicker while running; smear was ground-only: full-strength wash over dry ground and character legs; puddle-weight it and keep it off skin
      // edge separation for buildings/characters; edge from
      // base-blur for the same reason: c-blur let per-pixel noise
      // lift flat sky/fog and gate sparkle on/off while running.
      "vec3 colPre=col;col*=1.0+min(edge,0.5)*min(0.35*uBuild*uStrength*uStruct,0.7)*(1.0-skin)*mix(0.3,1.0,hud);col=clamp(col,colPre-0.02,colPre+0.08);"+ // no extra *s01: uStrength already gates, doubling made it quadratic. Lift clamped: this multiply ran AFTER the sharpen halo guard and could push edges 2x past neighbours (ringing/shimmer while moving)
      // semantic-ish masks: skin / foliage / glass relight (DLSS5 material approximation)
      "col+=skin*vec3(0.035,0.018,0.005)*(1.0-clamp(col.r,0.0,1.0))*uChar*min(g,1.6)*mix(0.3,1.0,hud); /*round25 pale face r0.85 +0.07 clipped highlight detail in RGBA8*/"+ // mask adds were full-strength in the HUD band: green/blue/skin-tone HUD icons got leaf/glass/skin shifts
      "col+=leaf*vec3(-0.006,0.018,0.004) /*round33 foliage green +31 cartoon*/ /*round26 foliage +40/255 default cartoon vs grade*/ /*round23*/*uPlant*min(g,1.6)*mix(0.3,1.0,hud);"+
      "col+=glass*vec3(0.02,0.04,0.065) /*round23*/*min(uRefl,1.3)*uBuild*min(g,1.6)*mix(0.3,1.0,hud);"+
      // rain sparkle: feature-anchored, NOT screen cells (the old 4px
      // screen grid swam across the ground while walking). But the
      // colour hash must be CONTINUOUS in mc: floor(mc*24)+step(0.93,h)
      // popped glints fully on/off whenever walking/compression drift
      // crossed a 1/24 colour cell (h jumped to an unrelated value,
      // twinkle phase h*40 with it). Value-noise over colour cells at
      // half the old frequency (1/12), smoothstep threshold calibrated
      // to the old mean glint density (simulated: mean spark 0.035 vs
      // 0.034, full-pop jumps 9x rarer), twinkle slowed 9->4.5 rad/s,
      // phase spread one cycle (h*6.283, not 40), pulse widened
      // ^8->^4 with amplitude 0.22->0.16 so mean glint energy is kept
      // but peak strobe drops. Flat areas (no edge) still get no glints.
      "if(uSpark>0.01&&wet>0.01&&uRefl>0.01&&s01>0.01&&ground>0.03&&hud>0.01&&pud>0.10) /*pud 0.03..0.10: 4 hashes+sin for <0.001 add, pure heat*/{vec2 p=mc.xy*9.0+mc.z*2.6+vec2(edge*5.0,-edge*3.5);vec2 cell=floor(p);vec2 f=p-cell;vec2 u=f*f*(3.0-2.0*f);"+
      "float h=mix(mix(hashC(cell),hashC(cell+vec2(1.0,0.0)),u.x),mix(hashC(cell+vec2(0.0,1.0)),hashC(cell+vec2(1.0,1.0)),u.x),u.y);"+
      "float tw=0.5+0.5*sin(uTime*3.0+h*6.283);tw*=tw;tw*=tw;tw=0.75+0.25*tw; /*sparkle pulse amplitude -45%*/float spark=smoothstep(0.65,0.98,h)*tw*max(smoothstep(0.015,0.10,edge),0.18*pud)*clamp((pud-0.10)/0.05,0.0,1.0);"+
      "col+=spark*hudWet*wet*sqrt(ground)*mix(0.25,1.0,pud)*smoothstep(0.02,0.12,lum)*vec3(0.5,0.6,0.75)*0.032*min(1.0,uSpark*1.6) /*round52 MQ sparkle 64pct not 40pct, same hash cost*/*min(uRefl,1.0)*s01;}"+ // lum gate was 0.25..0.7: dark wet puddles (lum~0.15) got NO glints, bright dry ground got them; flat allowance 0.25->0.08 pud (whole flat patch pulsed in unison ~3.2/255 at 0.72Hz) + pud>0.03 gate/fade (4 hashes+sin over ~55% of screen in LQ for <=0.0045 add at pud~0)
      "col+=wet*(1.0-cLum)*vec3(0.030,0.034,0.040) /*round41 wet lift smoothed gate*/*min(uTone*min(g,1.5),1.5)* /*round31 dark facade change was blue veil +2/255, now neutral +4-5*/ /*product gave +43/255 blue veil at max*/mix(0.65,1.0,hud)*notBar*mix(0.55,1.0,ground);col=mix(col,col*vec3(0.96,1.0,1.08),clamp(wet*0.30*min(g,1.5),0.0,0.75)*mix(0.65,1.0,hud)*mix(0.45,1.0,ground)*notBar); /*dim shadow crush net-darkened wet ground; lift was 3-9/255 blue and capped at strength 100%*/"+ // wet blue tint was whole-screen incl HUD band; lift gated by notBar so black bars stay black
      "" // HUD band: full-strength highlight compression + GT dimmed white HUD text to ~0.86 even in the protected band // was ungated: strength 0 (A/B compare) still compressed highlights 1.0->0.92, so compare lied and toggling popped
      +"col=max(col,c*0.9); /*round55 near-black floor: contrast crushed <0.008 to black, contour band*/"+"if(uTone*s01>0.01&&(any(lessThan(col,vec3(0.22)))||any(greaterThan(col,vec3(0.532)))))col=mix(col,gt(col), /*gt is identity in [0.22,0.532]: skip pow+exp there*/clamp(uTone,0.0,1.25)*(0.40+0.18*smoothstep(0.65,0.95,max(col.r,max(col.g,col.b))))*(0.40+0.60*smoothstep(0.10,0.30,max(col.r,max(col.g,col.b)))) /*round26 dark asphalt lum +5.5/255 only, GT toe clawed lift; round24 floor 0.55*/ *s01 /*round23 highlight-only GT, shadows unchanged*/ /*round18 GT toe mix 0.8 at tone200 crushed shadows*/*mix(0.65,1.0,hud));"+
      // MiDaS route: depth proxy = screen height+luminance (far=top+bright)
      // until a benchmarked model uploads inverse depth (near=bright, so
      // far=1-r) and uDepthModel>0 blends it in. Default 0 = proxy only.
      // Detail/depth textures are sampled in screen coords (vScr), NOT the
      // producer-transformed vUv, so uploads cannot come out flipped.
      "float dproxy=clamp(vScr.y*0.75+lum*0.35,0.0,1.0);"
      +"if(uDepthModel>0.001)dproxy=mix(dproxy,1.0-texture2D(uDepthTex,vScr).r,clamp(uDepthModel,0.0,1.0));"
      // depth/detail gated by s01 too: strength 0 (A/B compare) must be a
      // true bypass, not "everything off except fog and AI residual"
      +"col=mix(col,mix(vec3(0.10,0.12,0.18),vec3(0.62,0.68,0.78),lum),uDepth*s01*hud*smoothstep(0.55,1.0,dproxy)*0.18*notBar);"
      +"col*=1.0-uDepth*s01*hud*(1.0-smoothstep(0.0,0.35,dproxy))*0.10;"
      // Real-ESRGAN async residual: mid-grey neutral, decode (tex-0.5)*2*CLAMP
      +"if(uDetailAmt>0.001)col+=(texture2D(uDetail,vScr).rgb-0.5)*0.12*uDetailAmt*s01*mix(0.35,1.0,hud)*notBar;"+ // async residual lags HUD changes ~0.5s (EMA+cadence): full strength at the edges ghosted HUD outlines
      "col=c+(col-c)*smoothstep(0.04,0.08,s01) /*round48 near-off gate step popped 2-10/255 at max sliders; defaults unchanged*/*(1.0+(uAlphaComp-1.0)*clamp(min(col,1.0-col)*4.0,0.75,1.0) /*round24 alpha-comp delivered only 87.5% delta*/); /*window alpha 0.79 dilutes every delta 21% in final composite vs live game underneath; pre-compensate delta (capped in Java) so displayed effect = intended, ghost edge weight also drops*/bvec3 nn=notEqual(col,col);col=vec3(nn.r?c.r:col.r,nn.g?c.g:col.g,nn.b?c.b:col.b);gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}";
    static final String VS2="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;"+
      "void main(){gl_Position=aPos;vUv=aUv;}";
    // Temporal stability (TAA-like): blend with previous enhanced frame, adaptively.
    // Small change -> strong blend (no flicker); large change (fast run/turn) -> weak blend (no ghosting).
    // Previous colour is clamped near current (neighbourhood clamp) so trails cannot form.
    static final String FSC=PREC+"varying vec2 vUv;"+
      "uniform sampler2D uCur;uniform sampler2D uPrev;uniform float uTemporal;uniform float uHasPrev;uniform vec2 uRes;uniform float uDt60;uniform float uQuality;uniform float uWet;uniform float uTexel;uniform float uSameFrame;uniform float uCap;uniform vec2 uSearch;uniform float uFarRing;"+
      // Ring radii below are NOMINAL px: overlay px at the anchor point
      // (75% capture, 60fps capture interval), i.e. a fixed display
      // velocity. px=uSearch/uRes converts nominal -> uv, where Java
      // sets uSearch=(overlay/display per axis)/0.75*clamp(dtCap,0.5,2).
      // Fixed overlay-px rings were display-motion wrong everywhere
      // else: at 30fps a running pan moves history 2x as far per frame
      // and had no candidate (blend collapsed, flicker while running,
      // exactly when a heavy game/thermal cap held 30fps); at 120fps
      // or 40% capture the 11px ring reached 2-2.5x the intended
      // display velocity with display-unit gaps to match, inviting
      // wrong matches in rain/foliage. Anchor keeps the tuned default
      // (75%/60fps) bit-identical; tap counts per tier unchanged.
      // block-search candidate, unrolled: 8x cos/sin per pixel was pure heat.
      // Penalty is in nominal px (op normalised by uSearch), not overlay
      // px: the same display velocity must carry the same prior at any
      // capture scale/FPS. Unnormalised it scaled with uSearch^2, so at
      // 30fps the outer rings that finally had the right candidate were
      // penalised 4x and lost to the centre, and at 120fps far wrong
      // matches were penalised 4x less.
      "vec4 pick(vec2 off,vec3 c,vec4 cur){vec3 qq=texture2D(uPrev,vUv+off).rgb;"+
      "vec2 op=off*uRes/uSearch;float d=dot(c-qq,c-qq)+0.000003*dot(op,op) /*round30 perfect 11px match lost to centre diff<0.038*/ /*round24 perfect 11px running match lost to centre diff 0.055*/;return d<cur.w?vec4(qq,d):cur;}"+
      "void main(){vec3 c=texture2D(uCur,vUv).rgb;vec2 px=uSearch/uRes;"+ // uv per nominal px (see uSearch above); history is overlay-res, motion in that space scales with overlay/display ratio and capture interval
      "vec4 prev0=texture2D(uPrev,vUv);vec3 p0=prev0.rgb;"+
      // commit redraw (uSameFrame=3, settled controls / AI upload on a
      // static frame): exact c becomes history. Blending it like a
      // settling preview left the static scene stuck part-way to the
      // new controls forever (error sa*diff, up to 0.023 at temporal
      // 0.55 / 0.041 at 1.0) until the game moved. Age still updates.
      "if(uSameFrame>2.5){float age0=clamp(prev0.a+0.025*uDt60,0.0,1.0)*uHasPrev;"+ // same frame: control change is not scene motion
      "gl_FragColor=vec4(c,age0);return;}"+
      // settling preview redraw: blend toward history so it does not
      // flicker against blended real frames while controls move
      "if(uSameFrame>0.5){float ePx2=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float hs2=smoothstep(0.45,0.9,prev0.a)*(1.0-smoothstep(0.0,0.018*min(uRes.x,uRes.y),ePx2));float sa=min(uTemporal*exp(-length(c-p0)*6.5) /*round23*/*uHasPrev*(1.0-0.8*hs2)*(1.0-0.06*clamp(uWet,0.0,1.0) /*round23*/*smoothstep(0.38,0.92,1.0-vUv.y)),uCap);gl_FragColor=vec4(mix(c,p0,sa),prev0.a*uHasPrev);return;}"+ // preview blend mirrors real-frame HUD/wet cuts + cap: uncapped preview over-blended HUD-band pixels while dragging sliders, then the next real frame popped. Age dies with invalidated history (preset change), else HUD-static CAS suppression leaked into the new preset
      "if(uTemporal<0.08||uHasPrev<0.5){float d0=length(c-p0);"+
      "float age0=clamp(prev0.a+(d0<0.004?0.025*uDt60:-min(0.08,(d0-0.004)*8.0)*min(uDt60,2.0)),0.0,1.0)*uHasPrev;"+ // decay proportional to change, capped 0.08*uDt60/frame: 0.25 cap let one cooldown-digit change crash age and CAS weight pop 0.1->0.97 in two frames, then fade ~0.6s (HUD shimmer per change); moving world edges still lose static status in ~7 frames
      "float ePx0=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float hs0=smoothstep(0.45,0.9,prev0.a)*(1.0-smoothstep(0.0,0.018*min(uRes.x,uRes.y),ePx0));float a0=min(uTemporal*exp(-d0*6.5)*(1.0-0.8*hs0)*(1.0-0.06*clamp(uWet,0.0,1.0)*smoothstep(0.38,0.92,1.0-vUv.y)),uCap)*uHasPrev; /*round56 early exit omitted HUD/wet cuts: retention jumped up to 6.5x crossing uTemporal0.08*/gl_FragColor=vec4(mix(c,p0,a0),age0);return;}"+
      "float dcEarly=length(c-p0);if(dcEarly<0.004){float ageE=clamp(prev0.a+0.025*uDt60,0.0,1.0)*uHasPrev;float ePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float hs=smoothstep(0.45,0.9,prev0.a)*(1.0-smoothstep(0.0,0.018*min(uRes.x,uRes.y),ePx));float aE=uTemporal*exp(-dcEarly*6.5)*uHasPrev*(1.0-0.8*hs)*(1.0-0.06*clamp(uWet,0.0,1.0) /*round23*/*smoothstep(0.38,0.92,1.0-vUv.y));aE=min(aE,uCap);gl_FragColor=vec4(mix(c,p0,aE),ageE);return;}"+"vec3 mu=c;vec3 mu2=c*c;"+
      "vec2 pxN=uTexel/uRes;float nSig=1.0;for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){if((i!=0||j!=0)&&(i==0||j==0) /*round28 cross sigma all tiers: -4 fetches HQ/MQ, clamp tier-consistent*/){vec3 s=texture2D(uCur,vUv+vec2(float(i),float(j))*pxN).rgb;mu+=s;mu2+=s*s;nSig+=1.0;}}"+ // sigma taps at source-texel spacing: adjacent display px of an upscaled capture are bilinear-correlated and underestimate variance, over-tightening the clamp
      "mu/=nSig;vec3 sig=sqrt(max(mu2/nSig-mu*mu,0.0));"+
      "vec4 best=vec4(p0,dot(c-p0,c-p0));"+
      "if(uQuality>1.5){best=pick(vec2(px.x,0.0),c,best);best=pick(vec2(-px.x,0.0),c,best);best=pick(vec2(0.0,px.y),c,best);best=pick(vec2(0.0,-px.y),c,best);best=pick(vec2(px.x*2.75,0.0),c,best);best=pick(vec2(-px.x*2.75,0.0),c,best);"+
      "best=pick(vec2(0.0,px.y*2.75),c,best);best=pick(vec2(0.0,-px.y*2.75),c,best);"+
      "vec2 dg=px*1.94;best=pick(dg,c,best);best=pick(-dg,c,best);"+
      "best=pick(vec2(dg.x,-dg.y),c,best);best=pick(vec2(-dg.x,dg.y),c,best);"+
      // outer ring at 5.5 nominal px: a walking pan moves history 4-6 nominal px/frame;
      // without it diff spiked, blend collapsed and flicker came
      // back exactly while walking. 8 extra plain-2D taps, quality-gated;
      // neighbourhood clamp + diff gate still bound any wrong match.
      "vec2 dg2=px*3.89;best=pick(vec2(px.x*5.5,0.0),c,best);best=pick(vec2(-px.x*5.5,0.0),c,best);"+
      "best=pick(vec2(0.0,px.y*5.5),c,best);best=pick(vec2(0.0,-px.y*5.5),c,best);"+
      "best=pick(dg2,c,best);best=pick(-dg2,c,best);"+
      "best=pick(vec2(dg2.x,-dg2.y),c,best);best=pick(vec2(-dg2.x,dg2.y),c,best);"+
      // 8 nominal-px cardinal ring fills the 5.5->11 gap: an 8/frame
      // running pan had 2.5 residual on the nearest candidate, diff
      // spiked, blend collapsed and flicker returned exactly while
      // running. Outer ring 11: fast turns move history 8-12/frame.
      // HQ only; penalty+clamp bound wrong picks.
      "best=pick(vec2(px.x*8.0,0.0),c,best);best=pick(vec2(-px.x*8.0,0.0),c,best);"
      +"best=pick(vec2(0.0,px.y*8.0),c,best);best=pick(vec2(0.0,-px.y*8.0),c,best);"
      +"vec2 dg8=px*5.66;best=pick(dg8,c,best);best=pick(-dg8,c,best);best=pick(vec2(dg8.x,-dg8.y),c,best);best=pick(vec2(-dg8.x,dg8.y),c,best);"
      +"vec2 dg3=px*7.78;best=pick(vec2(px.x*11.0,0.0),c,best);best=pick(vec2(-px.x*11.0,0.0),c,best);"+
      "best=pick(vec2(0.0,px.y*11.0),c,best);best=pick(vec2(0.0,-px.y*11.0),c,best);"+
      "best=pick(dg3,c,best);best=pick(-dg3,c,best);"+
      "best=pick(vec2(dg3.x,-dg3.y),c,best);best=pick(vec2(-dg3.x,dg3.y),c,best);}else if(uQuality>0.5){"+
      // governor MQ: 28 picks (1/2.75/5.5/8 cardinal + 1.94/3.89/5.66 diag,
      // 8 cardinal), dropping only the 11px outer ring HQ uses for
      // fast turns; walking/running pans keep their candidates
      "best=pick(vec2(px.x*2.75,0.0),c,best);best=pick(vec2(-px.x*2.75,0.0),c,best);best=pick(vec2(0.0,px.y*2.75),c,best);best=pick(vec2(0.0,-px.y*2.75),c,best);"+
      "vec2 dg=px*1.94;best=pick(dg,c,best);best=pick(-dg,c,best);best=pick(vec2(dg.x,-dg.y),c,best);best=pick(vec2(-dg.x,dg.y),c,best);"+
      "best=pick(vec2(px.x*5.5,0.0),c,best);best=pick(vec2(-px.x*5.5,0.0),c,best);best=pick(vec2(0.0,px.y*5.5),c,best);best=pick(vec2(0.0,-px.y*5.5),c,best);"+
      "best=pick(vec2(px.x*8.0,0.0),c,best);best=pick(vec2(-px.x*8.0,0.0),c,best);best=pick(vec2(0.0,px.y*8.0),c,best);best=pick(vec2(0.0,-px.y*8.0),c,best);"
      +"vec2 dg2=px*3.89;best=pick(dg2,c,best);best=pick(-dg2,c,best);best=pick(vec2(dg2.x,-dg2.y),c,best);best=pick(vec2(-dg2.x,dg2.y),c,best);"
      +"vec2 dg8=px*5.66;best=pick(dg8,c,best);best=pick(-dg8,c,best);best=pick(vec2(dg8.x,-dg8.y),c,best);best=pick(vec2(-dg8.x,dg8.y),c,best);"
      +"float ir=uFarRing>0.5?11.0:1.0; /*round45 raw dt flipped ring every frame*/best=pick(vec2(px.x*ir,0.0),c,best);best=pick(vec2(-px.x*ir,0.0),c,best);best=pick(vec2(0.0,px.y*ir),c,best);best=pick(vec2(0.0,-px.y*ir),c,best); /*round44 MQ/LQ lost 11px ring exactly at low fps/fast motion: swap 1px ring, same taps*/}else{"+ // 1px ring instead of 8px-diag: slow walking 1-2px/frame had no MQ/LQ candidate, blend collapsed when governor stepped down; same taps
      // LQ nested subset of MQ/HQ radii (1/2.75/5.5/8 cardinal + 3.89
      // diag, 20 picks): governor flips only lose candidates, never
      // shift radii, so blend cannot pop while walking/running hot.
      "best=pick(vec2(px.x*2.75,0.0),c,best);best=pick(vec2(-px.x*2.75,0.0),c,best);best=pick(vec2(0.0,px.y*2.75),c,best);best=pick(vec2(0.0,-px.y*2.75),c,best);"+
      "vec2 dg1=px*1.94;best=pick(dg1,c,best);best=pick(-dg1,c,best);best=pick(vec2(dg1.x,-dg1.y),c,best);best=pick(vec2(-dg1.x,dg1.y),c,best);"
      +"best=pick(vec2(px.x*5.5,0.0),c,best);best=pick(vec2(-px.x*5.5,0.0),c,best);best=pick(vec2(0.0,px.y*5.5),c,best);best=pick(vec2(0.0,-px.y*5.5),c,best); /*round20 LQ had no 5.5 walking ring: blend collapsed hot+walking; 5.5 is MQ/HQ subset, same taps*/"
      +"best=pick(vec2(px.x*8.0,0.0),c,best);best=pick(vec2(-px.x*8.0,0.0),c,best);best=pick(vec2(0.0,px.y*8.0),c,best);best=pick(vec2(0.0,-px.y*8.0),c,best); /*round25 LQ max ring 5.5: running pan had no candidate exactly when hot, blend collapsed; same 20 picks*/"
      +"float ir=uFarRing>0.5?11.0:1.0; /*round45 raw dt flipped ring every frame*/best=pick(vec2(px.x*ir,0.0),c,best);best=pick(vec2(-px.x*ir,0.0),c,best);best=pick(vec2(0.0,px.y*ir),c,best);best=pick(vec2(0.0,-px.y*ir),c,best); /*round44 MQ/LQ lost 11px ring exactly at low fps/fast motion: swap 1px ring, same taps*/}"+ // 1px ring instead of 8px-diag: slow walking 1-2px/frame had no MQ/LQ candidate, blend collapsed when governor stepped down; same taps
      "vec3 p=clamp(best.rgb,mu-1.25*sig-0.015,mu+1.25*sig+0.015); /*round49 clamp taxed period-2 grain to 0.875x raw even static*/bvec3 np=notEqual(p,p);p=vec3(np.r?c.r:p.r,np.g?c.g:p.g,np.b?c.b:p.b);float diff=length(c-p);float page=prev0.a;"+
      "float edgePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float edgeF=1.0-smoothstep(0.0,0.018*min(uRes.x,uRes.y),edgePx);float hudStatic=smoothstep(0.45,0.9,page)*edgeF;"+
      "float gateDiff=diff;float varCut=1.0-0.18*smoothstep(0.03,0.12,length(sig))*smoothstep(0.004,0.02,gateDiff); /*round40 early-exit/preview omit varCut: retention jumped 22pct at diff0.004, rain/foliage flicker*/ /*round19 min-of-36 wrong matches inflated blend in rain/foliage*/ /*round18 pick penalty floor collapsed blend in motion even on perfect far match; clamp bounds ghost*/float a=uTemporal*exp(-gateDiff*6.5) /*round23 walking-rain blend a 0.225->0.315, clamp bounds ghost*/ /*diff 0.1: blend 0.22->0.30, neighbourhood clamp still bounds ghost*/*uHasPrev*varCut*(1.0-0.8*hudStatic)*(1.0-0.06*clamp(uWet,0.0,1.0) /*round23*/*smoothstep(0.38,0.92,1.0-vUv.y));a=min(a,uCap);"+ // retention decays with elapsed time (uCap=0.65^dtCap from Java: pow() here was per-pixel ALU for a uniform value). NOTE: no // comments inside shader strings: concatenated without newlines, one ate the rest of this shader and progComp never compiled (direct mode, no temporal/CAS). Wet blend cut was whole-screen (characters/buildings/sky lost stability in the rain preset), then 0.35 on the ground: that let streak/sparkle flicker through unsmoothed exactly where reflections are, while diff gate + neighbourhood clamp already bound ghosting. 0.12 keeps a little reflection responsiveness, restores most stability (a 0.36->0.48 at wet=1)
      // age rate is per-second (uDt60), not per-frame: 30fps vs 120fps used
      // to change HUD-static detection and ghost lifetime 4x. Threshold
      // 0.004 (was 0.012): a slow pan's per-frame diff stayed under 0.012,
      // so world edges aged as "static HUD", blend/CAS cut there, then age
      // crashed when lag crossed the threshold: edge flicker band. True
      // HUD is bit-static (diff ~0) and still ages.
      "float dc0=length(c-p0);if(!(dc0>=0.0))dc0=1.0;float age=clamp(page+(dc0<0.004?0.025*uDt60:-min(0.08,(dc0-0.004)*8.0)*min(uDt60,2.0)),0.0,1.0)*uHasPrev;"+
      "gl_FragColor=vec4(mix(c,p,a),age);}";
    // AMD CAS (approx) AFTER temporal blend: final crispness without amplifying flicker
    // highp: mediump vUv steps ~1.2px at 2400 wide, so CAS taps land on the
    // wrong texels and sharpening turns into shimmer
    // CAS radius is uTexel overlay px (one source texel).
    static final String FSK=PREC+"varying vec2 vUv;uniform sampler2D uTex;uniform vec2 uRes;uniform float uCas;uniform float uTexel;uniform float uAlphaComp;"+
      "void main(){vec2 px=uTexel/uRes;vec4 e4=texture2D(uTex,vUv);vec3 e=e4.rgb;"+
      "float age=e4.a;float edgePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float edgeF=1.0-smoothstep(0.0,0.018*min(uRes.x,uRes.y),edgePx);"+
      "float hudStatic=smoothstep(0.45,0.9,age)*edgeF;"+
      // CAS off (strength 0 / A/B): exact copy, skip neighbour taps and
      // the dither hash (computed-but-unused ALU on every bypass frame)
      "if(uCas<0.001){gl_FragColor=vec4(clamp(e,0.0,1.0),1.0);return;}float dh0=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))));if(uCas<0.03){float el0= /*round40 CAS taps outlived visual gain in LQ fade, sub-LSB pop*/dot(e,vec3(0.333));gl_FragColor=vec4(clamp(e+(dh0-0.5)*(1.0/255.0)*clamp((0.05-uCas)/0.04,0.0,1.0)* /*round24 LQ dither was 125x too small vs quantisation*/ /*round21 dither-only full amplitude vs main branch min(1,cas*4): 25x grain jump at cas 0.01*/(1.0-hudStatic)*smoothstep(0.0,0.08,el0)*(1.0-smoothstep(0.92,1.0,el0)),0.0,1.0),1.0);return;}"+
      // interleaved-gradient-noise dither: stable in mediump, unlike
      // fract(sin(dot(gl_FragCoord,..))) which bands diagonally
      "float dh=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))));"+
      "vec3 b=texture2D(uTex,vUv-vec2(0.0,px.y)).rgb;vec3 d=texture2D(uTex,vUv-vec2(px.x,0.0)).rgb;"+
      "vec3 f=texture2D(uTex,vUv+vec2(px.x,0.0)).rgb;vec3 h=texture2D(uTex,vUv+vec2(0.0,px.y)).rgb;"+
      "vec3 mn=min(e,min(min(b,d),min(f,h)));vec3 mx=max(e,max(max(b,d),max(f,h)));"+
      "vec3 amp=clamp(min(mn,1.0-mx)/max(mx,0.001),0.0,1.0);"+
      // CAS weight range is [-0.2,-0.125] for sharpness 0..1. uCas is the
      // strength slider (up to 2): the old clamp(0,2) gave w=-0.275 and
      // 1+4*w*amp crossed zero on flat areas -> sign-flipped noise in
      // fog/sky. Scale by clamped strength so 0 really means no CAS.
      "float cas=clamp(uCas,0.0,1.0);float w=(-0.125-0.075*cas)*cas*0.65; /*pass1 unsharp 1.9x already; full CAS after temporal gave 3.2x Nyquist noise gain = rain/foliage shimmer*/w*=1.0-0.9*hudStatic;"+
      "vec3 col=(b*w*amp+d*w*amp+f*w*amp+h*w*amp+e)/max(1.0+4.0*w*amp,0.18);"+
      "col=clamp(col,mn-0.03,mx+0.03);col=e+(col-e)*(1.0+(uAlphaComp-1.0)*clamp(min(col,1.0-col)*4.0,0.75,1.0) /*round24 alpha-comp delivered only 87.5% delta*/); /*CAS delta was diluted 21% by window alpha, pass1 delta was not*/"+
      "float el=dot(e,vec3(0.333));col+=(dh-0.5)*(1.0/255.0)*max(0.85,max(min(1.0,cas*4.0),clamp((0.05-cas)/0.04,0.0,1.0))) /*round30 dither dip 0.2 mid LQ fade, banding transient*/*(1.0-hudStatic) /*round24 continuous full dither as CAS fades*/*smoothstep(0.0,0.08,el)*(1.0-smoothstep(0.92,1.0,el));gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}"; // dither faded near black/white: static screen grid speckled letterbox bars and shimmered over moving fog
    float sAlphaComp=-1f; float alphaComp(){return sAlphaComp>0f?sAlphaComp:alphaCompTarget();} float alphaCompTarget(){return Math.max(1f,Math.min(1.35f,1f/Math.max(fin(overlayAlpha,0.75f),0.01f)) /*round52 NaN alpha cap poisoned compensation forever*/ /*round21 cap 1.6 negative old-frame coefficient -0.36 ringing at alpha 0.6; 0.75 operating alpha needs 1.33*/ /*low device alpha cap: displayed delta 0.81->0.96 of intended at alpha 0.6; gamut-edge factor in shader bounds clipping*/);} // no 0.6 gate: crossing it popped whole effect +37% in one frame
    public EnhanceView(Context ctx,int preset){ super(ctx);
        this.preset=Math.max(0,Math.min(PRESET.length-1,preset)); if(lastGovMs>0&&System.currentTimeMillis()-lastGovMs>300000){govTier=2;govBackoff=1;govTrialBackoff=1;lastGovTier=2;lastGovBackoff=1;lastGovTrialBackoff=1;} qualityTier=govTier;lastGovMs=System.currentTimeMillis(); /*round38 expiry from last change: 10min steady LQ then restart 20s later discarded memory, HQ burst; qualityTier claimed old tier*/ // remembered hot LQ had no expiry: cool phone hours later needed ~27s to reach HQ // stored clamped too: service compares view.preset against button indices
        float[] p=PRESET[this.preset];
        sSharp=p[0];sSat=p[1];sCon=p[2];sBloom=p[3];sPresetRefl=p[4];sWet=p[5];wet=p[5];
        // GLSurfaceView defaults the holder to RGB_565 (no alpha channel):
        // a transparent clear then still composites as opaque black, the
        // black square over the game. TRANSLUCENT holder + alpha-8 EGL
        // config gives a real RGBA surface so fail-open clears (below)
        // show the game through. Normal frames write alpha=1, unchanged.
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setEGLContextClientVersion(2); setEGLConfigChooser(new EGLConfigChooser(){public EGLConfig chooseConfig(EGL10 egl,EGLDisplay d){int[] alpha={8,1,0};for(int a:alpha){int[] at={EGL10.EGL_RED_SIZE,8,EGL10.EGL_GREEN_SIZE,8,EGL10.EGL_BLUE_SIZE,8,EGL10.EGL_ALPHA_SIZE,a,EGL10.EGL_RENDERABLE_TYPE,4,EGL10.EGL_NONE};EGLConfig[] cf=new EGLConfig[1];int[] n=new int[1];if(egl.eglChooseConfig(d,at,cf,1,n)&&n[0]>0){eglAlphaOk=a>0;return cf[0];}}return null;}}); /*no alpha-8 config = GL thread dies, bubble/panel alive = v16 lookalike; fall back alpha>0 then any*/ setPreserveEGLContextOnPause(true); setRenderer(this); setRenderMode(RENDERMODE_WHEN_DIRTY); }
    @Override public void surfaceDestroyed(SurfaceHolder h){ super.surfaceDestroyed(h); Runnable r=surfaceGone; if(r!=null)try{r.run();}catch(Throwable ignored){} } /*round51*/
    void setSurfaceReady(Consumer<Surface> r){ready=r;Surface s=cachedSurface;
        if(r!=null&&s!=null)try{r.accept(s);}catch(Throwable ignored){}}
    @Override protected void onDetachedFromWindow(){ super.onDetachedFromWindow(); lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovTrialBackoff=govTrialBackoff;lastGovMs=System.currentTimeMillis(); /*round38 stamp session end*/
        // overlay removed: stop AI threads and release the capture producer,
        // else SurfaceTexture keeps the VirtualDisplay feeding a dead view
        slotGen++; detailUploaded=false; depthUploaded=false; sFreshDetail=0f; sFreshDepth=0f; detailEngine.stop(); depthEngine.stop(); // stop, not reset: in-flight depth frame must not resurrect fog on reattach
        // null the fields BEFORE releasing: a frame callback racing the
        // release must see st==null and be rejected, not latch frame=true
        // for a dead producer
        SurfaceTexture oldSt=st; st=null; Surface oldSurface=cachedSurface; cachedSurface=null;
        hasFrame=false; frame=false; frameSt=null; hasPrev=false; firstDrawn=false; hiddenAliveNotified=false;
        if(oldSt!=null){try{oldSt.setOnFrameAvailableListener(null);oldSt.release();}catch(Throwable ignored){}}
        if(oldSurface!=null){try{oldSurface.release();}catch(Throwable ignored){}} }
    void setCaptureBufferSize(int bw,int bh){if(bw<=0||bh<=0)return;capBufW=bw;capBufH=bh;try{queueEvent(()->{SurfaceTexture s=st;if(s!=null)try{s.setDefaultBufferSize(bw,bh);}catch(Throwable ignored){}});}catch(Throwable ignored){}}
    void renotifySurface(){Surface s=cachedSurface;Consumer<Surface> r=ready;
        if(s!=null&&s.isValid()&&r!=null)try{r.accept(s);}catch(Throwable ignored){} poke();}
    void setFpsListener(Consumer<Integer> l){fpsL=l;
        // Replay the first-frame signal if the listener attaches after the
        // first draw (service sets it after addView): notifiedFirst is
        // already consumed then, so without this a static first frame
        // never raised overlay alpha and the watchdog killed the session.
        // Volatile write-then-read on both sides: one side always sees it.
        if(l!=null&&firstDrawn)try{l.accept(0);}catch(Throwable ignored){} }
    /** Control changed: redraw even if the game frame is static. */
    void poke(){ try{requestRender();}catch(Throwable ignored){} }
    public void onFrameAvailable(SurfaceTexture s){ if(s!=st)return; // stale producer after recreate: must not latch the new (empty) texture
        // Earliest pending frame only: if the GL thread is saturated and
        // several frames coalesce, the wait of the first one is the
        // governor signal (see pickupEmaMs); restamping each arrival
        // would hide the queue behind the newest frame.
        if(!frame)frameAvailNs=System.nanoTime();
        frameSt=s;frame=true;
        // lastFrameMs is stamped only when a frame is actually DRAWN
        // (onDrawFrame): stamping here made the service watchdog/stale
        // checks believe a dead GL path (shader compile failure, stalled
        // GL thread, repeated updateTexImage failure) was healthy, so a
        // frozen/black overlay stayed up forever instead of failing open.
        try{requestRender();}catch(Throwable ignored){} }
    int shader(int type,String src){int s=GLES20.glCreateShader(type);if(s==0)return 0;
        GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);int[] ok=new int[1];
        GLES20.glGetShaderiv(s,GLES20.GL_COMPILE_STATUS,ok,0);
        if(ok[0]==0){android.util.Log.e("aigfx","shader: "+GLES20.glGetShaderInfoLog(s));
            GLES20.glDeleteShader(s);return 0;}return s;}
    public void onSurfaceCreated(GL10 gl,EGLConfig cfg){
        uni.clear(); att.clear(); // before deletes/early returns: stale locations keyed by deleted program ids could be reused by new programs
        // Delete previous GL objects BEFORE creating anything new.
        // Preserve-on-pause is only a hint: if the context was preserved,
        // forgetting the ids leaked 3 full-res FBO textures + 3 programs
        // per recreate (rotation / screen-off cycles -> GPU OOM). If the
        // context is brand new, the old names do not exist in it and GL
        // silently ignores deleting nonexistent names; deleting before
        // any creation here means no fresh object can have reused those
        // numbers yet, so this is safe in both cases.
        if(prog!=0)GLES20.glDeleteProgram(prog);
        if(progComp!=0)GLES20.glDeleteProgram(progComp);
        if(progCopy!=0)GLES20.glDeleteProgram(progCopy);
        GLES20.glDeleteTextures(3,new int[]{tex,detailTex,depthTex},0);
        GLES20.glDeleteFramebuffers(3,fbo,0); GLES20.glDeleteTextures(3,fboTex,0);
        if(probeFbo!=0)GLES20.glDeleteFramebuffers(1,new int[]{probeFbo},0);
        if(probeTex>0)GLES20.glDeleteTextures(1,new int[]{probeTex},0);
        slotGen++; probeFbo=0;probeTex=0;probeFails=0;probeFailed=false;probePending=false;lastProbeNs=0;govDwell=0;hiddenClears=0; // pending probe dies with its FBO: reading it after recreate would read the window/default FB. Governor tier/EMA survive surface recreate: resetting to HQ on rotation popped quality up then back down
        // reset ids so the failure paths below cannot leave a stale prog
        // that slips past onDrawFrame's prog==0 gate and draws garbage
        prog=progComp=progCopy=tex=detailTex=depthTex=0;
        fbo=new int[3];fboTex=new int[3];hist=1;out=2;hasPrev=false;hasFrame=false;frame=false;frameSt=null;notifiedFirst=false;firstDrawn=false;hiddenAliveNotified=false;fboOk=false;/*lowQ survives recreate: hot phone must not pop HQ*/lastPreset=-1;w=0;h=0;lastDrawNs=0;snapControls=true;sCas=-1f;sSpark=-1f;sSharpF=-1f;sAlphaComp=-1f;latchFails=0;drawFails=0;hasPrevMtx=false;progRetry=0;progAttempts=0;progFailNotified=false;fboRetry=0;fboAttempts=0;forceCommitGen.set(0);forceCommitSeen=0;commitPending=false;timeInit=false;dtCap=1f;dtSmooth=1f;rawDtCap=1f;dt60=1f;ctrlDt=1f;govProbe=0;govProbeTier=-1;govTrialProbe=0;govTrialTier=-1;govTrialDwell=0;govTrialHold=0;govPartialTrial=false;thermalHeavyLq=false;thermalHeavySets=0; /*round53 stale heavy*/ /*round42 hold survived discontinuity*/govCooldown=0;govDir=0;tempFarRing=false; /*round48 far-ring survived recreate*/ /*round32 trial survived recreate, stale baseline revert*/ lowQDwell=0;thermalMqDwell=0;thermalRetestDwell=0; /*round50*/sFreshDetail=0f;sFreshDepth=0f;detailUploaded=false;depthUploaded=false; // slot textures recreated neutral: stale freshness would pop the next AI upload in at full amount over the rotated scene
        GLES20.glDisable(GLES20.GL_BLEND);GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);GLES20.glColorMask(true,true,true,true);
        SurfaceTexture oldSt=st; Surface oldSurface=cachedSurface;
        int[] t=new int[1];tex=0;
        for(int i=0;i<3&&tex==0;i++){GLES20.glGenTextures(1,t,0);tex=t[0];} // bounded retry: one transient gen failure used to zombie the session until the 135s watchdog
        if(tex==0){ // gen failure: SurfaceTexture(0) is undefined, bail cleanly
            android.util.Log.e("aigfx","external texture gen failed");
            st=null;cachedSurface=null;
            if(oldSt!=null){try{oldSt.setOnFrameAvailableListener(null);oldSt.release();}catch(Throwable ignored){}}
            if(oldSurface!=null){try{oldSurface.release();}catch(Throwable ignored){}}
            Runnable sf=surfaceFail; if(sf!=null)try{sf.run();}catch(Throwable ignored){}
            return; }
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        st=null;
        for(int i=0;i<3&&st==null;i++){try{ st=new SurfaceTexture(tex); if(capBufW>0&&capBufH>0)try{st.setDefaultBufferSize(capBufW,capBufH);}catch(Throwable ignored){} st.setOnFrameAvailableListener(this,new android.os.Handler(android.os.Looper.getMainLooper())); }
            catch(Throwable e){ android.util.Log.e("aigfx","SurfaceTexture",e); st=null; }}
        if(st==null){ cachedSurface=null;
            if(oldSt!=null){try{oldSt.setOnFrameAvailableListener(null);oldSt.release();}catch(Throwable ignored){}}
            if(oldSurface!=null){try{oldSurface.release();}catch(Throwable ignored){}}
            Runnable sf=surfaceFail; if(sf!=null)try{sf.run();}catch(Throwable ignored){}
            return; }
        uni.clear(); att.clear(); slotW=new int[2];slotH=new int[2];lastTs=0;lastCaptureNs=0;sameTsCount=0;tsStuck=false; prog=makeProg(VS,FS); progComp=makeProg(VS2,FSC); progCopy=makeProg(VS2,FSK);
        detailTex=makeSlotTex((byte)128); // neutral residual = mid-grey, NOT zero
        depthTex=makeSlotTex((byte)128);  // neutral depth until model uploads
        cachedSurface=null;
        for(int i=0;i<3&&cachedSurface==null;i++){try{ cachedSurface=new Surface(st); }
            catch(Throwable e){ android.util.Log.e("aigfx","Surface",e); cachedSurface=null; }}
        if(cachedSurface==null){ Runnable sf=surfaceFail; if(sf!=null)try{sf.run();}catch(Throwable ignored){} } // fail fast honest stop, not 45/90s misleading toasts + 135s watchdog
        if(cachedSurface!=null&&ready!=null){try{ready.accept(cachedSurface);}catch(Throwable e){android.util.Log.e("aigfx","surface ready",e);}}
        // release the previous producer only after the new surface is bound
        if(oldSt!=null){try{oldSt.setOnFrameAvailableListener(null);oldSt.release();}catch(Throwable ignored){}}
        if(oldSurface!=null){try{oldSurface.release();}catch(Throwable ignored){}}
    }
    int makeSlotTex(byte grey){int[] t=new int[1];GLES20.glGenTextures(1,t,0);
        if(t[0]==0)return 0; // never define the default texture by accident
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,t[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
        ByteBuffer zb=ByteBuffer.allocateDirect(4);zb.put(new byte[]{grey,grey,grey,(byte)255});zb.position(0);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,1,1,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,zb);
        return t[0];}
    /** Backend thread -> GL thread upload. Guards: sane size, exact length.
     *  Rows are in screen orientation: first row in the buffer is the
     *  BOTTOM of the screen (vScr.y=0), sampled via vScr in the shader.
     *  Caller must pass a fresh array per upload: it is read later on the
     *  GL thread, so reusing/mutating it would tear the upload. */
    void uploadSlotTex(final int which,final byte[] rgba,final int w,final int h){
        // 1920 cap matches the engines' encode caps: 960 silently dropped
        // any larger residual/depth upload, so AI would never appear
        if(rgba==null||which<0||which>1||w<=0||h<=0||w>1920||h>1920||rgba.length!=w*h*4)return; // which indexes slotW/slotH on the GL thread: an out-of-range slot would crash that thread inside queueEvent
        final int gen=slotGen; try{queueEvent(()->{if(gen!=slotGen)return; int id=which==0?detailTex:depthTex;if(id==0)return;if(which==0)detailUploaded=true;else depthUploaded=true;
            // Drain stale GL errors first (like readProbe): an error left
            // by an earlier call would otherwise be blamed on this upload
            // and fail-neutralise a good slot, dipping AI freshness.
            for(int i=0;i<16&&GLES20.glGetError()!=GLES20.GL_NO_ERROR;i++);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,id);
            // reused direct buffer: allocateDirect per upload at AI
            // cadence (8-10 Hz) churned native memory for nothing
            if(uploadBuf==null||uploadBuf.capacity()<rgba.length)
                uploadBuf=ByteBuffer.allocateDirect(rgba.length);
            uploadBuf.clear();uploadBuf.put(rgba);uploadBuf.position(0);
            if(slotW[which]==w&&slotH[which]==h)
                GLES20.glTexSubImage2D(GLES20.GL_TEXTURE_2D,0,0,0,w,h,
                    GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,uploadBuf);
            else{slotW[which]=w;slotH[which]=h;
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,w,h,0,
                    GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,uploadBuf);}
            if(GLES20.glGetError()!=GLES20.GL_NO_ERROR){ // incomplete texture samples (0,0,0,1): detail=-0.06 darkening / depth=max fog at full freshness. Fail neutral.
                if(which==0)detailUploaded=false;else depthUploaded=false;slotW[which]=0;slotH[which]=0;
                ByteBuffer zb=ByteBuffer.allocateDirect(4);zb.put(new byte[]{(byte)128,(byte)128,(byte)128,(byte)255});zb.position(0);
                GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,1,1,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,zb);
                while(GLES20.glGetError()!=GLES20.GL_NO_ERROR);} });
            // static game frame: redraw so the uploaded AI shows now,
            // not whenever the game happens to produce another frame
            if((which==0?aiDetail:depthModelAmt)>0.01f&&(lastFrameMs==0||System.currentTimeMillis()-lastFrameMs>250)){forceCommitGen.incrementAndGet();poke();} } // forceCommit: settled poke normally redisplays history, which would hide the just-uploaded AI on a static frame
        catch(Throwable ignored){} } // detached view: drop the upload
    void uploadDetailResidual(byte[] rgba,int w,int h){uploadSlotTex(0,rgba,w,h);}
    void uploadDepth(byte[] rgba,int w,int h){uploadSlotTex(1,rgba,w,h);}
    int makeProg(String vs,String fs){int v=shader(GLES20.GL_VERTEX_SHADER,vs);
        int f=shader(GLES20.GL_FRAGMENT_SHADER,fs);
        if(v==0||f==0){if(v!=0)GLES20.glDeleteShader(v);if(f!=0)GLES20.glDeleteShader(f);return 0;}
        int pr=GLES20.glCreateProgram();if(pr==0){GLES20.glDeleteShader(v);GLES20.glDeleteShader(f);return 0;}
        GLES20.glAttachShader(pr,v);GLES20.glAttachShader(pr,f);GLES20.glLinkProgram(pr);
        int[] ok=new int[1];GLES20.glGetProgramiv(pr,GLES20.GL_LINK_STATUS,ok,0);
        GLES20.glDeleteShader(v);GLES20.glDeleteShader(f);
        if(ok[0]==0){android.util.Log.e("aigfx","link: "+GLES20.glGetProgramInfoLog(pr));
            GLES20.glDeleteProgram(pr);return 0;}return pr;}
    void makeFbos(){ fboOk=false; if(w<=0||h<=0)return;
        // any-nonzero, not just [0]: a partial gen failure could leave
        // fbo[0]==0 with live ids in [1]/[2], which then leaked on resize
        if(fbo[0]!=0||fbo[1]!=0||fbo[2]!=0||fboTex[0]!=0||fboTex[1]!=0||fboTex[2]!=0){
            GLES20.glDeleteFramebuffers(3,fbo,0);GLES20.glDeleteTextures(3,fboTex,0);
            fbo=new int[3];fboTex=new int[3];}
        GLES20.glGenFramebuffers(3,fbo,0); GLES20.glGenTextures(3,fboTex,0);
        boolean ok=true;
        for(int i=0;i<3;i++){ if(fbo[i]==0||fboTex[i]==0){ok=false;break;} // gen failure: binding 0 defines the default texture and the window FB checks "complete"
          GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[i]);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
          GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
          GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,w,h,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
          GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo[i]);
          GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,fboTex[i],0);
          // undefined contents otherwise; clear so history/age start at zero
          GLES20.glClearColor(0f,0f,0f,0f);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
          if(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)!=GLES20.GL_FRAMEBUFFER_COMPLETE)ok=false;}
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0); hasPrev=false;hist=1;out=2;
        if(!ok){ // incomplete FBO would render nowhere: opaque black overlay
            android.util.Log.e("aigfx","FBO incomplete, direct-to-screen fallback");
            GLES20.glDeleteFramebuffers(3,fbo,0);GLES20.glDeleteTextures(3,fboTex,0);
            fbo=new int[3];fboTex=new int[3];return;}
        fboOk=true; }
    FloatBuffer quadBuf;
    FloatBuffer quad(){if(quadBuf==null){float[] verts={-1,-1,0,0, 1,-1,1,0, -1,1,0,1, 1,1,1,1};
        quadBuf=ByteBuffer.allocateDirect(verts.length*4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quadBuf.put(verts);}quadBuf.position(0);return quadBuf;}
    java.util.HashMap<String,Integer> att=new java.util.HashMap<>();
    int A(int pr,String n){String k=pr+":"+n;Integer v=att.get(k);if(v==null){v=GLES20.glGetAttribLocation(pr,n);att.put(k,v);}return v;}
    void bindQuad(int pr,FloatBuffer buf){
        int aPos=A(pr,"aPos"),aUv=A(pr,"aUv");
        // enabling attrib -1 (optimised out) is a GL error, not a no-op
        if(aPos>=0){GLES20.glEnableVertexAttribArray(aPos);
            buf.position(0);GLES20.glVertexAttribPointer(aPos,2,GLES20.GL_FLOAT,false,16,buf);}
        if(aUv>=0){GLES20.glEnableVertexAttribArray(aUv);
            buf.position(2);GLES20.glVertexAttribPointer(aUv,2,GLES20.GL_FLOAT,false,16,buf);}}
    // dt-based smoothing: same time constant at 30/60/120fps (k = per-60fps-frame)
    float lerpK(float a,float b,float k){float f=1f-(float)Math.pow(1f-k,Math.min(ctrlDt,6f)); /*ctrlDt gap-reset/same-frame-capped, so no pause jump; below 30fps time constants stay per-second*/ return a+(b-a)*f;}
    float lerp(float a,float b){return lerpK(a,b,0.12f);}
    // Control targets arrive from other threads (sliders/toggles/thermal).
    // A NaN target would poison its smoothed copy forever (lerp never
    // recovers from NaN) and out-of-range values blow out shader adds,
    // so sanitise/clamp to the UI ranges once per frame.
    static float fin(float v,float fb){return Float.isFinite(v)?v:fb;}
    static float clampT(float v,float lo,float hi,float fb){return Math.max(lo,Math.min(hi,fin(v,fb)));}
    boolean off(float s,float t){return Math.abs(s-t)>0.003f;}
    int w,h;
    public void onSurfaceChanged(GL10 gl,int width,int height){
        GLES20.glViewport(0,0,width,height);
        if(width==w&&height==h&&fboOk)return; // same size: keep history, no temporal pop
        w=width;h=height;probePending=false;hiddenClears=0;detailUploaded=false;depthUploaded=false;sFreshDetail=0f;sFreshDepth=0f;slotGen++;makeFbos();} // geometry changed: old probe/AI slots belong to old layout
    // Fail open: no frame yet / dead shader path / failed latch must show
    // the game through, never an opaque black square at overlay alpha
    // 0.79. Surface recreation (rotation, screen off/on) resets hasFrame
    // while the window alpha stays up, and a bare return left undefined
    // (black) surface contents on screen until the next capture frame,
    // forever if none came. Needs the TRANSLUCENT holder (constructor).
    void clearTransparent(){ if(w<=0||h<=0)return;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
        GLES20.glViewport(0,0,w,h);
        GLES20.glClearColor(0f,0f,0f,0f);GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT); }
    boolean drewNewFrame;
    public void onDrawFrame(GL10 gl){lastDrawMs=System.currentTimeMillis();
        long t0=System.nanoTime(); probeThisFrame=false; drewNewFrame=false;
        // Entry-to-entry interval includes the previous frame's EGL swap
        // wait (after onDrawFrame returns), where a saturated GPU blocks:
        // submit time alone left the governor blind at 60fps capture.
        // entry measured between NEW-frame draws only: settling/probe redraws at vsync diluted it and masked GPU saturation during slider drags
        try{drawFrame(gl);drawFails=0;} /*any successful draw resets: scattered transients accumulated to kill*/catch(Throwable t){android.util.Log.e("aigfx","drawFrame",t);try{clearTransparent();}catch(Throwable ignored){} if(++drawFails>=5){drawFails=0;Runnable sf=surfaceFail;if(sf!=null)try{sf.run();}catch(Throwable ignored){}}} /*repeated GL failure masqueraded as open-the-game*/
        finally{ if(drewNewFrame){float entryMs=(lastEntryNs==0||t0-lastEntryNs>250_000_000L)?0f:(t0-lastEntryNs)/1e6f; lastEntryNs=t0;
            if(!probeThisFrame)governor((System.nanoTime()-t0)/1e6f,entryMs,lastPickupMs);} } }
    // Frame-time governor: step tap tiers down only on sustained heavy
    // draw submit (overlay cost), up only after a long light stretch.
    // Dwell+cooldown keep tier flips rare enough not to pop; thermal
    // lowQ overrides independently. Probe render/read frames excluded
    // (any residual readback wait would falsely step quality down).
    void governor(float drawMs,float entryMs,float pickupMs){
        float capMs=dtCap*16.667f;
        if(!govInit){govInit=true;drawEmaMs=Math.min(drawMs,6f); /*first-frame hitch poisoned EMA, stepped HQ->MQ at startup*/capEmaMs=capMs;entryEmaMs=entryMs>0?entryMs:capMs;pickupEmaMs=pickupMs;return;}
        if(entryMs<=0){govDwell=0;govDir=0;govProbe=0;govProbeTier=-1;govTrialProbe=0;govTrialTier=-1;govTrialDwell=0;govTrialHold=0;govPartialTrial=false; /*round53*/ /*round42 hold survived discontinuity*/ /*round32 probe/trial froze across pause, stale baseline*/drawEmaMs=Math.min(drawMs,11f);capEmaMs=capMs;entryEmaMs=capMs;pickupEmaMs=Math.min(pickupMs,capMs);return;} /*round21 resume hitch poisoned draw EMA unclamped*/ // gap/hidden resume: stale EMA+dwell stepped tier on first resumed frame
        // EMA + dwell/cooldown by elapsed time (dtCap units), not per
        // frame: frame counts made step-down take 4.5s at 10fps / 0.38s
        // at 120fps and recovery 12s / 3s. 60fps values unchanged.
        float ga=1f-(float)Math.pow(0.95f,Math.max(0.25f,Math.min(3f,dtCap)));
        drawEmaMs+=(drawMs-drawEmaMs)*ga; capEmaMs+=(capMs-capEmaMs)*ga; if(entryMs>0)entryEmaMs+=(entryMs-entryEmaMs)*ga; pickupEmaMs+=(pickupMs-pickupEmaMs)*ga;
        if(govCooldown>0)govCooldown-=dtCap; // cooldown blocks step-UP only (light branch below): returning here delayed MQ->LQ to ~4.5s and probe-revert to ~3.75s while saturated, exactly when heat/FPS loss is worst; step-down/revert still need the 45-unit dwell
        // Closed-loop step-up check: absolute thresholds cannot tell
        // native-45fps from overlay-caused 60->45 (cap=entry=22ms reads
        // "light", tier stepped UP while causing the loss). After a
        // step-up, if cap AND entry both sit >12% above the lower-tier
        // baseline sustained, the step caused it: revert + backoff.
        if(lowQ||thermalMq){ /*round45 preserve govTier, quality capped separately*/govProbe=0;govProbeTier=-1;govTrialProbe=0;govTrialTier=-1;govTrialDwell=0;govPartialTrial=false; /*round53*/ govCooldown=Math.max(govCooldown,180f);govBackoff=1;govTrialBackoff=1;lastGovBackoff=1;lastGovTrialBackoff=1; /*round48 thermal exit kept backoff4: HQ recovery 24-48s after cooling*/lastGovTier=govTier;lastGovMs=System.currentTimeMillis();} /*round40 trial/probe verdicts under thermal cap poisoned backoff/hold up to 80s; clear without verdict any tier*/
        if(govProbe>0){govProbe-=dtCap;
            if(!lowQ&&govTier==govProbeTier&&((capEmaMs>govBaseCap*1.06f+0.7f&&entryEmaMs>govBaseEntry*1.06f+0.7f)||(pickupEmaMs>govBasePickup+3f&&pickupEmaMs>8f)) /*round35 vsync-locked saturation: cap/entry pinned, pickup rose, probe never reverted*/){
                if((govProbeDwell+=dtCap)>=45){govTier--;govProbe=0;govProbeTier=-1;govProbeDwell=0;govDwell=0;govDir=0;govCooldown=180;govBackoff=Math.min(4,govBackoff*2);lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis();
                    android.util.Log.i("aigfx","governor probe revert tier "+govTier+" cap="+capEmaMs+" base="+govBaseCap);}
                return; }
            govProbeDwell=Math.max(0f,govProbeDwell-dtCap); /*round29 sustained means sustained*/
            if(govProbe<=0){govProbeTier=-1;govProbeDwell=0;govBackoff=1;lastGovBackoff=1;} /*round20 backoff never decayed: ~30s LQ->HQ after one heavy episode*/ }
        // Pickup delay (frame-available -> latch) is the one signal that
        // separates native-30 (GL idle, pickup ~0) from overlay-caused
        // 60->30 / 120->60 (frame waits behind the swap): cap/entry
        // intervals rise together in both cases and cannot tell them
        // apart, so the tier could step UP while halving the game rate.
        boolean heavy=drawEmaMs>Math.max(11f,0.35f*capEmaMs)||(capEmaMs>42f&&drawEmaMs>7f&&(pickupEmaMs>8f||entryEmaMs>1.1f*capEmaMs))|| /*round42 native20fps trapped MQ: draw thresholds ignored frame budget, HQ wet only 3pct time*/entryEmaMs>Math.max(12f,1.5f*capEmaMs) /*120fps halved to 60: entry16.7 cap8.3 was under 25 floor, governor blind*/||(pickupEmaMs>Math.max(10f,capEmaMs)&&(capEmaMs>25f||drawEmaMs>7f))||(capEmaMs>19f&&capEmaMs<50f&&pickupEmaMs>0.6f*capEmaMs&&entryEmaMs>0.9f*capEmaMs); /*round27 governor blind overlay-caused 60->45/30: submit CPU-only, pickup ~half interval under old threshold, HQ held halving fps until thermal; native idle pickup ~0 so sustained wait = queue behind swap*/ // entry>>capture interval = swap-wait GPU saturation coalescing overlay frames (judder+heat) even when capture/submit look fine; native 30fps entry~=cap so no false step-down // <20fps capture = GPU saturated (swap wait invisible to drawMs), step down even if submit is cheap // native-30fps cap alone never steps down // cap>42ms (<24fps): GPU queue saturation hides from draw-submit time (swap wait is outside onDrawFrame), step down anyway
        boolean light=!heavy /*round37 heavy+light overlap cycled MQ burst every 12-48s at native 20fps*/&&!(capEmaMs>19f&&capEmaMs<=50f&&pickupEmaMs>Math.max(8f,0.4f*capEmaMs)) /*round36 pickup 8-13.2ms at native30 was neither heavy/light/trial: remembered LQ never recovered, HQ never shed; step-up probe decides*/ /*round26 overlay-caused 60->45fps read light, stepped UP into loss; guard only blocks step-up, no forced step-down/native trap*/ /*round21 step-up at overlay-caused 20-30fps cap40-50 pickup12 read light*/ /*round20 overlay-caused 60->30 read light and stepped UP; native-30 pickup~0 unaffected, no forced step-down*/&&drawEmaMs<11f /*round47 dead band draw10-11 cap<=19 neither heavy nor light forever*/ /*round35 dead band zero at native30: +-0.2ms noise cycled tier ~18s*/ /*round18 governor dead band 6.5-11ms never recovered tier*/&&entryEmaMs<=Math.max(12f,1.5f*capEmaMs)&&pickupEmaMs<Math.max(8f,capEmaMs); // pickup includes fixed vsync phase (~one capture interval, phase-locked): requiring <8ms trapped tier at MQ/LQ forever after any step-down // overlay cost only: low native FPS must not trap LQ // recoverable at native 30fps // native-30fps game: cap ~33ms forever, recovery must not require 38fps+
        // no step-down while thermal LQ forces quality 0
        if(govTrialProbe>0){govTrialProbe-=dtCap;
            if(heavy){govTrialProbe=0;govTrialTier=-1;govTrialBackoff=1;} /*real heavy confirms lower tier*/
            else if(govTrialProbe<=0){ if(govTier==govTrialTier&&!((capEmaMs<govTrialBaseCap*0.95f&&entryEmaMs<govTrialBaseEntry*0.95f)||pickupEmaMs<govTrialBasePickup-3f)&&capEmaMs<govTrialBaseCap*0.98f&&entryEmaMs<govTrialBaseEntry*0.98f&&pickupEmaMs<=govTrialBasePickup+3f /*round53 pickup guard*/){govTrialHold=600f;govPartialTrial=true;govPartialAge=0f;govDwell=0;govDir=0;android.util.Log.i("aigfx","governor trial partial-keep tier "+govTier+" cap="+capEmaMs+" base="+govTrialBaseCap);} /*round52 MQ shed below 5pct keep threshold reverted+backoff, LQ never trialled; >2pct both = partial keep, short hold, backoff untouched so next trial steps down*/ else if(govTier==govTrialTier&&!((capEmaMs<govTrialBaseCap*0.95f&&entryEmaMs<govTrialBaseEntry*0.95f)||pickupEmaMs<govTrialBasePickup-3f) /*round35 trial improved pickup only, cap pinned by game pacing, reverted+backoff*/ /*round33 trial 45->50 improvement rejected*/){govTier=Math.min(2,govTier+1);govCooldown=360;govTrialBackoff=Math.min(32,govTrialBackoff*2) /*round50 native 60/30 phase-locked pickup trialled MQ 5s every ~17-35s forever; revert verdict = native proven, remember it ~4x longer (heavy clause still sheds true saturation)*/;lastGovTrialBackoff=govTrialBackoff;lastGovTier=govTier;lastGovMs=System.currentTimeMillis();android.util.Log.i("aigfx","governor trial revert tier "+govTier+" cap="+capEmaMs+" base="+govTrialBaseCap);} else {govTrialBackoff=1;lastGovTrialBackoff=1;govTrialHold=3600f;govDwell=0;govDir=0;} govTrialTier=-1; /*round32 hold step-up 60s after trial-keep*/ } }
        if(govTrialHold>0)govTrialHold-=dtCap*(light?4f:1f); /*round45 improved scene waited 66s*/ boolean trialZone=govTrialHold<=0&&!heavy&& /*round43 hold blocked step-up only, MQ re-trialled to LQ 10s after keep, pop cycle*/(!light||govTier==2||govPartialTrial)&&govTier>0 /*round53 partial MQ light: LQ never trialled, pop cycle*/ /*round36 HQ trial in dead zone; MQ keeps !light so trial/light dwells do not race*/&&!lowQ&&!thermalMq&&govCooldown<=0&&govTrialProbe<=0&&govProbe<=0&& /*round31 trial ignored cooldown quiet period*/capEmaMs>15f&&capEmaMs<=50f&&pickupEmaMs>6f&&entryEmaMs>0.9f*capEmaMs; /*round49 120->60 halving invisible to trial (cap16.7 pickup8.3)*/ /*round36 trial pickup>8 not >0.4cap (dead zone)*/ /*round30 2:1 lock pickup=0.5cap missed 0.6 heavy clause: HQ held halving fps; native-30 indistinguishable, so trial+revert not threshold*/
        if(govPartialTrial&&govTrialHold<=0&&!trialZone){ if(capEmaMs<=15f||capEmaMs>50f||pickupEmaMs<=6f||entryEmaMs<=0.9f*capEmaMs){ if((govPartialAge+=dtCap)>=600f){govPartialTrial=false;govPartialAge=0f;android.util.Log.i("aigfx","governor partial-trial expired, light step-up re-enabled");} } else govPartialAge=Math.max(0f,govPartialAge-dtCap); } /*round54 scene lightened: neither trial nor step-up ran, MQ stuck indefinitely*/
        if(trialZone){ if((govTrialDwell+=dtCap)>=(pickupEmaMs>0.45f*capEmaMs?180:600)*govTrialBackoff) /*round49 60->30 waited 10s trial +5s verdict*/{govPartialTrial=false;govTrialBaseCap=capEmaMs;govTrialBaseEntry=entryEmaMs;govTrialBasePickup=pickupEmaMs;govTier--;govTrialTier=govTier;govTrialProbe=300;govTrialDwell=0;govDwell=0;govDir=0;govCooldown=90;lastGovTier=govTier;lastGovMs=System.currentTimeMillis();android.util.Log.i("aigfx","governor trial tier "+govTier+" cap="+capEmaMs+" pickup="+pickupEmaMs);} }
        else govTrialDwell=Math.max(0f,govTrialDwell-dtCap); /*round34 one non-qualifying frame hard-reset trial dwell, borderline walking starved it forever*/
        if(heavy&&govTier>0&&!lowQ){ if(govDir!=1){govDwell=govDir==-1?Math.min(govDwell/(360f*Math.min(govBackoff,4f)),0.5f)*45f:0f;govDir=1;} /*round48 zero-hysteresis flip hard-reset dwell: EMA hovering 11ms trapped tier indefinitely*/ if((govDwell+=dtCap)>=(drawEmaMs>14f||(pickupEmaMs>20f&&capEmaMs>33f)?15:45)){govPartialTrial=false; if(thermalMq){thermalRetestDwell=0; /*round53*/ if(!thermalHeavyLq){thermalHeavyLq=true;thermalHeavySets++;}}else govTier--; /*round50 flag had no exit while MODERATE persisted: one heavy street = LQ rest of session*/ /*round49 thermal heavy destroyed remembered tier: ~14s recovery trap after cooling*/ /*round46 thermal MQ phantom 2->1 shed nothing, delayed LQ 1.5s, backoff 4x, exit trapped MQ*/govProbe=0;govProbeTier=-1;govDwell=0;govDir=0;govCooldown=90;govBackoff=Math.min(4,govBackoff*2);lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis(); /*round23 severe-heavy fast shed (was ~1.7s to LQ), cooldown 180->90 recovery*/ /*borderline 120fps: step-down/up cycle popped quality ~every 10s; each step-down doubles next light dwell*/
            android.util.Log.i("aigfx","governor tier "+govTier+" draw="+drawEmaMs+" cap="+capEmaMs+" pickup="+pickupEmaMs);} }
        else if(light&&thermalMq&&thermalHeavyLq&&!lowQ){ if((thermalRetestDwell+=dtCap)>=600f*Math.min(4,1<<Math.max(0,Math.min(2,thermalHeavySets-1)))){thermalHeavyLq=false;thermalRetestDwell=0;govTier=Math.max(govTier,1); /*round55 retest clear left govTier0: another 6s LQ in light scene, 16s total*/android.util.Log.i("aigfx","governor thermal MQ retest sets="+thermalHeavySets);} } /*round50 10s light retests MQ under MODERATE, re-set backoff x2 cap4; cooldown pinned 180 under thermalMq so dedicated dwell*/
        else if(light&&govTier<2&&!lowQ&&(!thermalMq||govTier==0)&&govTrialHold<=0&&!govPartialTrial){ /*round53*/ /*round50 govTier0 under MQ cap had no path back to MQ*/ /*round32 dwell must not accumulate during trial hold*/ /*round24 dwell truly accumulates during cooldown/probe (short-circuit kept it 0; recovery 18.5s->12s)*/ if(govDir!=-1){govDwell=govDir==1?Math.min(govDwell/45f,0.5f)*360f*Math.min(govBackoff,4f):0f;govDir=-1;} /*round48 flip preserves half the dwell fraction, neither instant step nor starvation*/ govDwell+=dtCap; if((govCooldown<=0||(thermalMq&&govTier==0))&&govProbe<=0&&govDwell>= /*round50 cooldown pinned >=180 under thermalMq blocked 0->1 forever*/(capEmaMs>=46f?720:360)*Math.min(govBackoff,4f) /*round31 backoff cap2 cycled HQ/MQ every ~13-18s borderline*/ /*round30 backoff capped 1.33: borderline scene cycled step-up/revert ~9s judder*/){govBaseCap=capEmaMs;govBaseEntry=entryEmaMs;govBasePickup=pickupEmaMs;govTier++;govProbe=300;govProbeDwell=0;govProbeTier=govTier;govDwell=0;govDir=0;govCooldown=90;lastGovTier=govTier; /*round32 HQ-arrival reset defeated backoff cap, 12.75s cycle*/lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis();
            android.util.Log.i("aigfx","governor tier "+govTier+" draw="+drawEmaMs+" cap="+capEmaMs+" pickup="+pickupEmaMs);} }
        else {govDwell=Math.max(0f,govDwell-dtCap);if(govDwell<=0f)govDir=0;thermalRetestDwell=Math.max(0f,thermalRetestDwell-dtCap); /*round53*/} /*round34 dead-band/one-frame reset starved light recovery, MQ/LQ stuck*/ }
    // Tiny luminance probe: render enhanced FBO[0] into 64x36, read it
    // back on the NEXT drawn frame. Reports mean luminance, bright
    // fraction + non-black bounds so the service can fail open on
    // black/secure capture (DRM games deliver black frames forever: a
    // dark sheet over a working game) and on split-screen misalignment
    // (content bounds offset from the centred letterbox the fullscreen
    // overlay assumes). 64x36 kept: the stall was never the 9KB, it is
    // glReadPixels draining the pipeline -- issued right after the
    // full-res pass 1 it blocked the GL thread until pass 1 (and the
    // probe draw sampling it) finished on the GPU, delaying pass 2/3
    // submission past vsync: a periodic one-frame judder, worst at
    // 120fps where it also ran 2.7x/s. Shrinking the probe would not
    // shorten that wait and would coarsen the bounds (1/36 row steps
    // already) the misalignment gate compares at 0.03/0.06. GLES2 has
    // no PBO/fence readback, so defer instead: by the next frame the
    // probe draw (queued before that frame's pass 2/3) is done in any
    // frame the GPU kept up with, and readPixels is a 9KB copy. If the
    // GPU is already >1 frame behind it still waits, but only for
    // work from a frame ago, on a frame that was late anyway. Sample
    // age at report is one frame (8-33ms), immaterial to a consumer
    // needing 3 consecutive samples. Cadence is by time at the call
    // site (750ms = the old 45 frames at 60fps), not by frame count:
    // 45 frames was 1.5s at 30fps (black/misalign took ~4.5s to trip)
    // and 0.375s at 120fps (2.7 stalls/s for no faster decision the
    // consumer was tuned for).
    boolean renderProbe(FloatBuffer buf,long nowNs,boolean direct){
        if(probeL==null||(!direct&&(progCopy==0||fboTex[0]==0))||probePending)return false; /*round54 forced probe consumed when retry not due, alpha restored unprobed*/ // direct mode probes via pass-1 prog below: black/secure capture must fail open there too
        if(probeTex<0){ if(probeFails>=3){forceProbe=false;return false;} if(System.currentTimeMillis()<probeRetryMs)return false; probeTex=0;probeFbo=0; } /*round55 dead probe retained forceProbe forever*/ /*one transient failure permanently disabled black/misalign fail-open; bounded retry 30s x3, then probeFailed status*/
        probeThisFrame=true; // creation frame too: gen+alloc+check is the hitchiest probe frame
        if(probeFbo==0){
            int[] f=new int[1],t=new int[1];
            GLES20.glGenFramebuffers(1,f,0);GLES20.glGenTextures(1,t,0);
            if(f[0]==0||t[0]==0){ // delete the half that succeeded: it was leaked, unrecoverable
                if(f[0]!=0)GLES20.glDeleteFramebuffers(1,f,0);
                if(t[0]!=0)GLES20.glDeleteTextures(1,t,0);
                probeTex=-1;probeFails++;probeRetryMs=System.currentTimeMillis()+30000;probeFailed=probeFails>=3;return false;}
            probeFbo=f[0];probeTex=t[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,probeTex);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D,0,GLES20.GL_RGBA,64,36,0,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,null);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,probeFbo);
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER,GLES20.GL_COLOR_ATTACHMENT0,GLES20.GL_TEXTURE_2D,probeTex,0);
            if(GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER)!=GLES20.GL_FRAMEBUFFER_COMPLETE){
                GLES20.glDeleteFramebuffers(1,new int[]{probeFbo},0);
                GLES20.glDeleteTextures(1,new int[]{probeTex},0);
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0); // deleting the bound FBO already resets it; be explicit, pass 2 rebinds anyway
                probeFbo=0;probeTex=-1;probeFails++;probeRetryMs=System.currentTimeMillis()+30000;probeFailed=probeFails>=3;return false;} }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,probeFbo);
        GLES20.glViewport(0,0,64,36);
        if(direct){ // pass-1 uniforms/textures still bound from the screen draw; uRes stays w,h (texel offsets approximate at probe size, luminance/bounds unaffected)
            GLES20.glUseProgram(prog); bindQuad(prog,buf);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        } else {
        GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[0]);
        GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),64,36);
        GLES20.glUniform1f(U(progCopy,"uCas"),0f);GLES20.glUniform1f(U(progCopy,"uTexel"),1f);GLES20.glUniform1f(U(progCopy,"uAlphaComp"),1f);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4); }
        probePending=true;probeSampleGen=probeGen;probeRenderNs=nowNs; /*round49 render success reset fails: read-format failure never reached probeFailed*/
        // Static last frame: WHEN_DIRTY means no next draw to read the
        // probe back, sample aged past the 2s discard and black/
        // misalign fail-open never tripped. Delayed poke only fires
        // if still pending (continuous frames clear it first).
        try{final long pf=lastFrameMs;postDelayed(()->{if(probePending)poke();},80);postDelayed(()->{if(lastFrameMs==pf)poke();},820);}catch(Throwable ignored){} /*round41 unconditional probe poke stole vsync slot during motion*/ /*round17 static black/misalign: next probe needed a draw, none came for ~10s; cheap mode2 poke*/
        // Defined exit state (FBO 0, full viewport, unit 0 active);
        // pass 2 below rebinds FBO/viewport/program/units regardless,
        // and pass 3 rewrites every progCopy uniform the probe set.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
        GLES20.glViewport(0,0,w,h); return true; }
    // Read back the probe rendered last drawn frame and report it.
    // Called before pass 1/same-mode display, i.e. before any of this
    // frame's GPU work is submitted, so the read cannot wait on it.
    void readProbe(long nowNs){
        boolean disc=discardProbe; discardProbe=false; /*round44 pre-transition sample must not clear fresh-probe state*/
        if(!probePending)return;
        probePending=false;
        if(disc)return;
        if(probeFbo==0||probeTex<=0)return; // recreate clears pending; belt only
        if(nowNs-probeRenderNs>2_000_000_000L)return; // draws stopped (pause/static): a seconds-old sample must not count toward black/misalign
        probeThisFrame=true;
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,probeFbo);
        // Drain stale errors so the check below indicts only this read:
        // an unsupported read format leaves probeBuf untouched (zeros
        // first time, stale frame after), which read as a black capture
        // and hid a working overlay with no way to recover.
        for(int i=0;i<16&&GLES20.glGetError()!=GLES20.GL_NO_ERROR;i++);
        if(probeBuf==null)probeBuf=ByteBuffer.allocateDirect(64*36*4);
        probeBuf.position(0);
        GLES20.glReadPixels(0,0,64,36,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,probeBuf);
        int err=GLES20.glGetError();
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0); // viewport/program/units untouched here; next pass rebinds all
        if(err!=GLES20.GL_NO_ERROR){
            android.util.Log.e("aigfx","probe readPixels error "+err+", probe disabled");
            GLES20.glDeleteFramebuffers(1,new int[]{probeFbo},0);
            GLES20.glDeleteTextures(1,new int[]{probeTex},0);
            probeFbo=0;probeTex=-1;probeFails++;probeRetryMs=System.currentTimeMillis()+30000;probeFailed=probeFails>=3;return; }
        probeFails=0;probeFailed=false; /*round49 only successful readback proves probe*/
        float sum=0,bright=0,dark=0; float[] row=probeRow,col=probeCol;
        java.util.Arrays.fill(row,0f);java.util.Arrays.fill(col,0f);
        for(int y=0;y<36;y++)for(int x=0;x<64;x++){
            int i=(y*64+x)*4;
            float lum=(0.299f*(probeBuf.get(i)&0xff)+0.587f*(probeBuf.get(i+1)&0xff)
                +0.114f*(probeBuf.get(i+2)&0xff))/255f;
            sum+=lum; if(lum>0.08f)bright++; if(lum<0.01f)dark++; row[y]+=lum/64f; col[x]+=lum/36f; }
        int b=0,t=35,l=0,r=63;
        while(b<35&&row[b]<0.02f)b++; while(t>0&&row[t]<0.02f)t--;
        while(l<63&&col[l]<0.02f)l++; while(r>0&&col[r]<0.02f)r--;
        // outside-bounds darkness: letterbox/split bars are ~0, a dark
        // scene is not; service requires this before trusting bounds
        float outSum=0; int outN=0;
        for(int y=0;y<36;y++)if(y<b||y>t){outSum+=row[y];outN++;}
        for(int x=0;x<64;x++)if(x<l||x>r){outSum+=col[x];outN++;}
        // bright fraction, not max: captured AI bubble alone would defeat a max gate
        float[] s={sum/(64f*36f),bright/(64f*36f),l/64f,b/36f,(r+1)/64f,(t+1)/36f,
            outN==0?1f:outSum/outN,dark/(64f*36f),probeSampleGen}; /*round45*/ // s[7]=near-black fraction: bubble in whole-screen capture defeats mean/bright gates
        Consumer<float[]> pl=probeL;
        if(pl!=null)try{pl.accept(s);}catch(Throwable ignored){} }
    void drawFrame(GL10 gl){
        SurfaceTexture curSt=st; // snapshot: detach/recreate swap it off-thread
        if(curSt==null||w<=0||h<=0){clearTransparent();return;} // prog==0 handled below, after the frame latch, so program retry can run
        boolean newFrame=false; long tsDeltaNs=0;
        // consume the flag BEFORE updateTexImage: clearing it after could
        // erase a newer frame notification and freeze on a stale image.
        // frameSt check: a notification from the previous producer must not
        // latch this texture before its own first frame (black history).
        if(frame){frame=false;
            long faNs=frameAvailNs; frameAvailNs=0;
            lastPickupMs=faNs==0?0f:Math.max(0f,Math.min(250f,(System.nanoTime()-faNs)/1e6f));
            if(frameSt==curSt){
                try{curSt.updateTexImage();hasFrame=true;newFrame=true;latchFails=0;
                    long ts=curSt.getTimestamp();
                    if(ts>0&&lastTs>0&&ts>lastTs){tsDeltaNs=ts-lastTs;tsStuck=false;sameTsCount=0;} // clock recovered: duplicates are duplicates again, else a frozen repeat reads as live forever // producer frame interval, steadier than draw arrival (overlay vsync phase jittered dtCap -> blend strength pulsed)
                    // duplicate notification: same image, not a new capture
                    // frame -- unless timestamps are stuck (producer epoch
                    // bug): then every frame read as duplicate, lastFrameMs
                    // never stamped and the watchdog killed a live session.
                    if(ts!=0&&ts==lastTs&&!tsStuck){
                        // Producer delivering NEW images with a stuck nonzero
                        // timestamp: the old 1s rescue gave freeze/jump cycles.
                        // Several identical stamps in a row = broken clock;
                        // switch this surface to arrival-time mode for good.
                        if(++sameTsCount>=8)tsStuck=true;
                        else if(!(lastFrameMs!=0&&System.currentTimeMillis()-lastFrameMs>1000))newFrame=false; }
                    else sameTsCount=0;
                    if(ts!=0)lastTs=ts;}
                catch(RuntimeException e){android.util.Log.e("aigfx","updateTexImage",e);if(++latchFails>=240){latchFails=0;Runnable sf=surfaceFail;if(sf!=null)try{sf.run();}catch(Throwable ignored){}} /*round50 post-first-frame latch failure never counted: redraws kept heartbeat fresh, alpha0 zombie forever; consecutive count resets on latch*/ if(!hasFrame){clearTransparent();return;} /*transient latch fail: keep last latched texture on static scene*/}}}
        if(!hasFrame){clearTransparent();return;} // never draw/poison history with the empty texture
        // Invisible overlay (black/misaligned/compare/thermal-off):
        // full 3 passes at capture rate was pure heat. Latch frames and
        // stamp freshness; render only probe-due frames (recovery
        // detection) and the following readback frame.
        if(renderHidden&&!probePending&&!(forceProbe&&!probeFailed&&!(probeTex<0&&System.currentTimeMillis()<probeRetryMs))&&(!probeWhileHidden /*round55 forceProbe+dead probe bypassed hidden idle: full 3 passes/frame at alpha0 forever*/
                ||System.nanoTime()-lastProbeNs<750_000_000L)){ /*round47 forced recovery probe discarded on static scene, alpha0 ~10s*/
            // compare/thermal hidden needs no probe (toggle/listener
            // restores) and no per-frame full-res clear+swap: clear the
            // swapchain buffers once, then idle -- thermal CRITICAL is
            // exactly when this must not burn GPU.
            if(newFrame){lastFrameMs=System.currentTimeMillis(); if(!hiddenAliveNotified){hiddenAliveNotified=true; if(fpsL!=null)try{fpsL.accept(-1);}catch(Throwable ignored){}}} /*round20 P0: hidden-alive consumed notifiedFirst/firstDrawn, so static return never sent f=0 and alpha stayed 0.10 until stop; own flag keeps first full draw signal*/
            snapControls=true;sCas=sSpark=sSharpF=sAlphaComp=-1f; if(hiddenSinceNs==0)hiddenSinceNs=System.nanoTime(); else if(!govHiddenCleared&&System.nanoTime()-hiddenSinceNs>30_000_000_000L){govHiddenCleared=true;govTrialHold=0;govBackoff=1;govCooldown=0;lastGovBackoff=1;} /*round42 trial hold/backoff survived long hidden, HQ delayed ~66s after cooling*/ /*round41 hidden period froze smoothed thermal/controls: resume replayed transitions, LQ held ~2s after cooling / HQ wet taps after heating*/ if(hiddenClears<3){hiddenClears++;clearTransparent();}
            return; }
        if(!renderHidden){hiddenClears=0;hiddenSinceNs=0;govHiddenCleared=false;}
        try{curSt.getTransformMatrix(mtx);}
        catch(RuntimeException e){android.util.Log.e("aigfx","transform",e);
            // transient failure on a static scene blanked the overlay
            // until the game moved: reuse last good transform instead
            if(hasPrevMtx)System.arraycopy(prevMtx,0,mtx,0,16);
            else{hasFrame=false;clearTransparent();return;}}
        // NaN in the transform makes the sampled colour itself NaN, which
        // defeats the shader NaN rescue (mix toward c, also NaN) and
        // poisons history. Treat as no frame.
        for(int i=0;i<16;i++)if(!Float.isFinite(mtx[i])){
            if(hasPrevMtx){System.arraycopy(prevMtx,0,mtx,0,16);break;}
            hasFrame=false;hasPrev=false;clearTransparent();return;}
        long nowNs=System.nanoTime();
        dt60=lastDrawNs==0?1f:Math.max(0.25f,Math.min(3f,(nowNs-lastDrawNs)/16666667f));
        lastDrawNs=nowNs;
        if(newFrame){long capDeltaNs=(tsDeltaNs>=4_000_000L&&tsDeltaNs<=250_000_000L)?tsDeltaNs
                :(lastCaptureNs==0?0:nowNs-lastCaptureNs); // stuck/epoch timestamps fall back to draw interval
            // Cap 6 (100ms), not 3: below 20fps the old cap broke the
            // per-second retention maths -- at 10fps history retained
            // 0.55^3=17% instead of 0.55^6=3%, ghosting while running
            // exactly when a hot phone dropped frames. shaderTime and
            // HUD-age decay keep their own tighter caps in the shader.
            float rawDt=capDeltaNs==0?1f:Math.max(0.25f,Math.min(6f,capDeltaNs/16666667f)); boolean gap=(lastCaptureNs!=0&&nowNs-lastCaptureNs>250_000_000L)||tsDeltaNs>250_000_000L; if(gap){dtCap=1f;rawDtCap=1f;dtSmooth=1f;tempFarRing=false;} /*round48 far-ring survived gap while dtSmooth reset*/else{float dtA=1f-(float)Math.pow(0.75f,rawDt);if(dtCap>2f*rawDt)dtA=Math.max(dtA,0.5f);if(rawDt>dtCap)dtA=Math.max(dtA,0.55f); /*attack: EMA lag left rings 28% undersized + excess ghost entering heavy street; release slow*/ dtCap+=(rawDt-dtCap)*dtA;dtSmooth+=(rawDt-dtSmooth)*(1f-(float)Math.pow(0.88f,rawDt)) /*tau 33->~8 units: 60->30 ghost excess ~0.5-1s, alternating pulse still small*/;rawDtCap=rawDt;} // dtSmooth: slow EMA for search radius/shaderTime only; dtCap EMA oscillated 1.57<->1.76 on alternating 16/33ms, pulsing both ~12% frame to frame // EMA by elapsed time: alternating 16/33ms pulsed blend; per-frame alpha adapted 4x faster at 120fps than 30fps
            // Long capture gap (pause/hidden/hitch): history is a previous
            // scene; blending it ghosts one frame over the resumed game.
            // Dropping it costs one unblended (current) frame only.
            if(gap)hasPrev=false;
            lastCaptureNs=nowNs; ctrlDt=Math.min(rawDtCap,6f);} else ctrlDt=Math.min(dt60,2f);
        // Content transform jump (rotation / single-app resize / letterbox
        // change inside the same surface size): history no longer aligns
        // and the 6px block search cannot match it -> one smeared frame.
        // Small per-frame crop drift stays under the threshold.
        if(hasPrevMtx){for(int i=0;i<16;i++)if(Math.abs(mtx[i]-prevMtx[i])>0.02f){hasPrev=false;probePending=false;detailUploaded=false;depthUploaded=false;sFreshDetail=0f;sFreshDepth=0f;slotGen++;break;}}
        System.arraycopy(mtx,0,prevMtx,0,16);hasPrevMtx=true;
        // smoothed controls -> consistent strength frame to frame
        float tStrength=clampT(strength,0f,2f,sStrength),tRefl=clampT(refl,0f,2f,sRefl);
        float tChar=clampT(charE,0f,1f,sChar),tBuild=clampT(buildE,0f,1f,sBuild),tPlant=clampT(plantE,0f,1f,sPlant);
        float tStruct=clampT(structure,0f,2f,sStruct),tTone=clampT(tone,0f,2f,sTone);
        // LQ skips the denoise taps in the shader (uQuality 0). The
        // amount must fade to 0 BEFORE the branch drops them, else
        // base jumps denoised->raw in one frame on every governor/
        // thermal flip (pop + flicker exactly when hot). Fading the
        // target here keeps taps running ~0.5s into LQ (trivial heat)
        // and resumes them at a near-zero amount on exit. Tier from
        // the previous frame: a flip below starts the fade next frame.
        float tDenoise=(lowQ||govTier==0||thermalHeavyLq)?0.25f: /*round50 thermal-heavy LQ kept denoise 0.70, detail below governor LQ*/clampT(denoise,0f,1f,sDenoise) /*round32 LQ denoise 0 saved no fetches, Nyquist shimmer +53%*/,tThermal=clampT(thermalFactor,0f,1f,sThermal); // fade amount to 0 in LQ so shader branch drops denoise taps when hot (was comment-only, taps always ran)
        float tTemporal=clampT(temporal,0f,1f,sTemporal),tDepth=clampT(depthAmt,0f,1f,sDepth);
        float tAi=clampT(aiDetail,0f,1f,sAiDetail),tDepthModel=clampT(depthModelAmt,0f,1f,sDepthModel);
        int curPreset=Math.max(0,Math.min(PRESET.length-1,preset)); if(lastPreset!=-1&&curPreset!=lastPreset)wet=PRESET[curPreset][5]; /*round36 preset edge seeds wet in view too: service paths seed it, a bare preset switch ran Silver dry (reflection 50->5/255 sim)*/ lastPreset=curPreset; /*keep history across preset switch: params smoothed, diff gate blends; invalidating popped*/ float[] pp=PRESET[curPreset];
        float tWet=clampT(wet,0f,1f,sWet);
        // Overlay px per source texel. The holder is fixed at capture
        // size (CaptureService.resizeCapture) and the VirtualDisplay is
        // the same size, so one source texel IS one overlay px: the old
        // 1/captureScale double-counted the scale (blur radius 1.33
        // texels at 75%, denoise radius 5 texels + CAS 2.5px at 40%:
        // look changed with the capture slider, smearing while walking).
        // Only a full-display-size holder (fixed-size failed, or the
        // first frames before it applies) needs 1/captureScale. The
        // w>=0.98*dispW test also keeps single-app content (holder and
        // VD both at content size, w<dispW) at the correct 1.0, and a
        // scale-slider change no longer pulses the radius during the
        // resize debounce (w still scaled -> stays 1.0).
        float tTexel=actualCapW>0?Math.max(0.5f,Math.min(2.5f,(float)w/actualCapW)):((dispW>0&&w>=dispW*0.98f)?1f/clampT(captureScale,0.4f,1f,1f):1f); // actual VD width: slider value during the 250ms resize debounce pulsed radii >2x while capture was still full-size
        if(snapControls){snapControls=false; // first frame of this surface: start AT the targets, no ramp (see field)
            sStrength=tStrength;sRefl=tRefl;sChar=tChar;sBuild=tBuild;sPlant=tPlant;
            sStruct=tStruct;sTone=tTone;sDenoise=tDenoise;sThermal=tThermal;
            sTemporal=tTemporal;sDepth=tDepth;sAiDetail=tAi;sDepthModel=tDepthModel;
            sWet=tWet;sTexel=tTexel;thermalMq=tThermal<=0.80f;lowQ=tThermal<0.65f;if(!thermalMq){thermalHeavyLq=false;thermalRetestDwell=0;thermalHeavySets=0;} /*round53 cooled hidden flag survived*/if(lowQ){ /*match wantLow threshold: warm start popped HQ->LQ 0.25s in*/sDenoise=tDenoise=0.25f; /*round38 snap zero defeated LQ floor, max Nyquist +53 settling redraws hot*/}sSharp=pp[0];sSat=pp[1];sCon=pp[2];sBloom=pp[3];sPresetRefl=pp[4];}
        sStrength=lerp(sStrength,tStrength);sRefl=lerp(sRefl,tRefl);sChar=lerp(sChar,tChar);
        sBuild=lerp(sBuild,tBuild);sPlant=lerp(sPlant,tPlant);sStruct=lerp(sStruct,tStruct);
        sTone=lerp(sTone,tTone);sDenoise=lerpK(sDenoise,tDenoise,tDenoise<sDenoise?0.12f:0.08f); // round20 return 0.04 lagged CAS/sharpF/spark fades: ~1s Nyquist overshoot after LQ exit
        sThermal=lerpK(sThermal,tThermal,tThermal<sThermal?0.20f:0.05f); // fast attack down: 0.05 lerp + dwell took ~1.05s to shed taps after MODERATE; slow release avoids pop
        // Thermal CRITICAL+ maps tThermal to 0: snap, do not lerp. The
        // 0.05 lerp took ~75 frames to reach the exact-copy bypass while
        // the phone was already begging apps to stop adding heat.
        if(tThermal<=0.01f)sThermal=0f;
        sTemporal=lerp(sTemporal,tTemporal);sDepth=lerp(sDepth,tDepth);
        sAiDetail=lerp(sAiDetail,tAi);sDepthModel=lerp(sDepthModel,tDepthModel);
        sSharp=lerpK(sSharp,pp[0],0.08f);sSat=lerpK(sSat,pp[1],0.08f);sCon=lerpK(sCon,pp[2],0.08f);
        sBloom=lerpK(sBloom,pp[3],0.08f);sPresetRefl=lerpK(sPresetRefl,pp[4],0.08f);
        sWet=lerpK(sWet,tWet,0.08f); // slider owns wet; preset only seeds it (else Silver Palace wet could never be lowered)
        sTexel=lerp(sTexel,tTexel); // capture-scale change must not pop sharpen/denoise/CAS radius in one frame
        // AI freshness: smoothed (decay-then-jump pulsed detail every
        // slow inference cycle) and gated on a real upload (neutral
        // slot after recreate must not let it pre-ramp, see fields).
        // Updated here, not in pass 1, so settling below can keep
        // redrawing a static frame while freshness ramps/decays:
        // WHEN_DIRTY otherwise froze stale AI/fog at full amount on a
        // pause screen forever after a backend stall, and froze the
        // ramp half-way after the last upload.
        float tFreshDetail=detailUploaded?clampT(detailEngine.freshness(),0f,1f,0f):0f;
        float tFreshDepth=depthUploaded?clampT(depthEngine.freshness(),0f,1f,0f):0f;
        sFreshDetail=lerpK(sFreshDetail,tFreshDetail,0.2f);
        sFreshDepth=lerpK(sFreshDepth,tFreshDepth,0.2f);
        // Thermal governor must cut GPU work, not only strength (scaling
        // strength left every tap running, so the phone kept heating):
        // under moderate+ throttling shaders drop to fewer taps via
        // uQuality. Hysteresis so a flapping status cannot flicker quality.
        // Dwell: HQ/LQ results are not identical (tap sets differ), so a
        // thermal status flapping across the thresholds popped visibly
        // each flip. Require the crossing held ~2s of drawn frames.
        boolean wantLow=lowQ?sThermal<0.68f:sThermal<0.65f; /*exit at MODERATE 0.72: SEVERE once trapped LQ forever, wet -57% warm*/ // thermal 0.92/0.72/0.50: MODERATE (0.72) no longer forces LQ (effect collapsed to ~40% when warm); governor still steps down if overlay is heavy, SEVERE forces LQ
        if(wantLow!=lowQ){ if((lowQDwell+=ctrlDt)>=(wantLow?15:120)){lowQ=wantLow;lowQDwell=0; if(!lowQ){govCooldown=Math.min(govCooldown,90f);} /*round45 thermal exit trapped MQ*/} } // thermal exit lands MQ, HQ returns via light dwell (no LQ->HQ pop) // asymmetric, by time (dt60 units): enter LQ in ~0.25s (heat), return to HQ only after ~2s held (pop) at any display fps
        else lowQDwell=0;
        boolean wantMq=thermalMq?sThermal<0.84f:sThermal<0.78f; /*HQ<->MQ had no dwell/hysteresis: LIGHT/MODERATE flap flipped tap sets in one frame*/
        if(wantMq!=thermalMq){ if((thermalMqDwell+=ctrlDt)>=(wantMq?15:120)){thermalMq=wantMq;thermalMqDwell=0; if(!thermalMq){thermalHeavyLq=false;thermalRetestDwell=0;thermalHeavySets=0;govTier=Math.min(govTier,1); /*round55 thermal exit jumped MQ->HQ +21pct fetches while LIGHT-warm, heat cycle; HQ returns via light dwell+probe*/govCooldown=Math.min(govCooldown,90f);} /*round50*/ /*round49*/ /*round45*/} } else thermalMqDwell=0; /*MQ exit jumped straight HQ: govTier stepped up under thermal cap*/
        float quality=lowQ?0f:(thermalMq?(thermalHeavyLq?0f:Math.min(govTier,1)):govTier); if(dtSmooth>=3.35f)lowFpsCap=true;else if(dtSmooth<=3.0f)lowFpsCap=false; if(lowFpsCap)quality=Math.min(quality,1f); /*round56 no hysteresis: alternating 50/66ms flipped HQ/MQ+spark every frame, wet pump 21pct; exact3.5 asymptote never entered*/ /*round54 <=17fps temporal LQ but pass1 HQ wet 131->115 only; shed streak/spark to MQ, spark fade smooths*/ /*round49*/ /*MODERATE 0.72 shed no taps at HQ; cap MQ, SEVERE still LQ via lowQ*/ qualityTier=(int)quality; float tSharpF=quality<0.5f?0.50f:1f; /*LQ sharpF 0.38->0.50: hot effect no longer collapses, still well under HQ Nyquist*/ /*LQ Nyquist still >HQ at 0.68*/ if(sSharpF<0f)sSharpF=tSharpF;else sSharpF=lerpK(sSharpF,tSharpF,0.08f); /*sentinel snap: hot start/rotation ran full sharpen ~30 frames*/ /*LQ denoise/CAS off made Nyquist +31% vs HQ: sharpen must sag with them, smoothed*/
        // WHEN_DIRTY + static game frame: one poke moves smoothing only
        // ~10% toward target, then the transition freezes mid-way (A/B
        // toggle still looked enhanced on a pause screen, preset switch
        // barely applied). Keep redrawing the same captured frame until
        // the controls settle; vsync paces the loop, ~1s worst case.
        boolean controlSettling=off(sStrength,tStrength)||off(sRefl,tRefl)||off(sChar,tChar)
            ||off(sBuild,tBuild)||off(sPlant,tPlant)||off(sStruct,tStruct)||off(sTone,tTone)
            ||off(sDenoise,tDenoise) /*round32 LQ floor fade settles*/||off(sTemporal,tTemporal) // forced-zero LQ denoise must not redraw static frame on hot phone // sThermal excluded: slowest lerp, background-only, must not keep a hot phone redrawing a static frame
            ||(tThermal<sThermal-0.03f) /*round52 thermal shed excluded from settling: static scene stepped on 750ms probe pokes, MQ/LQ entry lagged ~6s; release still background-only, no hot static redraw on cooling*/||off(sDepth,tDepth)||off(sAiDetail,tAi)||off(sDepthModel,tDepthModel)
            ||off(sWet,tWet)||off(sTexel,tTexel)||off(sSharp,pp[0])||off(sSat,pp[1])||off(sCon,pp[2])
            ||off(sBloom,pp[3])||off(sPresetRefl,pp[4]);
        // freshness-only settling redraws only while AI could show:
        // amount zero / strength bypass means nothing on screen changes
        boolean freshSettling=sStrength*sThermal>=0.01f
            &&((sAiDetail>0.01f&&off(sFreshDetail,tFreshDetail))
            ||(sDepthModel>0.01f&&off(sFreshDepth,tFreshDepth)));
        boolean settling=controlSettling||freshSettling;
        if(!settling){ // snap the invisible tail so rest values are exact
            sStrength=tStrength;sRefl=tRefl;sChar=tChar;sBuild=tBuild;sPlant=tPlant;
            sStruct=tStruct;sTone=tTone;sDenoise=tDenoise; /*round32 snap to LQ floor*/ // LQ denoise fades on real frames; sThermal not snapped: no strength pop on a static frame
            sTemporal=tTemporal;sDepth=tDepth;sAiDetail=tAi;sDepthModel=tDepthModel;
            sWet=tWet;sTexel=tTexel;sSharp=pp[0];sSat=pp[1];sCon=pp[2];sBloom=pp[3];sPresetRefl=pp[4];
            sFreshDetail=tFreshDetail;sFreshDepth=tFreshDepth; if(Math.abs(sThermal-tThermal)<=0.003f)sThermal=tThermal; }
        // Program creation failure (transient driver/compile error) used
        // to be permanent for the surface: prog==0 = transparent overlay
        // forever, comp/copy==0 = direct mode with no temporal stability.
        // Retry the missing programs, capped so a genuinely unsupported
        // shader does not recompile-hitch every 2s all session.
        if((prog==0||progComp==0||progCopy==0||detailTex==0||depthTex==0)&&progAttempts<5&&++progRetry>=120){ // slot textures too: a failed slot gen was never retried while programs were fine
            progRetry=0;progAttempts++;uni.clear();att.clear();
            if(prog==0)prog=makeProg(VS,FS);
            if(progComp==0)progComp=makeProg(VS2,FSC);
            if(progCopy==0)progCopy=makeProg(VS2,FSK);
            if(detailTex==0){detailTex=makeSlotTex((byte)128);slotW[0]=0;slotH[0]=0;detailUploaded=false;sFreshDetail=0f;} // recreated 1x1 slot: stale slotW/H made same-size uploads glTexSubImage2D into 1x1 and fail forever
            if(depthTex==0){depthTex=makeSlotTex((byte)128);slotW[1]=0;slotH[1]=0;depthUploaded=false;sFreshDepth=0f;} }
        if(prog==0){clearTransparent();if(progAttempts<5)try{requestRender();}catch(Throwable ignored){}else if(!progFailNotified){progFailNotified=true;Runnable sf=surfaceFail;if(sf!=null)try{sf.run();}catch(Throwable ignored){}}return;} /*GL failure masqueraded as open-the-game for 135s*/ // static frame: without redraws the retry counter never advances and transparent is permanent
        FloatBuffer buf=quad();
        if(!fboOk&&progComp!=0&&progCopy!=0&&newFrame&&fboAttempts<4&&++fboRetry>=(120<<fboAttempts)){fboRetry=0;fboAttempts++;makeFbos();if(fboOk)fboAttempts=0;}
        boolean bypass=sThermal<=0.01f||sStrength*(0.65f+0.35f*sThermal)<0.04f; /*round48 gates disagreed: SEVERE strength5-8pct ran full wet pass1 but shed temporal/CAS*/ /*round42 near-off strength ran full temporal+CAS for <1/255*/
        // Bypass (A/B compare / severe thermal) draws pass 1 direct:
        // it is an exact copy, and running temporal+CAS copy passes
        // full-res on an already-throttling phone was pure heat.
        // hasPrev stays false either way, return frame unblended.
        boolean direct=!fboOk||progComp==0||progCopy==0||bypass;
        // Same-frame redraw modes, decided before pass 1: 1 = settling
        // preview (blended), 3 = exact commit of current c as history,
        // 2 = redisplay the exact blended history frame (settled
        // poke/duplicate). Displaying unblended c for every redraw
        // flickered against the blended frame; redisplaying history
        // after a static settling sequence would jump back to the old
        // controls, so the first settled redraw commits c as history.
        // Mode 2 skips pass 1 AND pass 2 entirely (CAS straight from
        // the history FBO): it used to run all three full-res passes
        // to show a frame that was already sitting in history -- pure
        // heat on every poke/duplicate notification.
        if(bypass)hasPrev=false; // bypass frame must not become history
        int sameMode=0; boolean commit=false;
        boolean fc=false;
        int fcg=forceCommitGen.get();fc=fcg!=forceCommitSeen&&!direct&&(lastFrameMs==0||System.currentTimeMillis()-lastFrameMs>250);forceCommitSeen=fcg; // exact commit only on static frame; during motion next capture frame blends it // generation, not boolean: an upload landing between read and clear was overwritten and its AI frame hidden on a static scene. Consumed even on a real frame, as before
        if(!direct&&!newFrame){
            if(fc&&!bypass){sameMode=3;commit=true;} // AI upload on static frame: show+commit it now (3 = exact commit, see FSC)
            else if(freshSettling&&!controlSettling&&!bypass){sameMode=3;commit=true;} // freshness ramp/fade alone: exact commit each redraw, else the settling preview blends toward history holding stale AI and the final commit pops
            else if(settling){sameMode=1;commitPending=true;if(!bypass)commit=true;} // swap preview into history each redraw: history converges to c, final exact commit has ~no pop (was sa*|c-hist| jump)
            else if(!bypass&&(commitPending||!hasPrev)){sameMode=3;commit=true;}
            else if(!bypass&&hasPrev)sameMode=2;
            else sameMode=1;
            if(bypass)commitPending=false; }
        readProbe(nowNs); // before any of this frame's GPU work: last frame's probe is already done, no pipeline drain in this frame's critical path. Runs on same-mode redraws too, so a static scene still reports the pending sample
        float tCas=quality<0.5f?(sStrength*sThermal>0.01f?0.004f:0f):Math.min((0.30f+0.12f*Math.max(0f,Math.min(1f,sStrength-1f)))*(0.65f+0.35f*sThermal) /*round41 CAS cap bound at defaults: no MODERATE sag, Nyquist share rose in MQ*/,sStrength*(0.65f+0.35f*sThermal)*0.34f)*Math.min(1f,sStruct) /*round17 CAS ignored structure slider*/ /*CAS cap 0.40->0.30 with pass1 rebalance*/ /*same thermal factor as pass1: MODERATE CAS sagged -28% vs pass1 -10%*/ /*cap total: strength 200% gave CAS Nyquist 2.25x flicker*/ /*CAS Nyquist gain 2.25x->1.35x; stacked pass1 total ~3.6x shimmered walking, slider saturated >=118%*/; // 0.004 sentinel: LQ dither-only (banding returned exactly when hot); strength0 stays exact 0 // strength slider to 200% bypassed the 0.65 cap (CAS 1.0 = 4.8x Nyquist flicker gain while running)
        if(sCas<0f)sCas=tCas;else sCas=lerpK(sCas,tCas,0.10f); /*round38 ctrlDt cap2 kept CAS taps 1.85s at 10fps, two-stage pop*/ // LQ: CAS taps off (heat), faded so tier flip does not pop sharpness
        if(sAlphaComp<0f)sAlphaComp=alphaCompTarget();else sAlphaComp=lerpK(sAlphaComp,alphaCompTarget(),alphaCompTarget()>sAlphaComp?0.25f:0.08f); /*round21 alpha raise overboosted delta several hundred ms at 0.08*/ /*device alpha-cap change stepped compensation +20% one frame*/ float tSpark=quality>1.5f?1f:quality>0.5f?0.4f:0f; /*round51 MQ/MODERATE removed wet signature entirely (streak/sparkle/mirror bands HQ-only); reduced set retained, governor can still shed to LQ*/ /*round36 MQ shed streak/mirror-bands/sparkle like LQ: MQ was 108 vs HQ 131 fetches, MODERATE nearly HQ cost; smear comp keeps uniform reflection, foreground -12pct sim*/ if(sSpark<0f)sSpark=tSpark;else sSpark=lerpK(sSpark,tSpark,tSpark<sSpark?0.16f:0.08f); /*round23 streak taps ran ~0.8s into LQ*/ // sparkle was gated on raw tier: glints vanished in one frame entering LQ (flip pop bundle)
        boolean fadeSettling=off(sCas,tCas)||off(sSpark,tSpark)||off(sSharpF,tSharpF)||off(sAlphaComp,alphaCompTarget()); // round20 tier/alpha fades froze mid-way on static scene, remainder popped on first movement
        if(sameMode==2&&(off(sSpark,tSpark)||off(sSharpF,tSharpF)||off(sAlphaComp,alphaCompTarget())||Math.abs(sThermal-tThermal)>0.03f)) /*round40 alphaComp fade invisible in mode2 history, popped on resume*/ /*round35 thermal fade progressed invisibly in mode2, popped on resume*/{sameMode=1;commitPending=true;commit=true;} /*round34 spark/sharp fades progressed invisibly in mode2 history redisplay (~61 CAS frames heat), then popped 4-14/255 on resume; CAS/alpha fades are visible in mode2*/
        if(sameMode==2){
            if(forceProbe){if(renderProbe(buf,nowNs,false)){forceProbe=false;lastProbeNs=nowNs;}}else if(lastProbeNs!=0&&nowNs-lastProbeNs>=750_000_000L){lastProbeNs=nowNs;renderProbe(buf,nowNs,false);} /*round43 forced recovery probe*/ /*settled static scene never probed: black/misalign sheet stayed*/
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
            GLES20.glViewport(0,0,w,h);
            GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[hist]);
            GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),w,h);
            GLES20.glUniform1f(U(progCopy,"uCas"),sCas);GLES20.glUniform1f(U(progCopy,"uTexel"),sTexel);GLES20.glUniform1f(U(progCopy,"uAlphaComp"),alphaComp());
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        } else {
        // pass 1: enhance into FBO[0] (or straight to screen if FBOs failed)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,direct?0:fbo[0]);
        GLES20.glViewport(0,0,w,h);
        GLES20.glUseProgram(prog); bindQuad(prog,buf);
        GLES20.glUniformMatrix4fv(U(prog,"uMtx"),1,false,mtx,0);
        GLES20.glUniform2f(U(prog,"uRes"),w,h);
        GLES20.glUniform2f(U(prog,"uDispRes"),dispW>0?dispW:w,dispH>0?dispH:h);
        GLES20.glUniform1f(U(prog,"uSharp"),sSharp*sSharpF);GLES20.glUniform1f(U(prog,"uSharpF"),sSharpF);GLES20.glUniform1f(U(prog,"uSat"),sSat);
        GLES20.glUniform1f(U(prog,"uCon"),sCon);GLES20.glUniform1f(U(prog,"uBloom"),sBloom);
        GLES20.glUniform1f(U(prog,"uPresetRefl"),sPresetRefl);
        GLES20.glUniform1f(U(prog,"uStrength"),sThermal<=0.01f?0f:sStrength*(0.65f+0.35f*sThermal)); /*round17 CRITICAL bypass drew 65% strength direct if alpha raced*/ /*thermal strength dilution softened: MODERATE 0.72->0.90 effective, SEVERE 0.50->0.83; tap shedding still protects heat*/GLES20.glUniform1f(U(prog,"uAlphaComp"),alphaComp());
        GLES20.glUniform1f(U(prog,"uRefl"),sRefl);
        GLES20.glUniform1f(U(prog,"uChar"),sChar);
        GLES20.glUniform1f(U(prog,"uBuild"),sBuild);
        GLES20.glUniform1f(U(prog,"uPlant"),sPlant);
        GLES20.glUniform1f(U(prog,"uStruct"),sStruct);
        GLES20.glUniform1f(U(prog,"uTone"),sTone);
        GLES20.glUniform1f(U(prog,"uDenoise"),sDenoise);
        // wrap at the common period of sin(1.5t)/sin(4.5t) (4.189s): the
        // old 100s wrap jumped phase visibly and mediump sin() degraded
        // long before that, so streaks/sparkles froze then popped. Any
        // uTime frequency change MUST keep this wrap a common period,
        // else the phase jumps at every wrap.
        // Frame-stepped by the capture interval (capped at 2/60s), not
        // wall clock: at 20fps the wall phase jumped per frame and
        // sparkle/streak flickered; after a pause it jumped arbitrarily.
        // Frozen on same-frame redraws (settling/pokes) as before.
        if(!timeInit){shaderTime=0f;timeInit=true;}
        else if(newFrame){shaderTime+=Math.min(dtSmooth,2f)/60f; // EMA interval: raw 16/33ms alternation juddered twinkle phase
            if(shaderTime>=4.1888f)shaderTime-=4.1888f;}
        GLES20.glUniform1f(U(prog,"uTime"),shaderTime);
        GLES20.glUniform1f(U(prog,"uWet"),sWet);GLES20.glUniform1f(U(prog,"uQuality"),quality);GLES20.glUniform1f(U(prog,"uTexel"),sTexel);GLES20.glUniform1f(U(prog,"uSpark"),sSpark);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES,tex);
        GLES20.glUniform1i(U(prog,"uTex"),0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE2);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,detailTex);
        GLES20.glUniform1i(U(prog,"uDetail"),2);
        // sFreshDetail/sFreshDepth updated before settling (above)
        GLES20.glUniform1f(U(prog,"uDetailAmt"),detailTex==0?0f:clampT(sAiDetail*sFreshDetail,0f,1f,0f) /*shader s01 applies thermal once*/);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE3);GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,depthTex);
        GLES20.glUniform1i(U(prog,"uDepthTex"),3);
        GLES20.glUniform1f(U(prog,"uDepthModel"),depthTex==0?0f:clampT(sDepthModel*sFreshDepth,0f,1f,0f) /*shader s01 applies thermal once*/);
        GLES20.glUniform1f(U(prog,"uDepth"),sDepth);GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        // Probe cadence by time, 750ms = old 45 frames at 60fps, at any
        // capture rate (was 1.5s at 30fps, 0.375s at 120fps). Timer
        // starts at the first new frame, so the first probe still lands
        // ~750ms in, not on a possibly-black loading first frame. Only
        // the 64x36 render is submitted here; readback is next frame.
        if(lastProbeNs==0&&!forceProbe){{lastProbeNs=nowNs; /*round48 forced recovery probe waited 800ms after surface creation, alpha0*/ /*round45 hidden first frame*/try{postDelayed(()->poke(),800);}catch(Throwable ignored){}}} /*static first frame: probe must still run*/
        else if(forceProbe){if(renderProbe(buf,nowNs,direct)){forceProbe=false;lastProbeNs=nowNs;}}else if(nowNs-lastProbeNs>=750_000_000L){lastProbeNs=nowNs;renderProbe(buf,nowNs,direct);} /*round43*/
        if(!direct){
            // pass 2: temporal blend enhance+history into FBO[out] (never sample the bound target)
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,fbo[out]);
            GLES20.glViewport(0,0,w,h);
            GLES20.glUseProgram(progComp); bindQuad(progComp,buf);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[0]);
            GLES20.glUniform1i(U(progComp,"uCur"),0);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[hist]);
            GLES20.glUniform1i(U(progComp,"uPrev"),1);
            // per-second blend retention, not per-frame
            // Retention exponent min(raw, EMA): raw alone pulsed blend
            // strength on alternating/jittered capture intervals
            // (16/33ms alternation: retention 0.55/0.30 frame to frame
            // = sharpness/noise flicker while walking at ~45fps;
            // +-20% timestamp jitter: 0.62/0.49). EMA alone stayed ~5
            // for frames after a hitch, collapsing retention into a
            // flicker burst. min() keeps the hitch frame itself at
            // ~0.05, restores 0.55 the next frame, and halves the
            // alternation swing (0.55/0.35); steady 30/120fps and the
            // diff gate are unchanged.
            float tEff=(float)Math.pow(Math.max(0f,Math.min(0.90f,sTemporal)),Math.min(4f,(dtSmooth<=2.5f?Math.min(dtSmooth,1.5f):1.5f+0.75f*(dtSmooth-2.5f))+0.5f*Math.max(0f,Math.min(rawDtCap,8f)-4f)) /*round32 retention discontinuity 5x at 15fps jitter*/ /*round24 blend collapsed 30/20fps by design, flicker 2.2x*/); /*alternating 16/33ms retention pulsed 0.55<->0.335; dtSmooth stable ~0.41, hitch raw>=4 keeps guard*/ // history retention: 30fps must retain LESS, 120fps more
            GLES20.glUniform1f(U(progComp,"uTemporal"),tEff);
            GLES20.glUniform1f(U(progComp,"uCap"),tEff); /*cap==retention: old max(0.65,..) never bound, slider 95-100% dead*/ // was fixed 0.65: temporal slider 65-100% was identical (dead range)
            GLES20.glUniform2f(U(progComp,"uRes"),w,h);GLES20.glUniform1f(U(progComp,"uTexel"),sTexel);GLES20.glUniform1f(U(progComp,"uSameFrame"),sameMode);
            // Search-radius scale (see FSC uSearch): overlay px per
            // nominal px, per axis. Ratio from the ACTUAL holder size,
            // not captureScale: whole-screen w=dispW*scale, single-app
            // w=content*scale upscaled to dispW by SurfaceFlinger, and
            // a not-yet-applied fixed size leaves w=dispW -- w/dispW is
            // the true overlay-per-display-px in all three. /0.75
            // anchors radii+penalty to the tuned 75%/60fps default.
            // dtCap EMA (not raw interval) so alternating 16/33ms does
            // not pulse the radius; clamped to the 30..120fps design
            // range: below 30fps blend retention is already <=0.30 and
            // falling (ghost protection wins, do not chase motion with
            // 30px+ taps), above 120fps rings go subpixel for nothing.
            float sdt=Math.max(0.5f,Math.min(2f,Math.max(dtSmooth,Math.min(dtCap,dtSmooth*1.5f) /*round36 60->30fps rings 30pct small ~3 frames, blend collapse*/))); /*max(dtCap,dtSmooth) pulsed radius +13% alternating intervals*/ // fast attack on fps drop (rings must grow with per-frame motion at once or blend collapses/flickers), slow EMA release on recovery
            float csx=dispW>0?Math.min(1f,(float)w/dispW):clampT(captureScale,0.4f,1f,0.75f);
            float csy=dispH>0?Math.min(1f,(float)h/dispH):clampT(captureScale,0.4f,1f,0.75f);
            GLES20.glUniform2f(U(progComp,"uSearch"),
                Math.max(0.05f,csx/0.75f*sdt),Math.max(0.05f,csy/0.75f*sdt));
            if(dtSmooth>2.5f)tempFarRing=true;else if(dtSmooth<2.05f)tempFarRing=false; /*round48 leave>30fps nominal: brief dip made steady30 history-dependent, retention 0.36->0.15 flicker*/ GLES20.glUniform1f(U(progComp,"uFarRing"),tempFarRing?1f:0f); GLES20.glUniform1f(U(progComp,"uDt60"),newFrame?Math.min(rawDtCap,6f):dt60); // same-frame redraws age HUD by real redraw interval, not stale capture interval // age rate per-second even below 30fps; decay capped in shader
            GLES20.glUniform1f(U(progComp,"uHasPrev"),hasPrev?1f:0f);
            if(dtSmooth>=3.5f)tempCap=0f;else if(dtSmooth>=2.7f&&tempCap>1f)tempCap=1f;else if(dtSmooth<=2.2f)tempCap=2f;else if(dtSmooth<=3.0f&&tempCap<1f)tempCap=1f; /*round40 11px ring shed at 29fps where motion largest*/ /*round28 fps-cap hysteresis, hovering 24/33fps flipped picks*/ GLES20.glUniform1f(U(progComp,"uQuality"),sTemporal<0.18f?0f:Math.min(quality,tempCap)); /*round55 temporal 8pct paid 42 fetches/px HQ for retention 0.08; LQ picks until slider meaningful*/ /*round24 temporal taps shed at low fps where blend weakest: -8..20 fetches/px heat*/GLES20.glUniform1f(U(progComp,"uWet"),sWet);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            // pass 3: copy blended frame to screen
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
            GLES20.glViewport(0,0,w,h);
            GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[out]);
            GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),w,h);
            GLES20.glUniform1f(U(progCopy,"uCas"),sCas);GLES20.glUniform1f(U(progCopy,"uTexel"),sTexel);GLES20.glUniform1f(U(progCopy,"uAlphaComp"),alphaComp());
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            if(newFrame){commitPending=false;
                if(!bypass){hasPrev=true; int tmp=hist;hist=out;out=tmp;} // only real capture frames become history
                else hasPrev=false; } // bypass frame written to out for display, never swapped into history
            else if(commit){hasPrev=true;if(sameMode!=1)commitPending=false; int tmp=hist;hist=out;out=tmp;} // preview swap must not clear commitPending: settled redraw then redisplayed history, exact commit never ran
        } else {hasPrev=false;commitPending=false;}
        } // sameMode!=2
        // FPS = new capture frames actually drawn; poke/settling redraws
        // of the same frame (~60/s while settling) must not inflate it.
        // lastFrameMs stamps here for the same reason (see
        // onFrameAvailable): drawn, not merely captured.
        if(newFrame){frames++;drewNewFrame=true;lastFrameMs=System.currentTimeMillis();}
        long now=System.currentTimeMillis();
        if(notifiedFirst&&lastT!=0&&now-lastT>2500){frames=newFrame?1:0;lastT=now;} // static gap: first resumed frame reported ~1fps and poisoned the AI bench minFps
        if(!notifiedFirst){
            // Notify on the FIRST drawn frame, not after a 1s fps window:
            // the service raises overlay alpha and cancels its no-frame
            // watchdog from this callback, and a static first frame (pause
            // screen) may produce no second draw to close the window, so
            // the watchdog killed a working session and alpha stayed 0.
            // firstDrawn (volatile) is set before reading fpsL so a
            // listener attaching concurrently is replayed by the setter.
            notifiedFirst=true;firstDrawn=true;frames=0;lastT=now;
            if(fpsL!=null)try{fpsL.accept(0);}catch(Throwable ignored){} // 0 = first-drawn sentinel, not FPS: service printed "AI 1" for ~1s at start/every recreate
        } else if(lastT==0)lastT=now;
        else if(now-lastT>=1000){
            // scale by the real window: a 1.9s window (hitch, static gap)
            // reporting its raw count overstated FPS almost 2x.
            // Reset the window even when frames==0 (static scene, poke
            // redraws only): the old frames>0 condition let the window
            // grow unbounded, so the first report after a long pause
            // was diluted to ~1 FPS no matter how fast frames resumed.
            if(frames>0){int fps=Math.max(1,Math.round(frames*1000f/(now-lastT)));
                if(fpsL!=null)try{fpsL.accept(fps);}catch(Throwable ignored){}}
            frames=0;lastT=now;}
        if(settling||fadeSettling||((progComp==0||progCopy==0)&&progAttempts<5)){ /*round41 settling redraws doubled GPU during motion + poisoned governor entry*/ if(lastFrameMs==0||now-lastFrameMs>50) /*round45 low-fps settling +50-100pct passes*/{if(now-lastSettleMs>=33){lastSettleMs=now;try{requestRender();}catch(Throwable ignored){}}else if(!settlePokePending){settlePokePending=true;final long pf2=lastFrameMs;try{postDelayed(()->{settlePokePending=false;if(lastFrameMs==pf2)poke();},34-(now-lastSettleMs));}catch(Throwable ignored){settlePokePending=false;}}} /*round44 static settling full passes at 120Hz, dt-lerp converges same wall time at 30Hz*/ else if(!settlePokePending){settlePokePending=true;final long pf=lastFrameMs;try{postDelayed(()->{settlePokePending=false;if(lastFrameMs==pf)poke();},Math.max(60L,Math.round(dtSmooth*33f))); /*round53 low-fps settling extra passes*/}catch(Throwable ignored){settlePokePending=false;}} /*round43 delayed settling poke ran full passes during motion +28pct GPU, controls already advance on new frames*/ } // slot textures excluded: a failed 1x1 AI slot (inert while models unbundled) kept full passes redrawing at vsync on a static game
    }
}
