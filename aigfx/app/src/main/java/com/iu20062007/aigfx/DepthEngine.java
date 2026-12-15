package com.iu20062007.aigfx;
/** MiDaS depth route (MIT, free): relative depth at 10-15 Hz, 256px input.
 *  Per-frame scale/shift alignment + EMA are mandatory or depth pulses.
 *  Uses: aerial fog, contact shadows, puddle reflections on near flat ground.
 *  Until benchmarked on the phone, EnhanceView uses a height+luminance depth
 *  proxy in-shader (labelled honestly in panel). Alignment/EMA logic here is
 *  real and ready for the model output. */
public class DepthEngine {
    private float[] ema; private float scale = 1f, shift = 0f;
    public synchronized float[] alignAndSmooth(float[] depth) {
        if (depth == null || depth.length == 0) return ema;
        float mn = Float.MAX_VALUE, mx = -Float.MAX_VALUE;
        for (float v : depth) { if (v < mn) mn = v; if (v > mx) mx = v; }
        float range = Math.max(1e-4f, mx - mn);
        float targetScale = 1f / range, targetShift = -mn / range;
        scale += (targetScale - scale) * 0.2f;   // slow alignment = no pulsing
        shift += (targetShift - shift) * 0.2f;
        if (ema == null || ema.length != depth.length) ema = new float[depth.length];
        for (int i = 0; i < depth.length; i++) {
            float v = Math.max(0f, Math.min(1f, depth[i] * scale + shift));
            ema[i] += (v - ema[i]) * 0.3f;
        }
        return ema;
    }
}
