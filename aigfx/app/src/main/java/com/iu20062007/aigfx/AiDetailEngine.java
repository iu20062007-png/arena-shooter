package com.iu20062007.aigfx;
/** Real-ESRGAN async detail-residual engine (free route, BSD-3 model).
 *  Design: run realesr-animevideov3 x2 via NCNN Vulkan on a 480x270 downscale at
 *  5-10 Hz on a background thread; upload ONLY the high-frequency residual
 *  (AI - bilinear), clamped, EMA-blended, into EnhanceView's uDetail texture.
 *  If inference stalls, residual fades to zero so enhancement never flickers
 *  or disappears. Model is NOT bundled until benchmarked on the phone
 *  (FPS/heat/flicker) - see AI-BENCHMARK.md / AI-MODEL-FEASIBILITY.md.
 *  Residual texture encoding: unsigned byte, neutral 128, value =
 *  128 + residual/(2*CLAMP)*255; shader decodes (tex-0.5)*2*CLAMP. A plain
 *  zero texture would be a NEGATIVE residual, so neutral must be mid-grey.
 *  Row order contract: blendResidual inputs are TOP row first (normal image
 *  order, as a model returns); encodeResidualRgba flips rows so the first
 *  buffer row is the BOTTOM of the screen, which is what
 *  EnhanceView.uploadSlotTex + vScr sampling expect. Without the flip the
 *  residual would land mirrored vertically on the game. */
