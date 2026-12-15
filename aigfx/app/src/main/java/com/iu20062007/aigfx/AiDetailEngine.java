package com.iu20062007.aigfx;
/** Real-ESRGAN async detail-residual engine (free route, BSD-3 model).
 *  Design: run realesr-animevideov3 x2 via NCNN Vulkan on a 480p downscale at
 *  5-10 Hz on a background thread; upload ONLY the high-frequency residual
 *  (AI - bilinear), clamped, EMA-blended, into EnhanceView's uDetail texture.
 *  If inference stalls, residual fades to zero so enhancement never flickers
 *  or disappears. Model is NOT bundled until benchmarked on the phone
 *  (FPS/heat/flicker) - see AI-BENCHMARK.md. This class implements the
 *  scheduling/clamp/EMA/fade logic so the model drops in without shader changes. */
public class AiDetailEngine {
    public static final float CLAMP = 0.06f;      // max residual per channel
    public static final float EMA = 0.35f;        // temporal smoothing (anti-flicker)
    public static final long STALE_MS = 400;      // fade out if no fresh result
    private float[] ema; private long lastMs; private volatile boolean running;
    private Thread worker;
    public synchronized float[] blendResidual(float[] ai, float[] bilinear) {
        if (ai == null || bilinear == null || ai.length != bilinear.length) return ema;
        if (ema == null || ema.length != ai.length) ema = new float[ai.length];
        for (int i = 0; i < ai.length; i++) {
            float r = Math.max(-CLAMP, Math.min(CLAMP, ai[i] - bilinear[i]));
            ema[i] += (r - ema[i]) * EMA;
        }
        lastMs = System.currentTimeMillis();
        return ema;
    }
    /** 1 = fresh, decays to 0 when stale so shader detail fades, never pops. */
    public float freshness() {
        long age = System.currentTimeMillis() - lastMs;
        return age <= STALE_MS ? 1f : Math.max(0f, 1f - (age - STALE_MS) / 600f);
    }
    public void start(Runnable inferenceLoop) {
        if (running) return; running = true;
        worker = new Thread(() -> { while (running) { try { inferenceLoop.run(); Thread.sleep(120); }
            catch (InterruptedException e) { return; } catch (Throwable t) { android.util.Log.e("aigfx","ai detail",t); } } }, "aigfx-esrgan");
        worker.setPriority(Thread.MIN_PRIORITY + 1); worker.start();
    }
    public void stop() { running = false; if (worker != null) worker.interrupt(); }
}
