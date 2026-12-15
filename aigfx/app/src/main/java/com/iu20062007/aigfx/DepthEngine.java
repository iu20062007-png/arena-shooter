package com.iu20062007.aigfx;
/** MiDaS depth route (MIT, free): relative inverse depth at ~8 Hz, 256px.
 *  Per-frame scale/shift alignment + EMA are mandatory or depth pulses.
 *  Uses in shader today: aerial fog + near-ground darkening only
 *  (puddle reflections are screen-space, not depth-driven).
 *  NOT bundled: MiDaS Small is 17-33 MB (see AI-MODEL-FEASIBILITY.md), so
 *  EnhanceView keeps its height+luminance proxy (labelled honestly) until a
 *  phone benchmark justifies the size/heat. Alignment/EMA/encode logic here
 *  is real and ready for a LiteRT backend behind the Backend seam.
 *  Row order contract: alignAndSmooth input is TOP row first (as MiDaS
 *  returns); encodeDepthRgba flips rows so the first buffer row is the
 *  BOTTOM of the screen, which is what EnhanceView.uploadSlotTex + vScr
 *  sampling expect. Without the flip fog would hug the sky, not ground.
 *  Session contract: backend wiring calls beginSession() before its loop
 *  and stop() at detach/end, and passes the returned generation to
 *  alignAndSmooth(depth, gen): a result from an in-flight inference of
 *  a previous session (detach/reattach while infer() was still running
 *  on the old backend thread) is then rejected instead of resurrecting
 *  stale fog in the new session. The no-generation overload remains
 *  for compatibility but cannot tell sessions apart; new wiring must
 *  not use it.
 * Wiring trap: uDepthModel only blends the depth SOURCE; fog/darken
 * amount is EnhanceView.depthAmt (proxy slider, default 0). Enabling a
 * backend must also set depthAmt to the chosen fog amount, or the model
 * Wiring must also call bench.recordInferenceMs(elapsed) per real inference
 * (ceil ms, only when work happened) or the benchmark gate can never pass.
 * uploads and visibly does nothing (slider 0 = off stays the rule). */