public class AiDetailEngine {
    public static final float CLAMP = 0.06f;      // max residual per channel
    public static final float EMA = 0.35f;        // temporal smoothing (anti-flicker)
    public static final long STALE_MS = 400;      // fade out if no fresh result
    public static final long PERIOD_MS = 160;     // ~6 Hz: period must exceed the 150ms p95 budget or a passing model can never hold cadence
    /** Backend seam: an ncnn JNI implementation drops in here later.
     *  Input and output RGB float[ w*h*3 ] in 0..1, TOP row first (a
     *  glReadPixels readback is bottom-first and must be flipped by the
     *  backend wiring before infer/blendResidual). The bilinear frame fed
     *  to blendResidual must have the SAME dimensions as the AI output
     *  (x2 model => residual at output resolution), or blend rejects it. */
    public interface Backend {
        boolean available();
        float[] infer(float[] rgb, int w, int h);
    }
    private float[] ema;
    // {lastNs, rampStartNs} as one volatile snapshot: freshness() runs on
    // the GL thread every frame and must not block on the blend lock
    // (a 388k-element blend holding it juddered the overlay at inference
    // cadence), nor read a torn last/ramp pair.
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
    private volatile boolean running;
    private volatile boolean accepting=false; // until start(): pre-session frames must not display ungated residual // false after stop: in-flight inference must not resurrect residual/bench
    private volatile int generation; // bumped on stop so a dying worker exits
    private Thread worker; private Runnable restartLoop; private boolean restartPending;
    public final AiBenchmark bench = new AiBenchmark();
    /** Returns a COPY: handing out the live EMA let a caller mutate/poison it
     *  (one NaN written back would stick forever) and race the next blend. */
    public synchronized float[] blendResidual(float[] ai, float[] bilinear) {
        if (!accepting) return null;
        if (ai == null || ai.length > 960*540*3 || bilinear == null || ai.length != bilinear.length
                || ai.length == 0 || ai.length % 3 != 0)
            return ema == null ? null : ema.clone();
        // Majority-NaN frame = broken backend: one finite pixel used to
        // refresh freshness while the NaN majority decayed the EMA to
        // zero at full freshness (detail silently vanishing, then
        // popping back when the backend recovered). Skip the frame
        // untouched -- before the resize rebuild below, or a broken
        // frame at a new size still wiped the old EMA -- so freshness
        // fades honestly instead (DepthEngine mirrors this).
        int finite=0, inRange=0;
        for (int i = 0; i < ai.length; i++){ if(Float.isFinite(ai[i]-bilinear[i])) finite++;
            if(ai[i]>=-0.5f&&ai[i]<=1.5f&&bilinear[i]>=-0.05f&&bilinear[i]<=1.05f) inRange++; } /*ESRGAN highlight overshoot is real; +-0.06 residual clamp bounds damage, garbage 1e30 still rejected*/
        if(finite * 100L < ai.length * 99L) /*one NaN channel (33%) passed majority gate at full freshness*/ return ema == null ? null : ema.clone();
        if(inRange * 100L < ai.length * 99L) /*finite garbage (1e30) clamped to saturated residual at full freshness*/ return ema == null ? null : ema.clone();
        boolean resized = ema == null || ema.length != ai.length;
        if (resized) ema = new float[ai.length];
        long now = System.nanoTime();
        long lastNs = freshState[0];
        long gapMs = lastNs == 0 ? PERIOD_MS : (now - lastNs) / 1_000_000L;
        // Gap past STALE_MS: freshness has partly faded, but the old
        // binary stale test (>STALE+600) treated a 400-1000 ms hiccup as
        // fresh -- EMA kept 65% of the previous scene and freshness
        // jumped e.g. 0.17 -> 1 in one inference: stale ghost pop.
        // Scale the kept EMA by the freshness actually left and continue
        // the ramp from that value, so amount is continuous at any gap.
        boolean faded = lastNs != 0 && gapMs > STALE_MS;
        float freshBefore = faded ? freshnessAt(now) : 1f;
        // EMA weight by elapsed time, not per inference: a backend slower
        // than PERIOD (inference over budget) lagged the residual further
        // behind the walking scene every frame. Nominal cadence = EMA.
        float steps = Math.max(0.25f, Math.min(4f, gapMs / (float) PERIOD_MS));
        float alpha = (resized&&lastNs!=0) ? 1f : resized ? EMA : 1f - (float) Math.pow(1f - EMA, steps); // resized EMA rebuilt from zero: EMA weight + freshness restart dipped detail to ~0.35x on capture-scale change
        for (int i = 0; i < ai.length; i++) {
            float diff=ai[i]-bilinear[i]; if(!Float.isFinite(diff)) diff=0f;
            float r = Math.max(-CLAMP, Math.min(CLAMP, diff));
            float prev = faded ? ema[i] * freshBefore : ema[i];
            ema[i] = prev + (r - prev) * alpha;
        }
        // Ramp in over 600 ms after first/resized frame (was a 0->1 pop
        // of the restarted residual); after a faded gap continue the
        // ramp from freshBefore instead of restarting or jumping to 1.
        if (lastNs == 0) publishFresh(now, now);
        else if (resized) publishFresh(now, now - (long) (Math.min(freshnessAt(now),0.35f) * 600_000_000f)); // resized EMA is new data (alpha=1): full-freshness continuation popped it in one inference; cap ramp restart at 0.35
        else if (faded) publishFresh(now, now - (long) (freshBefore * 600_000_000f));
        else publishFresh(now, freshState[1]);
        return ema.clone();
    }
    /** Encode current EMA residual as RGBA bytes for glTexImage2D (w*h*4),
     *  BOTTOM row first (see class row-order contract).
     *  Returns null if no residual yet or size mismatch. Alpha=255. */
    public synchronized byte[] encodeResidualRgba(int w, int h) {
        if (ema == null || w <= 0 || h <= 0 || w > 1920 || h > 1920
                || ema.length != w * h * 3) return null;
        byte[] out = new byte[w * h * 4];
        float scale = 255f / (2f * CLAMP);
        for (int row = 0; row < h; row++) {
            int i = (h - 1 - row) * w * 3, j = row * w * 4; // flip rows
            for (int x = 0; x < w; x++, i += 3, j += 4) {
                out[j]   = enc(ema[i], scale);
                out[j+1] = enc(ema[i+1], scale);
                out[j+2] = enc(ema[i+2], scale);
                out[j+3] = (byte) 255;
            }
        }
        return out;
    }
    private static byte enc(float r, float scale) {
        if(!Float.isFinite(r)) return (byte)128; int v = Math.round(127.5f + r * scale);
        return (byte) Math.max(0, Math.min(255, v));
    }
    /** 1 = fresh, decays to 0 when stale so shader detail fades, never pops.
     *  Monotonic clock: a wall-clock change used to freeze freshness at 1. */
    public float freshness() { // lock-free snapshot read (GL thread)
        return freshnessAt(System.nanoTime());
    }
    /** inferenceLoop = ONE inference step; it must throw (not return quietly)
     *  when the backend is unavailable, or the benchmark records ~0 ms and
     *  the gate can pass on work that never happened. Calling start while
     *  already running is a no-op (the first loop keeps running). */
    public synchronized void start(Runnable inferenceLoop) {
        if (inferenceLoop == null) return;
        if (running) { // restart queued behind a dying worker: newest loop wins
            if (restartPending) restartLoop = inferenceLoop;
            return; }
        running = true; accepting = false; /*until spawn: queued restart must not accept dying worker frames*/
        // New session: never inherit the previous scene's residual or its
        // freshness (an in-flight inference from before stop() may also
        // have blended after stop). Detail ramps in from neutral instead
        // of popping a stale ghost at full freshness.
        ema = null; publishFresh(0, 0); bench.resetKeepBaseline();
        if (worker != null && worker.isAlive()) {
            // Previous worker is still finishing an (uninterruptible) native
            // inference after stop(): queue the restart for when it exits
            // instead of running two inference threads at once.
            restartPending = true; restartLoop = inferenceLoop; return;
        }
        spawn(inferenceLoop);
    }
    private void spawn(Runnable loop) { accepting = true; // caller holds the lock
        final int gen = ++generation;
        worker = new Thread(() -> runLoop(loop, gen), "aigfx-esrgan");
        worker.setDaemon(true);
        worker.setPriority(Thread.MIN_PRIORITY + 1);
        try { worker.start(); }
        catch (Throwable e) { // OOM/native thread limit: do not leave running=true with no worker, or every later start() no-ops forever
            worker = null; running = false; accepting = false; restartPending = false; restartLoop = null; }
    }
    private void runLoop(Runnable loop, int gen) {
        int failures = 0;
        try {
            while (running && gen == generation) {
                long t0 = System.nanoTime();
                try {
                    loop.run();
                    long elapsedNs = System.nanoTime() - t0;
                    long elapsedMs = elapsedNs / 1_000_000L;
                    // ceil for the benchmark: truncating recorded a
                    // 150.9 ms inference as 150 and passed the p95 budget
                    // it actually exceeded. Never under-report vs a gate.
                    if(running && gen == generation) bench.recordInferenceMs((elapsedNs + 999_999L) / 1_000_000L);
                    failures = 0;
                    // Fixed PERIOD cadence, not inference+120 ms: at the
                    // 150 ms budget the old sleep made it 3.7 Hz with a
                    // 420 ms gap > STALE_MS, so detail faded every cycle.
                    long sleep = PERIOD_MS - elapsedMs;
                    if (sleep > 0) Thread.sleep(sleep);
                } catch (InterruptedException e) {
                    if (!running || gen != generation) break;
                    // backend threw InterruptedException itself: back off
                    // like a failure, never hot-loop
                    failures++;
                    try { Thread.sleep(Math.min(8000L, 500L << Math.min(failures, 4))); }
                    catch (InterruptedException e2) { if (!running || gen != generation) break; }
                } catch (Throwable t) {
                    android.util.Log.e("aigfx", "ai detail", t);
                    // Back off a permanently broken backend instead of
                    // logging + waking every 500 ms for the whole session.
                    long backoff = Math.min(8000L, 500L << Math.min(++failures, 4));
                    try { Thread.sleep(backoff); }
                    catch (InterruptedException e) {
                        if (!running || gen != generation) break;
                    }
                }
            }
        } finally {
            synchronized (this) {
                if (worker == Thread.currentThread()) worker = null;
                if (restartPending && running && restartLoop != null) {
                    Runnable next = restartLoop;
                    restartPending = false; restartLoop = null;
                    // Reset AGAIN here, not only in start(): the dying
                    // worker's in-flight inference can blendResidual (and
                    // record bench samples) after start() queued the
                    // restart, leaking the previous scene's residual at
                    // full freshness into the new session.
                    ema = null; publishFresh(0, 0); bench.resetKeepBaseline();
                    spawn(next);
                } else { restartPending = false; restartLoop = null; }
            }
        }
    }
    public synchronized void stop() {
        running = false; accepting = false; generation++;
        restartPending = false; restartLoop = null;
        // Clear residual/bench like DepthEngine.reset: retained EMA could
        // reshow the previous scene at partial freshness on quick reattach.
        ema = null; publishFresh(0, 0); bench.reset();
        if (worker != null) worker.interrupt();
        // worker ref is cleared by the thread itself in runLoop's finally:
        // nulling it here let start() spawn a second concurrent worker.
    }
}
