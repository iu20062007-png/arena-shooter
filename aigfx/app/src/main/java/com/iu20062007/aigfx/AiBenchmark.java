package com.iu20062007.aigfx;
import java.util.Arrays;
/** Phone benchmark gates for AI models (pure Java, unit-testable off-device).
 *  A model ships ACTIVE only if, on Muhammad's POCO X7 Pro while a game runs:
 *  inference p95 within budget, overlay stays >=30 FPS, and no thermal
 *  throttling collapse over the session. Flicker/quality stay human-judged.
 *  Samples recorded before BOTH signals are present are discarded when
 *  the second signal starts: inference run alone (cool phone, no game)
 *  pooled into p95/density let a model pass on work that never ran
 *  concurrently with the overlay (1000 fast solo samples + 30 slow
 *  concurrent ones still gave a fast pooled p95). The gate measures
 *  the concurrent session only; reset() starts a fresh one. */
public final class AiBenchmark {
    private long[] samples = new long[256]; private int n;
    private long totalInference; // uncapped count: n is compacted at 8192, density gate below needs the true total
    private int minFps = Integer.MAX_VALUE; private float minThermal = 1f;
    private int baselineFps; // pre-model FPS in same game/scene: minFps>=30 alone let a model halving 60->30 or 120->60 pass
    private int overlayN; private int thermalN; private long firstOverlayNs,lastOverlayNs;
    private long firstInferenceNs,lastInferenceNs;
    private long maxInferenceGapNs,maxOverlayGapNs; // worst stall, see passes()
    private boolean infSeen,ovlSeen,concurrent; // see class doc: pre-concurrent samples are discarded
    private void clearInference(){ n=0; totalInference=0; firstInferenceNs=0; lastInferenceNs=0; maxInferenceGapNs=0; }
    private void clearOverlay(){ overlayN=0; thermalN=0; minFps=Integer.MAX_VALUE; minThermal=1f; firstOverlayNs=0; lastOverlayNs=0; maxOverlayGapNs=0; }
    public synchronized void recordInferenceMs(long ms){
        if(ms<=0) return; // 0ms = work that never happened (unavailable backend returning quietly)
        if(!concurrent&&ovlSeen){ clearOverlay(); concurrent=true; } // overlay ran alone until now: its FPS/thermal/span say nothing about AI load
        infSeen=true;
        long now=System.nanoTime();
        if(firstInferenceNs==0)firstInferenceNs=now;
        else maxInferenceGapNs=Math.max(maxInferenceGapNs,now-lastInferenceNs);
        lastInferenceNs=now;
        if(n==samples.length){
            if(n>=8192){ // cap: keep the recent half, hours-long sessions
                System.arraycopy(samples,n/2,samples,0,n/2); n=n/2;
            } else samples=Arrays.copyOf(samples,n*2);
        }
        samples[n++]=ms; totalInference++;
    }
    /** Call ~1x/second during the benchmark session (not per frame, or
     *  the sample-count gate below stops meaning "sustained"). */
    public synchronized void recordOverlay(int fps,float thermalFactor){
        // fps=0 is a real (terrible) sample, not missing data: dropping it
        // biased the gate toward passing. NaN thermal counts as worst too.
        if(!concurrent&&infSeen){ clearInference(); concurrent=true; } // inference ran alone until now: pooled p95/density must not pass the gate
        ovlSeen=true;
        long now=System.nanoTime();
        if(overlayN==0)firstOverlayNs=now;
        else maxOverlayGapNs=Math.max(maxOverlayGapNs,now-lastOverlayNs);
        lastOverlayNs=now;
        overlayN++; minFps=Math.min(minFps,Math.max(0,fps));
        thermalN++;
        float th=Float.isFinite(thermalFactor)?Math.max(0f,Math.min(1f,thermalFactor)):0f;
        minThermal=Math.min(minThermal,th);
    }
    /** Record BEFORE the model starts, same game/scene as the session.
     *  passes() requires it: without a baseline there is no evidence the
     *  model did not halve the frame rate. All intended-active models
     *  must also be benchmarked CONCURRENTLY (each spec gated alone says
     *  nothing about combined load). */
    public synchronized void recordBaselineFps(int fps){ if(fps>0) baselineFps=fps; }
    public synchronized int count(){ return n; }
    public synchronized long percentile(double q){
        if(n==0||!Double.isFinite(q)) return -1;
        q=Math.max(0.0,Math.min(1.0,q));
        long[] s=Arrays.copyOf(samples,n); Arrays.sort(s);
        int i=(int)Math.min(n-1,Math.max(0,Math.ceil(q*n)-1));
        return s[i];
    }
    public synchronized long p50(){ return percentile(0.50); }
    public synchronized long p95(){ return percentile(0.95); }
    /** Needs a full 10-minute concurrent heat soak, enforced here in the
     *  gate itself (not only in the procedure doc): a caller polling
     *  passes() must not be able to activate a model after ~30 s, before
     *  thermal throttling has had time to show. */
    public synchronized boolean passes(AiModels.Spec spec){
        // Counts, not just "seen": 30 inference samples (~4 s at 8 Hz) plus
        // ONE overlay/thermal sample at session start used to pass the
        // FPS+thermal gates before any heat soak could show.
        // Inference and overlay intervals must OVERLAP for >=600 s:
        // quick inferences at session start plus overlay recording with
        // the model no longer running must not pass the heat/FPS gates
        // on work that was not happening concurrently.
        // Density too, not just endpoints: inferences clustered at the
        // start plus 1 at the end could span the overlap at ~1 Hz for a
        // 6-10 Hz model (residual/depth stale most of the time), and
        // clustered overlay samples could span it the same way. Require
        // at least half the target
        // inference cadence across the overlap and half the documented
        // ~1 Hz overlay cadence across its span. totalInference, not
        // n: the retained-sample cap would make a long dense session
        // fail its own density gate.
        long overlap=Math.min(lastInferenceNs,lastOverlayNs)-Math.max(firstInferenceNs,firstOverlayNs);
        double needInference=spec==null?0:(overlap/1_000_000_000.0)*Math.max(0,spec.targetHz)*0.5;
        double needOverlay=((lastOverlayNs-firstOverlayNs)/1_000_000_000.0)*0.5;
        // Worst-gap too, not just density: a 15 s mid-session inference
        // stall (residual/depth fully faded, flicker the human may miss
        // in a summary) plus a fast burst still met the density count.
        // 1 s = freshness fully faded in both engines; 5 s overlay gap
        // at the documented ~1 Hz cadence = FPS/heat unmeasured.
        long nowNs=System.nanoTime(); return spec!=null && nowNs-lastInferenceNs<=1_000_000_000L && nowNs-lastOverlayNs<=5_000_000_000L && overlayN>=300 && thermalN>=300 && n>=30 && (lastOverlayNs-firstOverlayNs)>=600_000_000_000L
            && overlap>=600_000_000_000L && totalInference>=needInference && overlayN>=needOverlay
            && maxInferenceGapNs<=Math.min(1_000_000_000L,(long)(2.5e9/Math.max(1,spec.targetHz))) && maxOverlayGapNs<=5_000_000_000L
            && p95()<=spec.p95BudgetMs && p50()>=5 /*zero-work loop records 1ms (ceil) and passed every gate: real inference p50 floor*/
            && baselineFps>0 && minFps>=Math.max(30,Math.ceil(baselineFps*0.85)) && minThermal>0.65f;
    }
    /** Fresh session/model: without this, samples and worst-FPS/thermal from
     *  a previous run silently carry into the next gate decision. */
    public synchronized void reset(){
        clearInference(); clearOverlay(); infSeen=false; ovlSeen=false; concurrent=false; baselineFps=0;
    }
    /** Engine start/beginSession: clear samples but KEEP a baseline
     *  recorded before the model started. Full reset() here wiped it,
     *  so passes() (baselineFps>0) could never pass as documented. */
    public synchronized void resetKeepBaseline(){
        clearInference(); clearOverlay(); infSeen=false; ovlSeen=false; concurrent=false;
    }
    public synchronized String summary(AiModels.Spec spec){
        // minThermal=-1 with no samples (like minFps): printing the 1.0
        // initialiser read as a measured perfect thermal factor.
        return (spec==null?"?":spec.id)+" n="+n+" total="+totalInference+" p50="+p50()+"ms p95="+p95()+"ms budget="
            +(spec==null?-1:spec.p95BudgetMs)+"ms minFps="+(minFps==Integer.MAX_VALUE?-1:minFps)
            +" baselineFps="+baselineFps+" fpsN="+overlayN+" minThermal="+(thermalN==0?-1f:minThermal)+" thermN="+thermalN
            +" maxGapInfMs="+(maxInferenceGapNs/1_000_000L)+" maxGapOvlMs="+(maxOverlayGapNs/1_000_000L)
            +" passNow="+passes(spec)+" (verdict only valid during session: recency gate)";
    }
}