public class DepthEngine {
    public interface Backend {
        boolean available();
        /** rgb = 256x256x3 ImageNet-normalized, TOP row first; returns
         *  256x256 inverse depth, TOP row first. */
        float[] infer(float[] rgb, int w, int h);
    }
    public static final long STALE_MS = 400; // fade out if backend stalls
    // ~8 Hz cadence (AiModels.MIDAS.targetHz=8, 120 ms period). Future backend loop must
    // schedule fixed-period (sleep PERIOD_MS - elapsed), never
    // PERIOD_MS + inference: at the 100 ms p95 budget that halves the
    // rate and the gap approaches STALE_MS, so fog would fade each cycle
    // (the AiDetailEngine lesson, PERIOD_MS there is 160 for this reason).
    public static final long PERIOD_MS = 120; /*>100ms p95 budget or passing model never holds cadence*/
    private float[] ema; private float scale = 1f, shift = 0f; private boolean primed;
    // {lastNs, rampStartNs} volatile snapshot: freshness() on the GL
    // thread must not block on the align lock (sort+EMA at 10 Hz) nor
    // read a torn pair. Mirrors AiDetailEngine.
    private volatile long[] freshState = new long[2];
    private void publishFresh(long last, long ramp){ freshState = new long[]{last, ramp}; }
    private float freshnessAt(long now){
        long[] st = freshState; long last = st[0];
        if (last == 0) return 0f;
        long ageMs = (now - last) / 1_000_000L;
        float decay = ageMs <= STALE_MS ? 1f : Math.max(0f, 1f - (ageMs - STALE_MS) / 600f);
        long ramp = st[1];
        float in = ramp == 0 ? 1f : Math.max(0f, Math.min(1f, (now - ramp) / 600_000_000f));
        return decay * in;
    }
    // false after stop(): an in-flight backend frame landing after
    // detach must not resurrect the previous scene's fog on reattach
    // (AiDetailEngine.accepting mirrors this). Future backend wiring
    // calls beginSession() before its loop, stop() when it ends.
    private volatile boolean accepting = false;
    private int generation; // bumped by reset/stop/beginSession; see class doc
    private float[] sortedBuf; // reused percentile scratch (synchronized method)
    public final AiBenchmark bench = new AiBenchmark();
    /** Returns a COPY: handing out the live EMA let a caller mutate/poison
     *  it and race the next alignment pass. Compatibility overload: uses
     *  the current generation, so it cannot reject a previous session's
     *  in-flight frame. Prefer alignAndSmooth(depth, gen). */
    public synchronized float[] alignAndSmooth(float[] depth) {
        return alignAndSmooth(depth, generation);
    }
    public synchronized float[] alignAndSmooth(float[] depth, int gen) {
        if (!accepting || gen != generation) return null;
        if (depth == null || depth.length == 0 || depth.length > 1024*1024) return ema == null ? null : ema.clone();
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE; int finite = 0;
        for (float v : depth) { if(!Float.isFinite(v)) continue; finite++; if (v < mn) mn = v; if (v > mx) mx = v; }
        if(mn==Float.MAX_VALUE) return ema == null ? null : ema.clone(); // all-NaN frame must not poison EMA
        // Majority-NaN frame = broken backend, not small holes: the
        // finite minority set the alignment, NaN holes kept the previous
        // scene's depth, and lastNs refreshed -- stale fog frozen at
        // full freshness for as long as the backend stayed broken.
        // Skip it like all-NaN so freshness fades honestly instead.
        if(finite * 100L < depth.length * 99L) return ema == null ? null : ema.clone();
        float rawRange = mx - mn;
        if (!Float.isFinite(rawRange)) return ema == null ? null : ema.clone(); // overflowed range: skip frame
        // Flat frame (failed backend returning zeros, or a blank wall):
        // scale=1/range would explode and the slow alignment EMA would stay
        // poisoned for seconds after real depth returns. Skip the frame;
        // freshness() fades the effect out honestly instead.
        if (rawRange <= 1e-4f * Math.max(1f, Math.max(Math.abs(mn), Math.abs(mx))))
            return ema == null ? null : ema.clone();
        // Robust 2%/98% alignment: raw min/max let one specular/HUD outlier
        // compress the whole depth range (a histogram over the raw range
        // fails the same way when the outlier is extreme: every real value
        // lands in bin 0). Exact percentiles from a sorted copy; 256x256
        // sorts in ~1ms, fine at ~8 Hz.
        float lo=mn, hi=mx;
        if(depth.length>=256){
            // reused scratch: a fresh 256 KB array at ~8 Hz was pure GC
            // churn on the backend thread for the whole session
            if(sortedBuf==null||sortedBuf.length<depth.length) sortedBuf=new float[depth.length];
            float[] sorted=sortedBuf; int filled=0;
            for(float v:depth) if(Float.isFinite(v)) sorted[filled++]=v;
            java.util.Arrays.sort(sorted,0,filled);
            lo=sorted[Math.max(0,(int)(filled*0.02f))];
            hi=sorted[Math.min(filled-1,(int)(filled*0.98f))];
            // Percentile-flat (>=96% of pixels at one depth): skip the
            // frame like the flat guard, freshness fades honestly. The
            // old fallback to raw mn/mx let one specular outlier set
            // the range, mapping the whole scene to ~0 = max fog.
            if(!(hi>lo)) return ema == null ? null : ema.clone();
        }
        // Percentile range can be near-zero while real variation sits
        // in the tails: targetScale then explodes and the slow
        // alignment EMA stays poisoned for ~9s of binary fog, same
        // failure the flat-frame guard stops. Floor the effective
        // range at 2% of the depth MAGNITUDE, widened symmetrically.
        // (2% of rawRange was wrong: one 1e6 specular outlier made the
        // floor 20000 wide and flattened a healthy 0..1 depth map to
        // uniform mid-grey, defeating the percentile alignment.)
        float floor=0.02f*Math.max(1f,Math.max(Math.abs(lo),Math.abs(hi)));
        if(hi-lo<floor){float mid=(lo+hi)*0.5f,half=floor*0.5f;lo=mid-half;hi=mid+half;}
        float range = hi-lo;
        float targetScale = 1f / range, targetShift = -lo / range;
        if (!Float.isFinite(targetScale) || !Float.isFinite(targetShift)
                || targetScale <= 0f)
            return ema == null ? null : ema.clone(); // never prime/EMA-poison with Inf
        // Gap past STALE_MS: freshness has partly faded, but the old
        // binary stale test (>STALE+600) treated a 400-1000 ms hiccup as
        // fresh -- EMA kept 70% of the previous scene's depth while
        // freshness jumped e.g. 0.17 -> 1: stale fog ghost pop. Snap to
        // the new frame and continue the ramp from the freshness left,
        // so fog amount is continuous at any gap (AiDetailEngine same).
        long now = System.nanoTime();
        long lastNs = freshState[0];
        long gapMs = lastNs == 0 ? PERIOD_MS : (now - lastNs) / 1_000_000L;
        boolean stale = lastNs != 0 && gapMs > STALE_MS;
        float freshBefore = lastNs != 0 ? freshnessAt(now) : 1f; // actual freshness left, also for jump/resize continuation
        // Alignment jump (wall -> vista, scene cut, loading screen): the
        // slow 0.2 alignment EMA took ~3 s to recover from a near-flat
        // frame's huge scale (or a >full-range shift), saturating depth
        // to binary fog meanwhile. A >4x scale change or >1.0 shift
        // change is a new scene, not noise: snap like the first frame
        // (freshness ramp below keeps it from popping). Gradual changes
        // still go through the EMA, so normal motion does not pulse.
        boolean jump = primed && ema != null && ema.length == depth.length
                && (targetScale > scale * 4f || targetScale < scale * 0.25f
                    || Math.abs(targetShift - shift) > Math.max(1f, Math.abs(shift) * 0.25f)); // relative: large-magnitude inverse depth (shift~-1000) made a 0.1% scene change exceed the absolute 1.0 test and snap alignment (reallocating EMA) every frame
        boolean wasPrimed = primed, sameSize = ema != null && ema.length == depth.length;
        if (!primed || stale || jump || ema == null || ema.length != depth.length) {
            // first frame: snap alignment+EMA to the data, else depth ramps
            // in from black over ~10 frames and fog visibly pulses on start
            scale = targetScale; shift = targetShift;
            ema = new float[depth.length]; primed = true;
            for (int i = 0; i < depth.length; i++) {
                // NaN hole -> mid depth, not lo: lo is farthest inverse
                // depth, so holes became max-fog blobs in the shader
                float d=Float.isFinite(depth[i])?depth[i]:(lo+hi)*0.5f;
                ema[i] = Math.max(0f, Math.min(1f, d * scale + shift)); }
            // ramp fog in, no pop; after a faded gap continue from the
            // freshness left (same-size only: a resized map is new data
            // at full strength otherwise)
            boolean cont = wasPrimed && (stale || jump || !sameSize); // continue ramp from freshness left: jump/resize restarting at half/zero dipped fog in one upload
            publishFresh(now, cont ? now - (long) ((stale?freshBefore:Math.min(freshBefore,0.35f)) * 600_000_000f) : now); // jump/resize snaps EMA to new scene: cap ramp restart, stale gap already faded
            return ema.clone();
        }
        // Alignment/EMA weights by elapsed time, not per inference: a
        // backend slower than PERIOD lagged fog further behind the
        // walking scene every frame. Nominal cadence = 0.2 / 0.3.
        float steps = Math.max(0.25f, Math.min(4f, gapMs / (float) PERIOD_MS));
        float aAlign = 1f - (float) Math.pow(0.8f, steps);
        float aEma = 1f - (float) Math.pow(0.7f, steps);
        scale += (targetScale - scale) * aAlign;   // slow alignment = no pulsing
        shift += (targetShift - shift) * aAlign;
        for (int i = 0; i < depth.length; i++) {
            if(!Float.isFinite(depth[i])){ema[i]+=(0.5f-ema[i])*aEma;continue;} // NaN hole decays to mid (was: frozen previous-scene depth at full freshness)
            float v = Math.max(0f, Math.min(1f, depth[i] * scale + shift));
            ema[i] += (v - ema[i]) * aEma;
        }
        publishFresh(now, freshState[1]);
        return ema.clone();
    }
    /** 1 = fresh, decays to 0 when stale (mirrors AiDetailEngine) so a
     *  stalled depth backend fades fog out instead of freezing it forever.
     *  The future backend wiring must multiply uDepthModel by this. */
    public float freshness() { // lock-free snapshot read (GL thread)
        return freshnessAt(System.nanoTime());
    }
    /** Encode smoothed inverse depth (near=bright) as RGBA bytes, R=G=B,
     *  BOTTOM row first (see class row-order contract). */
    public synchronized byte[] encodeDepthRgba(int w, int h) {
        if (ema == null || w <= 0 || h <= 0 || w > 1920 || h > 1920
                || ema.length != w * h) return null;
        byte[] out = new byte[w * h * 4];
        for (int row = 0; row < h; row++) {
            int i = (h - 1 - row) * w, j = row * w * 4; // flip rows
            for (int x = 0; x < w; x++, i++, j += 4) {
                byte v = Float.isFinite(ema[i]) ? (byte) Math.max(0, Math.min(255, Math.round(ema[i] * 255f))) : (byte)128;
                out[j] = v; out[j+1] = v; out[j+2] = v; out[j+3] = (byte) 255;
            }
        }
        return out;
    }
    /** Clears state and invalidates the previous generation: frames
     *  still in flight from before the reset are rejected, so wiring
     *  that resets mid-session must beginSession() for a new token. */
    public synchronized void reset() { generation++; ema = null; primed = false; scale = 1f; shift = 0f; publishFresh(0, 0); sortedBuf = null; bench.reset(); }
    private synchronized void resetKeepBaseline() { generation++; ema = null; primed = false; scale = 1f; shift = 0f; publishFresh(0, 0); sortedBuf = null; bench.resetKeepBaseline(); }
    /** Detach/session end: clear + reject in-flight backend frames. */
    public synchronized void stop() { accepting = false; reset(); }
    /** New backend session: accept frames again, from neutral. */
    public synchronized int beginSession() { accepting = true; resetKeepBaseline(); return generation; } // bench too: stale samples must not carry into the next session's gate (AiDetailEngine.start already resets); sortedBuf too: percentile scratch (256 KB at 256x256, frame-sized if a wrong-size frame ever landed) was retained for the engine's whole life after detach
}
