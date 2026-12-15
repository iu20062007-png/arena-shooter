package com.iu20062007.aigfx;
import android.content.Context;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.view.Surface;
import java.nio.*;
import java.util.function.Consumer;
import javax.microedition.khronos.egl.EGLConfig;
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
        {1.85f,1.38f,1.20f,0.75f,0.65f,0f},{1.9f,1.38f,1.24f,1.15f,1.25f,1f}};
    volatile SurfaceTexture st; volatile SurfaceTexture frameSt; int tex, prog, progComp, progCopy;
    volatile boolean frame; boolean fboOk,lowQ,notifiedFirst; float lowQDwell; /*60fps-frame units (dt60)*/ volatile boolean hasFrame,hasPrev,firstDrawn; volatile Surface cachedSurface;
    // GL thread only. Smoothed controls start at constructor defaults, but
    // the service applies saved sliders/toggles/thermal AFTER construction
    // and before the first frame: without a snap the first ~0.5s visibly
    // ramped from 100% defaults to the saved values (and a hot phone got
    // full strength until sThermal caught up). Snap on the first drawn
    // frame of each surface; later changes still smooth as before.
    boolean snapControls=true;
    int[] fbo=new int[3]; int[] fboTex=new int[3]; int hist=1,out=2; // 0=enhance, hist=prev blended, out=new blended
    // volatile: written on main, read on GL thread (and vice versa for
    // firstDrawn). Without it the first-frame/surface-ready signals could
    // be lost to a stale read and the overlay never raised its alpha.
    volatile Consumer<Surface> ready; volatile Runnable surfaceFail; volatile Consumer<Integer> fpsL; long lastT; int frames; long lastDrawNs; float dt60=1f; float ctrlDt=1f; /*elapsed 60fps-units for control smoothing/dwell: capture interval on new frames (to 6 = 10fps), redraw interval capped 2 on same-frame*/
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
    static int lastGovTier=2; static int lastGovBackoff=1; static long lastGovMs; /* session restart in same hot/heavy game must not repeat HQ burst -> step-down pop */
    int govTier=lastGovTier; float govDwell,govCooldown; int govDir; int govBackoff=lastGovBackoff; float govBaseCap=-1f,govBaseEntry,govProbe; int govProbeTier=-1; float sCas=-1f,sSpark=-1f; /*+1 heavy dwell, -1 light: flip resets, else light dwell instantly satisfies heavy threshold*/ /*60fps-frame units (dtCap), not frame counts*/ float drawEmaMs,capEmaMs,entryEmaMs,pickupEmaMs,lastPickupMs; long lastEntryNs; volatile long frameAvailNs; boolean govInit,probeThisFrame;
    int probeFbo,probeTex; ByteBuffer probeBuf;
    // Deferred probe readback (GL thread): probePending = a 64x36 probe
    // was rendered into probeFbo and not yet read; read on the NEXT
    // drawn frame, before pass 1 (see renderProbe/readProbe).
    boolean probePending; long probeRenderNs,lastProbeNs;
    float[] probeRow=new float[36],probeCol=new float[64];
    ByteBuffer uploadBuf; // GL thread only, reused by uploadSlotTex
    volatile boolean renderHidden; volatile boolean probeWhileHidden; int hiddenClears; volatile long lastFrameMs; boolean commitPending; final java.util.concurrent.atomic.AtomicInteger forceCommitGen=new java.util.concurrent.atomic.AtomicInteger(); int forceCommitSeen; float shaderTime; float sFreshDetail,sFreshDepth; boolean timeInit; volatile float captureScale=1f; volatile int dispW,dispH,actualCapW; float dtSmooth=1f; long lastCaptureNs,lastTs; int sameTsCount; boolean tsStuck; float dtCap=1f; float rawDtCap=1f; /*raw interval for age/time and retention exponent min(raw,dtCap) (see pass 2); EMA dtCap also search/governor*/ int fboRetry,fboAttempts; int[] slotW=new int[2],slotH=new int[2]; volatile float thermalFactor=1f; volatile float aiDetail=0f, depthAmt=0f; int detailTex, depthTex; int lastPreset=-1;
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
      "uniform float uStruct;uniform float uTone;uniform float uDenoise;uniform float uTime;uniform float uWet;uniform float uQuality;uniform float uTexel;uniform float uSpark;uniform float uDepth;uniform sampler2D uDetail;uniform float uDetailAmt;uniform sampler2D uDepthTex;uniform float uDepthModel;"+
      // tap offset d is in screen-uv units, clamped to the screen first so
      // edge taps replicate the edge pixel instead of sampling outside the
      // SurfaceTexture crop (dark streaks along borders).
      "vec3 sampOff(vec2 d){vec2 ins=0.5/uRes;vec2 dd=clamp(vScr+d,ins,1.0-ins)-vScr;"+
      "return texture2D(uTex,vUv+vTexX*dd.x+vTexY*dd.y).rgb;}"+
      "vec3 sampSoft(vec2 d,float dy){vec2 hx=vec2(dy*0.5*uRes.y/max(uRes.x,1.0),0.0);vec2 hy=vec2(0.0,dy);return sampOff(d)*0.5+(sampOff(d-hy-hx)+sampOff(d-hy+hx)+sampOff(d+hy-hx)+sampOff(d+hy+hx))*0.125;}"+
      "float hudAt(vec2 q){float hp=min(min(q.x,1.0-q.x)*uRes.x,min(q.y,1.0-q.y)*uRes.y);return smoothstep(0.0,0.12*min(uRes.x,uRes.y),hp);}"+ // reflection SOURCE exclusion wider than destination hud band (0.035): bottom skill icons ~55px from edge sourced streaks up to ~0.11 into wet ground; 0.12*minRes ~146px covers the HUD strip, destination fade unchanged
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
      "vec3 softHi(vec3 s,float t){vec3 x=max(s-t,0.0);return x*x/(x+0.08);}"+"vec3 capVec(vec3 v,float cap){float m=max(v.r,max(v.g,v.b));return m>cap?v*(cap/m):v;}"+"vec3 softCap(vec3 v,float knee,float cap){float m=max(v.r,max(v.g,v.b));if(m<=knee)return v;float y=knee+(cap-knee)*(1.0-exp(-(m-knee)/(cap-knee)));return v*(y/m);}"+"float hashC(vec2 c){vec2 q=fract(c*vec2(0.1031,0.1030));q+=dot(q,q.yx+33.33);return fract((q.x+q.y)*q.x);}"+
      "void main(){vec2 px=1.0/uRes;vec2 spx=px*uTexel;vec2 dpx=1.0/max(uDispRes,vec2(1.0));vec3 c=sampOff(vec2(0.0));"+
      "float s01=clamp(uStrength,0.0,1.0);float g=clamp(uStrength,0.0,2.0);"+ // strength 0 must really bypass adds below
      // A/B compare / thermal-zero: exact copy, skip every mask/tonemap
      // ALU block too (taps were already gated, the maths was not --
      // full-res ALU heat for a frame that must look untouched). The
      // 0.01 crossing pop is <=1% of the enhance amount, invisible.
      "if(s01<=0.01){gl_FragColor=vec4(clamp(c,0.0,1.0),1.0);return;}"+
      "float hudPx=min(min(vScr.x,1.0-vScr.x)*uRes.x,min(vScr.y,1.0-vScr.y)*uRes.y);float hud=smoothstep(0.0,0.035*min(uRes.x,uRes.y),hudPx);"+ // isotropic overlay-px band, identical formula to temporal/CAS: the old uDispRes version matched only whole-screen; in single-app pillarbox it faded enhance over a narrower band than temporal/CAS suppressed, so the zones disagreed at the seam
      // ...and bypass their taps too: at s01~0 every blur/denoise/smear/
      // streak consumer is multiplied by ~0, so fetching them was pure heat
      "vec3 blur=c;if(s01>0.01)blur=(sampOff(vec2(spx.x,0.))+sampOff(vec2(-spx.x,0.))+sampOff(vec2(0.,spx.y))+sampOff(vec2(0.,-spx.y)))*0.25;"+
      // masks (skin/puddle/leaf/glass) read mc, not raw c: single-pixel
      // capture noise flipped mask factors frame to frame while walking,
      // which read as flicker on faces, foliage and wet ground.
      "vec3 mc=(c+blur)*0.5;"+
      "float sharp=uSharp;float sat=uSat;float con=uCon;float bloom=uBloom;float refl=uPresetRefl;float wet=uWet;"+
      // bilateral denoise (ray-reconstruction approximation); centre tap
      // included (weight 1) instead of continue: same result, safer GLSL ES 1.0
      // Cross taps only in BOTH qualities (5 taps): HQ corners made the
      // thermal quality flip pop on diagonal edges.
      "vec3 dn=vec3(0.0);float wsum=0.0;if(uDenoise>0.01&&s01>0.01){"+ // governor LQ (uQuality 0) skips denoise taps entirely: it is 4 of the ~74 HQ taps and the least visible at speed; MQ/HQ keep it so only the LQ flip changes it, under dwell+hysteresis
      "for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){"+
      "if(i!=0&&j!=0){}else{"+
      "vec3 s=(i==0&&j==0)?c:sampOff(vec2(float(i)*spx.x*2.0,float(j)*spx.y*2.0));"+
      "float w=exp(-dot(s-blur,s-blur)*28.0);dn+=s*w;wsum+=w;}}}else{dn=c;wsum=1.0;}dn/=wsum;"+ // weight vs blur, not centre: impulse-noise centre made all neighbour weights ~0, dn=c, speckle passed denoise then sharpening amplified it into per-pixel flicker
      "vec3 base=mix(c,dn,clamp(uDenoise,0.0,1.0)*0.65*s01);"+ // s01: true bypass at strength 0
      // cap sharpening products: slider extremes (strength/struct 200%) hit
      // 7.6x and the halo clamp turned that into clipped contour bands
      "vec3 col=base+(base-blur)*min(sharp*uStrength*uStruct,4.5)*mix(0.3,1.0,hud);"
      +"col=clamp(col,min(base,blur)-(0.06+0.05*clamp(uStruct*uStrength-1.0,0.0,2.0)/2.0),max(base,blur)+(0.06+0.05*clamp(uStruct*uStrength-1.0,0.0,2.0)/2.0));" // CAS halo guard: no ringing edges
      +"float lc=dot(base-blur,vec3(0.333));col+=lc*min(0.18*uStruct*uStrength,0.36)*mix(0.3,1.0,hud);col=clamp(col,min(base,blur)-0.08,max(base,blur)+0.08);"+ // lc edge lift was the one sharpen term not HUD-faded: HUD text edges got full lift while the main sharpen term above faded to 0.3 in the band
      "float cb=-0.1687*mc.r-0.3313*mc.g+0.5*mc.b+0.5;float cr=0.5*mc.r-0.4187*mc.g-0.0813*mc.b+0.5;"
      +"float skin=(1.0-smoothstep(0.0,0.055,abs(cb-0.42)))*(1.0-smoothstep(0.0,0.06,abs(cr-0.60)))*smoothstep(0.04,0.12,mc.r)*smoothstep(-0.03,0.03,mc.r-mc.g)*smoothstep(-0.03,0.03,mc.g-mc.b);"
      +"float lum=dot(col,vec3(0.299,0.587,0.114));"+
      "float satF=1.0+(sat-1.0)*clamp(uStrength*uTone,0.0,2.5);satF=mix(satF,1.0,skin*0.85*s01*uChar);satF=1.0+(satF-1.0)*mix(0.3,1.0,hud);col=mix(vec3(lum),col,satF);col=0.22+(col-0.22)*(1.0+(con-1.0)*clamp(uStrength*uTone,0.0,2.5)*mix(0.3,1.0,hud)); /*pivot at GT mid: 0.5 pivot crushed Silver shadows <0.069 to black before GT toe*/"+ // skin sat used to scale satF by 0.45 -> 0.55 absolute at Silver defaults: grey faces, below source saturation. Protect toward neutral 1.0. Sat/contrast also fade in the HUD band like every other add
      // fake reflection: smear bright areas from ABOVE on screen (+vScr.y)
      // smear/streak offsets are SCREEN pixels (px), not source texels
      // (spx): with spx the reflection length and streak wiggle grew up
      // to 2.5x when the capture-scale slider dropped to 40%, so the
      // same Silver Palace scene changed look with capture resolution.
      // Blur/denoise above keep spx=px*uTexel (radius in source texels;
      // uTexel=overlay px per source texel, smoothed in Java; holder is
      // fixed at capture size so it is 1.0 in normal operation).
      "float ground=smoothstep(0.38,0.92,1.0-vScr.y);"+ // was 0.45..0.95: mid-ground (feet/distant puddles, y~0.4) got ~0.15 factor, reflections only at the very bottom edge
      "float cLum=dot(mc,vec3(0.299,0.587,0.114));" // puddle mask must read the RAW frame: lum is post-sat/contrast col, so contrast alone could suppress puddles on the same wet ground
      // flatness from base-blur, not mc-blur=(c-blur)/2: raw centre
      // capture noise flipped the puddle factor frame to frame on
      // dark wet ground (reflection flicker while walking); the
      // bilateral base suppresses isolated noise but keeps real
      // texture edges (dn~c there), so segmentation is unchanged.
      // At denoise 0 base=c and this is the old mask, by user choice.
      +"float puddle=ground*(1.0-0.55*smoothstep(0.30,0.80,cLum))*(1.0-0.55*smoothstep(0.12,0.35,length(mc-vec3(cLum))))*(1.0-0.65*smoothstep(0.03,0.14,length(base-blur)))*(0.55+0.45*smoothstep(-0.04,0.03,mc.b-mc.r))*(1.0-0.85*skin);" // warm dry surfaces/dark clothing read as puddles; wet ground reflects cool sky. Mild floor keeps warm-lit puddles
      +"float pud=clamp(1.15*puddle,0.0,1.0);" // 1.6 saturated dry pale ground (concrete/snow/fog read as puddle, streaks+sparkle on dry)
      // Pure-black letterbox/cutscene bars read as perfect puddles
      // (dark+desaturated+flat), so smear/streak painted reflections
      // into the bar below the game and wet lift/fog/detail tinted it.
      // Near-black gate: bars are exactly 0, real wet ground is not.
      +"float notBar=smoothstep(0.001,0.008,cLum);"
      +"vec3 smear=vec3(0.0);if(refl>0.01&&uRefl>0.01&&s01>0.01&&ground>0.01&&hud>0.01&&cLum>0.001&&(pud>0.02||wet<=0.05)){if(uQuality>0.5) /*wet preset: 30 fetches over dry ground for <=1.5/255 sheen was ~13% HQ cost; dry-preset sheen path kept*/{for(int i=1;i<=6;i++) /*MQ uses HQ smear taps: collapsed pair taps gave 4x thin-reflection comb while walking*/{vec3 s=sampSoft(vec2(0.0,dpx.y*float(i)*7.0),dpx.y*3.5);"+
      "smear+=softHi(s,0.42)*1.18*hudAt(vScr+vec2(0.0,dpx.y*float(i)*7.0));}smear/=6.0;}else{for(int i=1;i<=3;i++){vec3 s=sampSoft(vec2(0.0,dpx.y*(float(i)*14.0-3.5)),dpx.y*7.0);"+
      "smear+=softHi(s,0.42)*1.18*hudAt(vScr+vec2(0.0,dpx.y*(float(i)*14.0-3.5)));}smear/=3.0;}}smear=capVec(smear,0.30);"+ // LQ smear taps sit at HQ pair midpoints with summed pair weights, else reflections popped when governor/thermal quality flipped
      "vec3 streak=vec3(0.0);if(wet>0.01&&uRefl>0.01&&s01>0.01&&pud>0.03&&hud>0.01&&(uQuality>0.5||uSpark>0.01) /*LQ sheds streak taps after uSpark fade: wet taps were biggest remaining hot-tier cost*/ /*pud floor made gate vacuous: 50 taps for <=0.003 add*/&&cLum>0.001){float wig=sin(uTime*1.5);if(uQuality>1.5){for(int i=1;i<=10;i++){float fi=float(i);"+
      "vec2 d=vec2(sin(fi*1.7)*wig*dpx.x*0.8,dpx.y*fi*9.0);"+ // 90px reach; wiggle phase from local puddle luminance only, NOT vScr and NOT pud (pud contains the screen-anchored ground mask + noisy flatness term, so its phase rotated/jittered as a puddle crossed the screen). Slow+sub-pixel: 1.5rad/s, 0.8px, else the whole reflection field swam sideways while walking/running
      "streak+=softHi(sampSoft(d,dpx.y*4.5),0.38)*1.14*(1.0-fi/12.0)*hudAt(vScr+d);}streak/=5.417;}else if(uQuality>0.5){for(int i=1;i<=7;i++){float fi=float(i);"+
      "vec2 d=vec2(sin((fi*1.4286-0.2143)*1.7)*wig*dpx.x*0.8,dpx.y*(fi*12.857-1.929));"+
      "streak+=softHi(sampSoft(d,dpx.y*6.43),0.38)*1.14*(1.454-fi*0.170)*hudAt(vScr+d);}streak/=5.417;}else{for(int i=1;i<=5;i++){float fi=float(i);"+
      "vec2 d=vec2(sin((fi*2.0-0.5)*1.7)*wig*dpx.x*0.8,dpx.y*(fi*18.0-4.5));"+ // LQ phase = HQ pair mean, not pair second: wiggle popped sideways on quality flip
      "streak+=softHi(sampSoft(d,dpx.y*9.0),0.38)*1.14*(2.0833-fi/3.0)*hudAt(vScr+d);}streak/=5.417;}}streak=capVec(streak,0.35);"+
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
      "float charZone=(1.0-smoothstep(0.10,0.22,abs(vScr.x-0.5)))*smoothstep(0.20,0.40,1.0-vScr.y)*(1.0-smoothstep(0.80,0.98,1.0-vScr.y));float smearFade=max(clamp((pud-0.02)/0.03,0.0,1.0),clamp((wet-0.05)/0.05,0.0,1.0));float streakFade=clamp((pud-0.03)/0.03,0.0,1.0);vec3 reflAdd=(smear*smearFade*refl*ground*0.45*mix(0.05,1.0,pud)*(1.0-0.85*charZone)+streak*streakFade*wet*pud*0.32*uSpark*(1.0-0.85*charZone))*(1.0-0.8*skin);col+=softCap(reflAdd*uRefl,0.14,0.22*clamp(uRefl,0.5,1.8))*hud*g*notBar;col+=softHi((base+mc)*0.5,0.72)*bloom*1.28*hud*g;"+ // bloom from denoised base, not raw c: per-pixel specular noise bloomed as flicker while running; smear was ground-only: full-strength wash over dry ground and character legs; puddle-weight it and keep it off skin
      // edge separation for buildings/characters; edge from
      // base-blur for the same reason: c-blur let per-pixel noise
      // lift flat sky/fog and gate sparkle on/off while running.
      "float edge=length(base-blur);vec3 colPre=col;col*=1.0+min(edge,0.5)*min(0.35*uBuild*uStrength*uStruct,0.7)*(1.0-skin)*mix(0.3,1.0,hud);col=clamp(col,colPre-0.02,colPre+0.08);"+ // no extra *s01: uStrength already gates, doubling made it quadratic. Lift clamped: this multiply ran AFTER the sharpen halo guard and could push edges 2x past neighbours (ringing/shimmer while moving)
      // semantic-ish masks: skin / foliage / glass relight (DLSS5 material approximation)
      "col+=skin*vec3(0.07,0.03,0.008)*uChar*g*mix(0.3,1.0,hud);"+ // mask adds were full-strength in the HUD band: green/blue/skin-tone HUD icons got leaf/glass/skin shifts
      "float mx=max(mc.r,max(mc.g,mc.b));float mn=min(mc.r,min(mc.g,mc.b));float satv=(mx-mn)/max(mx,0.001);"
      +"float leaf=smoothstep(0.02,0.14,mc.g-max(mc.r,mc.b))*smoothstep(0.12,0.35,satv);col+=leaf*vec3(-0.015,0.085,0.01)*uPlant*g*mix(0.3,1.0,hud);"+
      "float glass=smoothstep(0.05,0.2,mc.b-mc.r)*smoothstep(0.35,0.75,cLum)*(1.0-smoothstep(0.55,0.85,vScr.y)*(1.0-smoothstep(0.02,0.08,edge)));col+=glass*vec3(0.03,0.055,0.095)*uRefl*uBuild*g*mix(0.3,1.0,hud);"+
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
      "if(uSpark>0.01&&wet>0.01&&uRefl>0.01&&s01>0.01&&ground>0.03&&hud>0.01&&pud>0.03){vec2 p=mc.xy*12.0+mc.z*3.5+vec2(edge*7.0,-edge*5.0);vec2 cell=floor(p);vec2 f=p-cell;vec2 u=f*f*(3.0-2.0*f);"+
      "float h=mix(mix(hashC(cell),hashC(cell+vec2(1.0,0.0)),u.x),mix(hashC(cell+vec2(0.0,1.0)),hashC(cell+vec2(1.0,1.0)),u.x),u.y);"+
      "float tw=0.5+0.5*sin(uTime*4.5+h*6.283);tw*=tw;tw*=tw;tw=0.45+0.55*tw;float spark=smoothstep(0.72,0.95,h)*tw*max(smoothstep(0.015,0.10,edge),0.08*pud)*clamp((pud-0.03)/0.03,0.0,1.0);"+
      "col+=spark*hud*wet*ground*mix(0.05,1.0,pud)*smoothstep(0.05,0.3,lum)*vec3(0.5,0.6,0.75)*0.12*uSpark*min(uRefl,1.0)*s01;}"+ // lum gate was 0.25..0.7: dark wet puddles (lum~0.15) got NO glints, bright dry ground got them; flat allowance 0.25->0.08 pud (whole flat patch pulsed in unison ~3.2/255 at 0.72Hz) + pud>0.03 gate/fade (4 hashes+sin over ~55% of screen in LQ for <=0.0045 add at pud~0)
      "col+=wet*(1.0-lum)*vec3(0.012,0.02,0.035)*uTone*s01*mix(0.3,1.0,hud)*notBar;col=mix(col,col*vec3(0.96,1.0,1.08),wet*0.5*s01*mix(0.3,1.0,hud));"+ // wet blue tint was whole-screen incl HUD band; lift gated by notBar so black bars stay black
      "col=mix(col,col/(1.0+max(col-0.85,0.0)*0.6),s01*mix(0.3,1.0,hud));" // HUD band: full-strength highlight compression + GT dimmed white HUD text to ~0.86 even in the protected band // was ungated: strength 0 (A/B compare) still compressed highlights 1.0->0.92, so compare lied and toggling popped
      +"if(uTone*s01>0.01&&(any(lessThan(col,vec3(0.22)))||any(greaterThan(col,vec3(0.532)))))col=mix(col,gt(col), /*gt is identity in [0.22,0.532]: skip pow+exp there*/clamp(uTone,0.0,1.5)*0.45*s01*mix(0.3,1.0,hud));"+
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
      "bvec3 nn=notEqual(col,col);col=vec3(nn.r?c.r:col.r,nn.g?c.g:col.g,nn.b?c.b:col.b);gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}";
    static final String VS2="attribute vec4 aPos;attribute vec2 aUv;varying vec2 vUv;"+
      "void main(){gl_Position=aPos;vUv=aUv;}";
    // Temporal stability (TAA-like): blend with previous enhanced frame, adaptively.
    // Small change -> strong blend (no flicker); large change (fast run/turn) -> weak blend (no ghosting).
    // Previous colour is clamped near current (neighbourhood clamp) so trails cannot form.
    static final String FSC=PREC+"varying vec2 vUv;"+
      "uniform sampler2D uCur;uniform sampler2D uPrev;uniform float uTemporal;uniform float uHasPrev;uniform vec2 uRes;uniform float uDt60;uniform float uQuality;uniform float uWet;uniform float uTexel;uniform float uSameFrame;uniform float uCap;uniform vec2 uSearch;"+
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
      "vec2 op=off*uRes/uSearch;float d=dot(c-qq,c-qq)+0.000005*dot(op,op);return d<cur.w?vec4(qq,d):cur;}"+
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
      "if(uSameFrame>0.5){float ePx2=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float hs2=smoothstep(0.45,0.9,prev0.a)*(1.0-smoothstep(0.0,0.035*min(uRes.x,uRes.y),ePx2));float sa=min(uTemporal*exp(-length(c-p0)*9.0)*uHasPrev*(1.0-0.8*hs2)*(1.0-0.12*clamp(uWet,0.0,1.0)*smoothstep(0.38,0.92,1.0-vUv.y)),uCap);gl_FragColor=vec4(mix(c,p0,sa),prev0.a*uHasPrev);return;}"+ // preview blend mirrors real-frame HUD/wet cuts + cap: uncapped preview over-blended HUD-band pixels while dragging sliders, then the next real frame popped. Age dies with invalidated history (preset change), else HUD-static CAS suppression leaked into the new preset
      "if(uTemporal<0.01||uHasPrev<0.5){float d0=length(c-p0);"+
      "float age0=clamp(prev0.a+(d0<0.004?0.025*uDt60:-min(0.08,(d0-0.004)*8.0)*min(uDt60,2.0)),0.0,1.0)*uHasPrev;"+ // decay proportional to change, capped 0.08*uDt60/frame: 0.25 cap let one cooldown-digit change crash age and CAS weight pop 0.1->0.97 in two frames, then fade ~0.6s (HUD shimmer per change); moving world edges still lose static status in ~7 frames
      "gl_FragColor=vec4(c,age0);return;}"+
      "float dcEarly=length(c-p0);if(dcEarly<0.004){float ageE=clamp(prev0.a+0.025*uDt60,0.0,1.0)*uHasPrev;float ePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float hs=smoothstep(0.45,0.9,prev0.a)*(1.0-smoothstep(0.0,0.035*min(uRes.x,uRes.y),ePx));float aE=uTemporal*exp(-dcEarly*9.0)*uHasPrev*(1.0-0.8*hs)*(1.0-0.12*clamp(uWet,0.0,1.0)*smoothstep(0.38,0.92,1.0-vUv.y));aE=min(aE,uCap);gl_FragColor=vec4(mix(c,p0,aE),ageE);return;}"+"vec3 mu=c;vec3 mu2=c*c;"+
      "vec2 pxN=uTexel/uRes;for(int i=-1;i<=1;i++)for(int j=-1;j<=1;j++){if(i!=0||j!=0){vec3 s=texture2D(uCur,vUv+vec2(float(i),float(j))*pxN).rgb;mu+=s;mu2+=s*s;}}"+ // sigma taps at source-texel spacing: adjacent display px of an upscaled capture are bilinear-correlated and underestimate variance, over-tightening the clamp
      "mu/=9.0;vec3 sig=sqrt(max(mu2/9.0-mu*mu,0.0));"+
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
      +"best=pick(vec2(px.x,0.0),c,best);best=pick(vec2(-px.x,0.0),c,best);best=pick(vec2(0.0,px.y),c,best);best=pick(vec2(0.0,-px.y),c,best);}else{"+ // 1px ring instead of 8px-diag: slow walking 1-2px/frame had no MQ/LQ candidate, blend collapsed when governor stepped down; same taps
      // LQ nested subset of MQ/HQ radii (1/2.75/5.5/8 cardinal + 3.89
      // diag, 24 picks): governor flips only lose candidates, never
      // shift radii, so blend cannot pop while walking/running hot.
      "best=pick(vec2(px.x*2.75,0.0),c,best);best=pick(vec2(-px.x*2.75,0.0),c,best);best=pick(vec2(0.0,px.y*2.75),c,best);best=pick(vec2(0.0,-px.y*2.75),c,best);"+
      "vec2 dgL=px*3.89;best=pick(dgL,c,best);best=pick(-dgL,c,best);best=pick(vec2(dgL.x,-dgL.y),c,best);best=pick(vec2(-dgL.x,dgL.y),c,best);"
      +"best=pick(vec2(px.x*5.5,0.0),c,best);best=pick(vec2(-px.x*5.5,0.0),c,best);best=pick(vec2(0.0,px.y*5.5),c,best);best=pick(vec2(0.0,-px.y*5.5),c,best);"
      +"best=pick(vec2(px.x*8.0,0.0),c,best);best=pick(vec2(-px.x*8.0,0.0),c,best);best=pick(vec2(0.0,px.y*8.0),c,best);best=pick(vec2(0.0,-px.y*8.0),c,best);"
      +"vec2 dg8=px*5.66;best=pick(dg8,c,best);best=pick(-dg8,c,best);best=pick(vec2(dg8.x,-dg8.y),c,best);best=pick(vec2(-dg8.x,dg8.y),c,best);"
      +"best=pick(vec2(px.x,0.0),c,best);best=pick(vec2(-px.x,0.0),c,best);best=pick(vec2(0.0,px.y),c,best);best=pick(vec2(0.0,-px.y),c,best);}"+ // 1px ring instead of 8px-diag: slow walking 1-2px/frame had no MQ/LQ candidate, blend collapsed when governor stepped down; same taps
      "vec3 p=clamp(best.rgb,mu-1.25*sig-0.02,mu+1.25*sig+0.02);bvec3 np=notEqual(p,p);p=vec3(np.r?c.r:p.r,np.g?c.g:p.g,np.b?c.b:p.b);float diff=length(c-p);float page=prev0.a;"+
      "float edgePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float edgeF=1.0-smoothstep(0.0,0.035*min(uRes.x,uRes.y),edgePx);float hudStatic=smoothstep(0.45,0.9,page)*edgeF;"+
      "float gateDiff=max(diff,sqrt(max(best.w,0.0))*0.7);float a=uTemporal*exp(-gateDiff*9.0)*uHasPrev*(1.0-0.8*hudStatic)*(1.0-0.12*clamp(uWet,0.0,1.0)*smoothstep(0.38,0.92,1.0-vUv.y));a=min(a,uCap);"+ // retention decays with elapsed time (uCap=0.65^dtCap from Java: pow() here was per-pixel ALU for a uniform value). NOTE: no // comments inside shader strings: concatenated without newlines, one ate the rest of this shader and progComp never compiled (direct mode, no temporal/CAS). Wet blend cut was whole-screen (characters/buildings/sky lost stability in the rain preset), then 0.35 on the ground: that let streak/sparkle flicker through unsmoothed exactly where reflections are, while diff gate + neighbourhood clamp already bound ghosting. 0.12 keeps a little reflection responsiveness, restores most stability (a 0.36->0.48 at wet=1)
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
    static final String FSK=PREC+"varying vec2 vUv;uniform sampler2D uTex;uniform vec2 uRes;uniform float uCas;uniform float uTexel;"+
      "void main(){vec2 px=uTexel/uRes;vec4 e4=texture2D(uTex,vUv);vec3 e=e4.rgb;"+
      "float age=e4.a;float edgePx=min(min(vUv.x,1.0-vUv.x)*uRes.x,min(vUv.y,1.0-vUv.y)*uRes.y);float edgeF=1.0-smoothstep(0.0,0.035*min(uRes.x,uRes.y),edgePx);"+
      "float hudStatic=smoothstep(0.45,0.9,age)*edgeF;"+
      // CAS off (strength 0 / A/B): exact copy, skip neighbour taps and
      // the dither hash (computed-but-unused ALU on every bypass frame)
      "if(uCas<0.001){gl_FragColor=vec4(clamp(e,0.0,1.0),1.0);return;}float dh0=fract(52.9829189*fract(dot(gl_FragCoord.xy,vec2(0.06711056,0.00583715))));if(uCas<0.01){float el0=dot(e,vec3(0.333));gl_FragColor=vec4(clamp(e+(dh0-0.5)*(1.0/255.0)*(1.0-hudStatic)*smoothstep(0.0,0.08,el0)*(1.0-smoothstep(0.92,1.0,el0)),0.0,1.0),1.0);return;}"+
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
      "float cas=clamp(uCas,0.0,1.0);float w=(-0.125-0.075*cas)*cas;w*=1.0-0.9*hudStatic;"+
      "vec3 col=(b*w*amp+d*w*amp+f*w*amp+h*w*amp+e)/max(1.0+4.0*w*amp,0.18);"+
      "col=clamp(col,mn-0.03,mx+0.03);"+
      "float el=dot(e,vec3(0.333));col+=(dh-0.5)*(1.5/255.0)*min(1.0,cas*4.0)*(1.0-hudStatic)*smoothstep(0.0,0.08,el)*(1.0-smoothstep(0.92,1.0,el));gl_FragColor=vec4(clamp(col,0.0,1.0),1.0);}"; // dither faded near black/white: static screen grid speckled letterbox bars and shimmered over moving fog
    public EnhanceView(Context ctx,int preset){ super(ctx);
        this.preset=Math.max(0,Math.min(PRESET.length-1,preset)); if(lastGovMs>0&&System.currentTimeMillis()-lastGovMs>300000){govTier=2;govBackoff=1;lastGovTier=2;lastGovBackoff=1;} // remembered hot LQ had no expiry: cool phone hours later needed ~27s to reach HQ // stored clamped too: service compares view.preset against button indices
        float[] p=PRESET[this.preset];
        sSharp=p[0];sSat=p[1];sCon=p[2];sBloom=p[3];sPresetRefl=p[4];sWet=p[5];wet=p[5];
        // GLSurfaceView defaults the holder to RGB_565 (no alpha channel):
        // a transparent clear then still composites as opaque black, the
        // black square over the game. TRANSLUCENT holder + alpha-8 EGL
        // config gives a real RGBA surface so fail-open clears (below)
        // show the game through. Normal frames write alpha=1, unchanged.
        getHolder().setFormat(PixelFormat.TRANSLUCENT);
        setEGLContextClientVersion(2); setEGLConfigChooser(8,8,8,8,0,0); setPreserveEGLContextOnPause(true); setRenderer(this); setRenderMode(RENDERMODE_WHEN_DIRTY); }
    void setSurfaceReady(Consumer<Surface> r){ready=r;Surface s=cachedSurface;
        if(r!=null&&s!=null)try{r.accept(s);}catch(Throwable ignored){}}
    @Override protected void onDetachedFromWindow(){ super.onDetachedFromWindow();
        // overlay removed: stop AI threads and release the capture producer,
        // else SurfaceTexture keeps the VirtualDisplay feeding a dead view
        slotGen++; detailUploaded=false; depthUploaded=false; sFreshDetail=0f; sFreshDepth=0f; detailEngine.stop(); depthEngine.stop(); // stop, not reset: in-flight depth frame must not resurrect fog on reattach
        // null the fields BEFORE releasing: a frame callback racing the
        // release must see st==null and be rejected, not latch frame=true
        // for a dead producer
        SurfaceTexture oldSt=st; st=null; Surface oldSurface=cachedSurface; cachedSurface=null;
        hasFrame=false; frame=false; frameSt=null; hasPrev=false; firstDrawn=false;
        if(oldSt!=null){try{oldSt.setOnFrameAvailableListener(null);oldSt.release();}catch(Throwable ignored){}}
        if(oldSurface!=null){try{oldSurface.release();}catch(Throwable ignored){}} }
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
        slotGen++; probeFbo=0;probeTex=0;probePending=false;lastProbeNs=0;govDwell=0;hiddenClears=0; // pending probe dies with its FBO: reading it after recreate would read the window/default FB. Governor tier/EMA survive surface recreate: resetting to HQ on rotation popped quality up then back down
        // reset ids so the failure paths below cannot leave a stale prog
        // that slips past onDrawFrame's prog==0 gate and draws garbage
        prog=progComp=progCopy=tex=detailTex=depthTex=0;
        fbo=new int[3];fboTex=new int[3];hist=1;out=2;hasPrev=false;hasFrame=false;frame=false;frameSt=null;notifiedFirst=false;firstDrawn=false;fboOk=false;/*lowQ survives recreate: hot phone must not pop HQ*/lastPreset=-1;w=0;h=0;lastDrawNs=0;snapControls=true;sCas=-1f;sSpark=-1f;hasPrevMtx=false;progRetry=0;progAttempts=0;fboRetry=0;fboAttempts=0;forceCommitGen.set(0);forceCommitSeen=0;commitPending=false;timeInit=false;dtCap=1f;lowQDwell=0;sFreshDetail=0f;sFreshDepth=0f;detailUploaded=false;depthUploaded=false; // slot textures recreated neutral: stale freshness would pop the next AI upload in at full amount over the rotated scene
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
        for(int i=0;i<3&&st==null;i++){try{ st=new SurfaceTexture(tex); st.setOnFrameAvailableListener(this,new android.os.Handler(android.os.Looper.getMainLooper())); }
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
    public void onDrawFrame(GL10 gl){
        long t0=System.nanoTime(); probeThisFrame=false; drewNewFrame=false;
        // Entry-to-entry interval includes the previous frame's EGL swap
        // wait (after onDrawFrame returns), where a saturated GPU blocks:
        // submit time alone left the governor blind at 60fps capture.
        // entry measured between NEW-frame draws only: settling/probe redraws at vsync diluted it and masked GPU saturation during slider drags
        try{drawFrame(gl);}catch(Throwable t){android.util.Log.e("aigfx","drawFrame",t);try{clearTransparent();}catch(Throwable ignored){}}
        finally{ if(drewNewFrame){float entryMs=(lastEntryNs==0||t0-lastEntryNs>250_000_000L)?0f:(t0-lastEntryNs)/1e6f; lastEntryNs=t0;
            if(!probeThisFrame)governor((System.nanoTime()-t0)/1e6f,entryMs,lastPickupMs);} } }
    // Frame-time governor: step tap tiers down only on sustained heavy
    // draw submit (overlay cost), up only after a long light stretch.
    // Dwell+cooldown keep tier flips rare enough not to pop; thermal
    // lowQ overrides independently. Probe render/read frames excluded
    // (any residual readback wait would falsely step quality down).
    void governor(float drawMs,float entryMs,float pickupMs){
        float capMs=dtCap*16.667f;
        if(!govInit){govInit=true;drawEmaMs=drawMs;capEmaMs=capMs;entryEmaMs=entryMs>0?entryMs:capMs;pickupEmaMs=pickupMs;return;}
        if(entryMs<=0){govDwell=0;govDir=0;drawEmaMs=drawMs;capEmaMs=capMs;entryEmaMs=capMs;pickupEmaMs=pickupMs;return;} // gap/hidden resume: stale EMA+dwell stepped tier on first resumed frame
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
        if(govProbe>0){govProbe-=dtCap;
            if(!lowQ&&govTier==govProbeTier&&capEmaMs>govBaseCap*1.12f+1f&&entryEmaMs>govBaseEntry*1.12f+1f){
                if((govDwell+=dtCap)>=45){govTier--;govProbe=0;govProbeTier=-1;govDwell=0;govDir=0;govCooldown=180;govBackoff=Math.min(2,govBackoff*2);lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis();
                    android.util.Log.i("aigfx","governor probe revert tier "+govTier+" cap="+capEmaMs+" base="+govBaseCap);}
                return; }
            if(govProbe<=0)govProbeTier=-1; }
        // Pickup delay (frame-available -> latch) is the one signal that
        // separates native-30 (GL idle, pickup ~0) from overlay-caused
        // 60->30 / 120->60 (frame waits behind the swap): cap/entry
        // intervals rise together in both cases and cannot tell them
        // apart, so the tier could step UP while halving the game rate.
        boolean heavy=drawEmaMs>11f||(capEmaMs>50f&&(drawEmaMs>7f||pickupEmaMs>10f))||(capEmaMs>42f&&drawEmaMs>7f)||entryEmaMs>Math.max(12f,1.5f*capEmaMs) /*120fps halved to 60: entry16.7 cap8.3 was under 25 floor, governor blind*/||(pickupEmaMs>Math.max(10f,capEmaMs)&&(capEmaMs>25f||drawEmaMs>7f)); // entry>>capture interval = swap-wait GPU saturation coalescing overlay frames (judder+heat) even when capture/submit look fine; native 30fps entry~=cap so no false step-down // <20fps capture = GPU saturated (swap wait invisible to drawMs), step down even if submit is cheap // native-30fps cap alone never steps down // cap>42ms (<24fps): GPU queue saturation hides from draw-submit time (swap wait is outside onDrawFrame), step down anyway
        boolean light=drawEmaMs<6.5f&&entryEmaMs<=Math.max(12f,1.5f*capEmaMs)&&pickupEmaMs<Math.max(8f,capEmaMs); // pickup includes fixed vsync phase (~one capture interval, phase-locked): requiring <8ms trapped tier at MQ/LQ forever after any step-down // overlay cost only: low native FPS must not trap LQ // recoverable at native 30fps // native-30fps game: cap ~33ms forever, recovery must not require 38fps+
        // no step-down while thermal LQ forces quality 0
        if(heavy&&govTier>0&&!lowQ){ if(govDir!=1){govDir=1;govDwell=0;} if((govDwell+=dtCap)>=45){govTier--;govProbe=0;govProbeTier=-1;govDwell=0;govDir=0;govCooldown=180;govBackoff=Math.min(2,govBackoff*2);lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis(); /*borderline 120fps: step-down/up cycle popped quality ~every 10s; each step-down doubles next light dwell*/
            android.util.Log.i("aigfx","governor tier "+govTier+" draw="+drawEmaMs+" cap="+capEmaMs+" pickup="+pickupEmaMs);} }
        else if(light&&govTier<2&&!lowQ&&govProbe<=0&&govCooldown<=0){ /*step-up under thermal LQ made exit jump LQ->HQ pop*/ if(govDir!=-1){govDir=-1;govDwell=0;} if((govDwell+=dtCap)>=(capEmaMs>=46f?720:360)*govBackoff){govBaseCap=capEmaMs;govBaseEntry=entryEmaMs;govTier++;govProbe=300;govProbeTier=govTier;govDwell=0;govDir=0;govCooldown=180;if(govTier>=2)govBackoff=1;lastGovTier=govTier;lastGovBackoff=govBackoff;lastGovMs=System.currentTimeMillis();
            android.util.Log.i("aigfx","governor tier "+govTier+" draw="+drawEmaMs+" cap="+capEmaMs+" pickup="+pickupEmaMs);} }
        else {govDwell=0;govDir=0;} }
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
    void renderProbe(FloatBuffer buf,long nowNs,boolean direct){
        if(probeL==null||(!direct&&(progCopy==0||fboTex[0]==0))||probePending)return; // direct mode probes via pass-1 prog below: black/secure capture must fail open there too
        if(probeTex<0)return; // creation/readback failed once: do not retry-hitch
        probeThisFrame=true; // creation frame too: gen+alloc+check is the hitchiest probe frame
        if(probeFbo==0){
            int[] f=new int[1],t=new int[1];
            GLES20.glGenFramebuffers(1,f,0);GLES20.glGenTextures(1,t,0);
            if(f[0]==0||t[0]==0){ // delete the half that succeeded: it was leaked, unrecoverable
                if(f[0]!=0)GLES20.glDeleteFramebuffers(1,f,0);
                if(t[0]!=0)GLES20.glDeleteTextures(1,t,0);
                probeTex=-1;return;}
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
                probeFbo=0;probeTex=-1;return;} }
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
        GLES20.glUniform1f(U(progCopy,"uCas"),0f);GLES20.glUniform1f(U(progCopy,"uTexel"),1f);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4); }
        probePending=true;probeRenderNs=nowNs;
        // Static last frame: WHEN_DIRTY means no next draw to read the
        // probe back, sample aged past the 2s discard and black/
        // misalign fail-open never tripped. Delayed poke only fires
        // if still pending (continuous frames clear it first).
        try{postDelayed(()->{if(probePending)poke();},80);}catch(Throwable ignored){}
        // Defined exit state (FBO 0, full viewport, unit 0 active);
        // pass 2 below rebinds FBO/viewport/program/units regardless,
        // and pass 3 rewrites every progCopy uniform the probe set.
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
        GLES20.glViewport(0,0,w,h); }
    // Read back the probe rendered last drawn frame and report it.
    // Called before pass 1/same-mode display, i.e. before any of this
    // frame's GPU work is submitted, so the read cannot wait on it.
    void readProbe(long nowNs){
        if(!probePending)return;
        probePending=false;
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
            probeFbo=0;probeTex=-1;return; }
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
            outN==0?1f:outSum/outN,dark/(64f*36f)}; // s[7]=near-black fraction: bubble in whole-screen capture defeats mean/bright gates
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
                try{curSt.updateTexImage();hasFrame=true;newFrame=true;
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
                catch(RuntimeException e){android.util.Log.e("aigfx","updateTexImage",e);if(!hasFrame){clearTransparent();return;} /*transient latch fail: keep last latched texture on static scene*/}}}
        if(!hasFrame){clearTransparent();return;} // never draw/poison history with the empty texture
        // Invisible overlay (black/misaligned/compare/thermal-off):
        // full 3 passes at capture rate was pure heat. Latch frames and
        // stamp freshness; render only probe-due frames (recovery
        // detection) and the following readback frame.
        if(renderHidden&&!probePending&&(!probeWhileHidden
                ||System.nanoTime()-lastProbeNs<750_000_000L)){
            // compare/thermal hidden needs no probe (toggle/listener
            // restores) and no per-frame full-res clear+swap: clear the
            // swapchain buffers once, then idle -- thermal CRITICAL is
            // exactly when this must not burn GPU.
            if(newFrame)lastFrameMs=System.currentTimeMillis();
            if(hiddenClears<3){hiddenClears++;clearTransparent();}
            return; }
        if(!renderHidden)hiddenClears=0;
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
            float rawDt=capDeltaNs==0?1f:Math.max(0.25f,Math.min(6f,capDeltaNs/16666667f)); boolean gap=(lastCaptureNs!=0&&nowNs-lastCaptureNs>250_000_000L)||tsDeltaNs>250_000_000L; if(gap){dtCap=1f;rawDtCap=1f;dtSmooth=1f;}else{float dtA=1f-(float)Math.pow(0.75f,rawDt);if(dtCap>2f*rawDt)dtA=Math.max(dtA,0.5f);if(rawDt>dtCap)dtA=Math.max(dtA,0.55f); /*attack: EMA lag left rings 28% undersized + excess ghost entering heavy street; release slow*/ dtCap+=(rawDt-dtCap)*dtA;dtSmooth+=(rawDt-dtSmooth)*(1f-(float)Math.pow(0.97f,rawDt));rawDtCap=rawDt;} // dtSmooth: slow EMA for search radius/shaderTime only; dtCap EMA oscillated 1.57<->1.76 on alternating 16/33ms, pulsing both ~12% frame to frame // EMA by elapsed time: alternating 16/33ms pulsed blend; per-frame alpha adapted 4x faster at 120fps than 30fps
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
        float tDenoise=(lowQ||govTier==0)?0f:clampT(denoise,0f,1f,sDenoise),tThermal=clampT(thermalFactor,0f,1f,sThermal); // fade amount to 0 in LQ so shader branch drops denoise taps when hot (was comment-only, taps always ran)
        float tTemporal=clampT(temporal,0f,1f,sTemporal),tDepth=clampT(depthAmt,0f,1f,sDepth);
        float tAi=clampT(aiDetail,0f,1f,sAiDetail),tDepthModel=clampT(depthModelAmt,0f,1f,sDepthModel);
        int curPreset=Math.max(0,Math.min(PRESET.length-1,preset)); lastPreset=curPreset; /*keep history across preset switch: params smoothed, diff gate blends; invalidating popped*/ float[] pp=PRESET[curPreset];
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
            sWet=tWet;sTexel=tTexel;if(tThermal<0.68f){lowQ=true;sDenoise=0f;}sSharp=pp[0];sSat=pp[1];sCon=pp[2];sBloom=pp[3];sPresetRefl=pp[4];}
        sStrength=lerp(sStrength,tStrength);sRefl=lerp(sRefl,tRefl);sChar=lerp(sChar,tChar);
        sBuild=lerp(sBuild,tBuild);sPlant=lerp(sPlant,tPlant);sStruct=lerp(sStruct,tStruct);
        sTone=lerp(sTone,tTone);sDenoise=lerpK(sDenoise,tDenoise,tDenoise<sDenoise?0.12f:0.04f); // fast fade down: taps must actually stop ~0.6s after LQ, not ~1.9s; slow return avoids pop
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
        boolean wantLow=lowQ?sThermal<=0.76f:sThermal<0.68f;
        if(wantLow!=lowQ){ if((lowQDwell+=ctrlDt)>=(wantLow?15:120)){lowQ=wantLow;lowQDwell=0; if(!lowQ){govTier=Math.min(govTier,1);govCooldown=180;lastGovTier=govTier;}} } // thermal exit lands MQ, HQ returns via light dwell (no LQ->HQ pop) // asymmetric, by time (dt60 units): enter LQ in ~0.25s (heat), return to HQ only after ~2s held (pop) at any display fps
        else lowQDwell=0;
        float quality=lowQ?0f:govTier; // thermal forces LQ; else frame-time governor tier (2 HQ / 1 MQ / 0 LQ)
        // WHEN_DIRTY + static game frame: one poke moves smoothing only
        // ~10% toward target, then the transition freezes mid-way (A/B
        // toggle still looked enhanced on a pause screen, preset switch
        // barely applied). Keep redrawing the same captured frame until
        // the controls settle; vsync paces the loop, ~1s worst case.
        boolean controlSettling=off(sStrength,tStrength)||off(sRefl,tRefl)||off(sChar,tChar)
            ||off(sBuild,tBuild)||off(sPlant,tPlant)||off(sStruct,tStruct)||off(sTone,tTone)
            ||(!(lowQ||govTier==0)&&off(sDenoise,tDenoise))||off(sTemporal,tTemporal) // forced-zero LQ denoise must not redraw static frame on hot phone // sThermal excluded: slowest lerp, background-only, must not keep a hot phone redrawing a static frame
            ||off(sDepth,tDepth)||off(sAiDetail,tAi)||off(sDepthModel,tDepthModel)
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
            sStruct=tStruct;sTone=tTone;if(!(lowQ||govTier==0))sDenoise=tDenoise; // LQ denoise fades on real frames; sThermal not snapped: no strength pop on a static frame
            sTemporal=tTemporal;sDepth=tDepth;sAiDetail=tAi;sDepthModel=tDepthModel;
            sWet=tWet;sTexel=tTexel;sSharp=pp[0];sSat=pp[1];sCon=pp[2];sBloom=pp[3];sPresetRefl=pp[4];
            sFreshDetail=tFreshDetail;sFreshDepth=tFreshDepth; }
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
        if(prog==0){clearTransparent();if(progAttempts<5)try{requestRender();}catch(Throwable ignored){}return;} // static frame: without redraws the retry counter never advances and transparent is permanent
        FloatBuffer buf=quad();
        if(!fboOk&&progComp!=0&&progCopy!=0&&newFrame&&fboAttempts<4&&++fboRetry>=(120<<fboAttempts)){fboRetry=0;fboAttempts++;makeFbos();if(fboOk)fboAttempts=0;}
        boolean bypass=sStrength*sThermal<0.01f;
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
        float tCas=quality<0.5f?(sStrength*sThermal>0.01f?0.004f:0f):Math.min(1.0f,sStrength*sThermal*0.85f); // 0.004 sentinel: LQ dither-only (banding returned exactly when hot); strength0 stays exact 0 // strength slider to 200% bypassed the 0.65 cap (CAS 1.0 = 4.8x Nyquist flicker gain while running)
        if(sCas<0f)sCas=tCas;else sCas+=(tCas-sCas)*(1f-(float)Math.pow(0.90f,Math.max(0.25f,Math.min(2f,ctrlDt)))); // LQ: CAS taps off (heat), faded so tier flip does not pop sharpness
        float tSpark=quality>0.5f?1f:0f; if(sSpark<0f)sSpark=tSpark;else sSpark=lerpK(sSpark,tSpark,0.08f); // sparkle was gated on raw tier: glints vanished in one frame entering LQ (flip pop bundle)
        if(sameMode==2){
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
            GLES20.glViewport(0,0,w,h);
            GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[hist]);
            GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),w,h);
            GLES20.glUniform1f(U(progCopy,"uCas"),sCas);GLES20.glUniform1f(U(progCopy,"uTexel"),sTexel);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
        } else {
        // pass 1: enhance into FBO[0] (or straight to screen if FBOs failed)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,direct?0:fbo[0]);
        GLES20.glViewport(0,0,w,h);
        GLES20.glUseProgram(prog); bindQuad(prog,buf);
        GLES20.glUniformMatrix4fv(U(prog,"uMtx"),1,false,mtx,0);
        GLES20.glUniform2f(U(prog,"uRes"),w,h);
        GLES20.glUniform2f(U(prog,"uDispRes"),dispW>0?dispW:w,dispH>0?dispH:h);
        GLES20.glUniform1f(U(prog,"uSharp"),sSharp);GLES20.glUniform1f(U(prog,"uSat"),sSat);
        GLES20.glUniform1f(U(prog,"uCon"),sCon);GLES20.glUniform1f(U(prog,"uBloom"),sBloom);
        GLES20.glUniform1f(U(prog,"uPresetRefl"),sPresetRefl);
        GLES20.glUniform1f(U(prog,"uStrength"),sStrength*sThermal);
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
        if(newFrame){ if(lastProbeNs==0)lastProbeNs=nowNs;
            else if(nowNs-lastProbeNs>=750_000_000L){lastProbeNs=nowNs;renderProbe(buf,nowNs,direct);} }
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
            float tEff=(float)Math.pow(Math.max(0f,Math.min(0.98f,sTemporal)),Math.min(rawDtCap,dtCap)); // history retention: 30fps must retain LESS, 120fps more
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
            float sdt=Math.max(0.5f,Math.min(2f,dtCap>dtSmooth?dtCap:dtSmooth)); // fast attack on fps drop (rings must grow with per-frame motion at once or blend collapses/flickers), slow EMA release on recovery
            float csx=dispW>0?Math.min(1f,(float)w/dispW):clampT(captureScale,0.4f,1f,0.75f);
            float csy=dispH>0?Math.min(1f,(float)h/dispH):clampT(captureScale,0.4f,1f,0.75f);
            GLES20.glUniform2f(U(progComp,"uSearch"),
                Math.max(0.05f,csx/0.75f*sdt),Math.max(0.05f,csy/0.75f*sdt));
            GLES20.glUniform1f(U(progComp,"uDt60"),newFrame?Math.min(rawDtCap,6f):dt60); // same-frame redraws age HUD by real redraw interval, not stale capture interval // age rate per-second even below 30fps; decay capped in shader
            GLES20.glUniform1f(U(progComp,"uHasPrev"),hasPrev?1f:0f);
            GLES20.glUniform1f(U(progComp,"uQuality"),quality);GLES20.glUniform1f(U(progComp,"uWet"),sWet);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP,0,4);
            // pass 3: copy blended frame to screen
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER,0);
            GLES20.glViewport(0,0,w,h);
            GLES20.glUseProgram(progCopy); bindQuad(progCopy,buf);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,fboTex[out]);
            GLES20.glUniform1i(U(progCopy,"uTex"),0);GLES20.glUniform2f(U(progCopy,"uRes"),w,h);
            GLES20.glUniform1f(U(progCopy,"uCas"),sCas);GLES20.glUniform1f(U(progCopy,"uTexel"),sTexel);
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
        if(settling||((progComp==0||progCopy==0)&&progAttempts<5))try{requestRender();}catch(Throwable ignored){} // slot textures excluded: a failed 1x1 AI slot (inert while models unbundled) kept full passes redrawing at vsync on a static game
    }
}
