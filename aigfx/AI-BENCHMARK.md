# AI routes — benchmark design (free, on-device)

Goal: DLSS5-like stable enhancement for Silver Palace first. Exact DLSS 5 is
NVIDIA-proprietary, engine-integrated, RTX-only — impossible 1:1 on phone.
These are the closest free routes, in order. **No model ships until measured
on Muhammad's POCO X7 Pro** (FPS, heat after 10 min, flicker while running).

## 1. Real-ESRGAN async detail residual (neural detail)
- Model: realesr-animevideov3 x2 (~1.2 MB, BSD-3) via NCNN Vulkan, or TFLite
  conversion. Full-frame 1080p60 is too heavy; design instead:
  - Run on a 480p downscale at 5–10 Hz on a background thread.
  - Upscale result, take only the high-frequency residual
    (AI result − bilinear result), clamp to ±0.06, EMA-blend over time.
  - Add residual in the enhance shader as a texture. If AI stalls, residual
    fades to zero — shader path alone keeps working, no flicker/disappear.
- Acceptance: ≥30 FPS overlay, residual invisible as shimmer while running,
  battery/heat acceptable over 10 min Silver Palace.

## 2. MiDaS depth (fog / darkening today)
- Model: MiDaS Small (MIT) TFLite/NCNN, 256px input, 8 Hz cadence in code
  (`DepthEngine.PERIOD_MS=120`).
- Relative depth needs per-frame scale/shift alignment + EMA, else pulsing.
- Uses today: depth fog + near darkening only. Puddle/contact-shadow/DoF
  uses are future work, not implemented.
- Acceptance: no depth pulsing on static scene; ground mask matches road.

## 3. Segmentation protection (characters / HUD)
- Model: MediaPipe Selfie Segmenter (Apache-2.0, ~0.25 MB) — person mask.
  Game characters are not selfies, so expect partial masks; treat as
  protection hint only (less sharpen/saturation on skin-like regions),
  never as hard cutout. HUD protection via static-region detection instead:
  edge pixels whose static age saturates (~0.6 s) = HUD, enhancement fades
  there (implemented in the temporal/CAS passes).
- Acceptance: faces not orange/oversharpened; HUD text stays crisp, no bloom.

## Order of work
1. HUD static-region protection (shader-only, no model) — next.
2. Real-ESRGAN residual prototype behind a panel toggle, measured on phone.
3. MiDaS depth only if 1–2 pass heat/FPS budget.
