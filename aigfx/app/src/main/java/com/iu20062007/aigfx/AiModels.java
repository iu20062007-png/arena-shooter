package com.iu20062007.aigfx;
import java.util.Map;
import java.util.Set;
/** Free on-device AI model descriptors + asset probe (see AI-MODEL-FEASIBILITY.md).
 *  Pure Java, no runtime dependency: NOTHING here downloads or loads a model.
 *  A model only becomes ACTIVE when (a) its asset files are actually bundled,
 *  (b) a backend implementation exists, and (c) it passed the phone benchmark
 *  gates in AiBenchmark. Until then the shader-only path is the product and
 *  the panel must say so honestly. */
public final class AiModels {
    public enum Status { NOT_BUNDLED, ASSETS_PRESENT_NO_BACKEND, READY_UNBENCHMARKED, ACTIVE }
    public static final class Spec {
        public final String id, displayName, runtime, license, attribution;
        // private + copy-out accessor: a public final array still let any
        // caller rewrite ESRGAN.assetPaths[0] and poison probe() globally
        private final String[] assetPaths;     // paths under assets/
        private final long[] minBytes;         // per-file floors (param is KB text, bin carries MB)
        public String[] assetPaths(){ return assetPaths==null?null:assetPaths.clone(); }
        public final long approxBytes;         // model files only, not runtime
        public final int inputW, inputH;       // inference input (downscale)
        public final int targetHz;             // async cadence, never per-frame
        public final long p95BudgetMs;         // AiBenchmark gate
        Spec(String id,String n,String rt,String lic,String att,String[] a,long[] mins,long b,
             int w,int h,int hz,long budget){
            this.id=id;displayName=n;runtime=rt;license=lic;attribution=att;
            assetPaths=a==null?null:a.clone(); minBytes=mins==null?null:mins.clone();
            approxBytes=b;inputW=w;inputH=h;targetHz=hz;p95BudgetMs=budget;}
    }
    /** Real-ESRGAN animevideov3 x2, SRVGGNetCompact, ncnn fp16 pair = 1.2 MB.
     *  BSD-3-Clause (Xintao Wang et al.). Runtime: ncnn (BSD-3) Vulkan/CPU via
     *  JNI+NDK; linked arm64 lib is a few MB, but the prebuilt dev package is
     *  40-60 MB and must be fetched at build time on GitHub, never on phone.
     *  Anime-trained: on realistic game frames it may over-smooth/paint; the
     *  clamped-residual design (+-0.06) bounds that risk. Input 0..1 RGB,
     *  10px replicated border per tile, blobs "data"->"output". */
    public static final Spec ESRGAN = new Spec(
        "realesr-animevideov3-x2","Real-ESRGAN animevideov3 x2","ncnn Vulkan (JNI)",
        "BSD-3-Clause","Real-ESRGAN (c) 2021 Xintao Wang et al.",
        new String[]{"models/realesr-animevideov3-x2.param",
                     "models/realesr-animevideov3-x2.bin"},
        new long[]{1_000L,600_000L}, 1_200_000L, 480, 270, 6, 150);
    /** MiDaS v2.1 Small is NOT small: 16.6M params, ~63 MB fp32 / ~33 MB fp16
     *  TFLite / ~17 MB int8. MIT weights + Apache-2.0 EfficientNet-Lite3.
     *  Input 1x256x256x3 float ImageNet-normalized, output 256x256 relative
     *  inverse depth (near=bright). Runtime: LiteRT (ex-TFLite); bundled
     *  runtime adds ~8 MB/ABI, Play-services LiteRT adds ~0 but depends on
     *  Play services availability. DEFERRED: size+heat vs fog-only payoff. */
    public static final Spec MIDAS = new Spec(
        "midas-v21-small","MiDaS v2.1 Small","LiteRT/TFLite",
        "MIT (weights) + Apache-2.0 (backbone)","MiDaS (Intel ISL)",
        new String[]{"models/midas_small_256.tflite"},
        new long[]{8_000_000L}, 17_000_000L, 256, 256, 8, 100); // 8 Hz, not 10: DepthEngine PERIOD_MS=120 must exceed the 100 ms p95 budget, so cadence is 8.3 Hz; claiming 10 overstated it and inflated the benchmark density gate
    private static final Spec[] ALL = { ESRGAN, MIDAS };
    public static Spec[] all(){ return ALL.clone(); }
    private AiModels(){}
    /** assetNames = every path under assets/ (recursive listing by caller).
     *  Names alone cannot prove a model is really bundled (a 0-byte
     *  placeholder .bin/.tflite lists exactly like the real file), so
     *  this probe caps at READY_UNBENCHMARKED: ACTIVE requires the
     *  size-verified probe below. Panel callers pass false/false and
     *  are unaffected. */
    public static Status probe(Spec s, Set<String> assetNames, boolean backendPresent,
                               boolean benchmarkPassed){
        // empty/null assetPaths must not vacuously "pass" as bundled
        if(s==null||assetNames==null||s.assetPaths==null||s.assetPaths.length==0)
            return Status.NOT_BUNDLED;
        // null/empty path can never be a bundled file, even if the caller's
        // set happens to contain null/"" from a sloppy listing
        for(String p: s.assetPaths)
            if(p==null||p.isEmpty()||!assetNames.contains(p)) return Status.NOT_BUNDLED;
        if(!backendPresent) return Status.ASSETS_PRESENT_NO_BACKEND;
        return Status.READY_UNBENCHMARKED; // size-unverified: never ACTIVE
    }
    /** Size-verified probe: assetSizes = path -> byte length for every
     *  file under assets/ (AssetManager.openFd length by caller). Every
     *  model file must exist, be non-empty, and total at least half of
     *  approxBytes (half, not all: a more-quantized variant of the same
     *  model is legitimately smaller; a placeholder/truncated file is
     *  orders of magnitude smaller). Only this probe can return ACTIVE. */
    public static Status probe(Spec s, Map<String,Long> assetSizes, boolean backendPresent,
                               boolean benchmarkPassed){
        if(s==null||assetSizes==null||s.assetPaths==null||s.assetPaths.length==0)
            return Status.NOT_BUNDLED;
        long total=0; int idx=0;
        for(String p: s.assetPaths){
            Long len=p==null?null:assetSizes.get(p);
            if(len==null||len<=0) return Status.NOT_BUNDLED;
            // per-file floor: uniform approx/100 rejected the few-KB ncnn
            // .param forever; 1-byte .param + big garbage .bin must still fail
            long floor=(s.minBytes!=null&&idx<s.minBytes.length)?s.minBytes[idx]:1L;
            if(len<floor) return Status.NOT_BUNDLED;
            idx++;
            total+=Math.min(len,1L<<40); // cap: a corrupt huge length must not overflow the sum
        }
        if(s.approxBytes>0&&total<s.approxBytes/2) return Status.NOT_BUNDLED;
        if(!backendPresent) return Status.ASSETS_PRESENT_NO_BACKEND;
        return benchmarkPassed ? Status.ACTIVE : Status.READY_UNBENCHMARKED;
    }
    /** Honest one-line panel text (Arabic UI). Never claim a model that is absent. */
    public static String statusAr(Spec s, Status st){
        if(s==null||st==null) return "غير مضمّن بعد — الشيدر وحده شغال";
        switch(st){
            case ACTIVE: return s.displayName+": شغال (مقاس على الهاتف)";
            case READY_UNBENCHMARKED: return s.displayName+": موجود، بانتظار قياس الهاتف";
            case ASSETS_PRESENT_NO_BACKEND: return s.displayName+": ملفاته موجودة، المحرك بعد ما انبنى";
            default: return s.displayName+": غير مضمّن بعد — الشيدر وحده شغال";
        }
    }
}
