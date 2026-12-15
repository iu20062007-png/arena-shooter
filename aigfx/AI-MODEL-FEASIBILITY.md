# Free AI model embed feasibility — Real-ESRGAN / MiDaS (2026-12-15)

Scope of this pass: research + local stub/integration only. **No model was
downloaded, no dependency added, no APK built, nothing pushed.** Verdict up
front: **Real-ESRGAN small via ncnn is feasible as a later, gated step;
MiDaS "Small" is not small (17–33 MB) and is deferred.** The shader path
remains the product; AI slots now exist end-to-end (engines → encoded
textures → shader) with honest "not bundled" status in the panel.

## What exists in code now (this pass)

- `AiModels.java` — pure-Java specs for both models (asset paths, sizes,
  licenses, input dims, cadence, p95 budgets) + `probe()` status logic +
  honest Arabic panel text. No download/load code anywhere.
- `AiBenchmark.java` — pure-Java phone gates: ≥30 samples, inference p95
  within budget, overlay min FPS ≥30, thermal factor never below 0.65.
- `AiDetailEngine` — residual clamp/EMA/freshness (existing) **plus**
  `Backend` seam, benchmark recording, and `encodeResidualRgba()`.
  Bug fixed: residual texture was zero-filled and shader added it raw;
  signed residual in an unsigned texture needs mid-grey neutral.
  Encoding: byte = 127.5 + r·255/(2·0.06); shader `(tex-0.5)*0.12*amt`,
  amount also scaled by `freshness()` so stale AI fades, never pops.
- `DepthEngine` — alignment/EMA (existing) **plus** first-frame priming
  (was ramping in from black = fog pulse on start), `encodeDepthRgba()`,
  `Backend` seam, `reset()`.
- `EnhanceView` — `uDetail` decode fixed, new `uDepthTex`/`uDepthModel`
  slot (default 0 = height+luminance proxy only), neutral-grey slot
  textures with clamp wrapping, guarded `uploadDetailResidual/uploadDepth`
  (queueEvent to GL thread, ≤1920px, exact-length check).
- `CaptureService` — panel probes `assets/models/` and prints per-model
  status; today both read «غير مضمّن بعد — الشيدر وحده شغال».
- `assets/models/NOTICE.txt` — attribution + rules for adding model files.

## Model facts (researched 2026-12-15)

### Real-ESRGAN realesr-animevideov3 x2 — FEASIBLE, gated
- SRVGGNetCompact, ncnn fp16 `.param+.bin` pair = **1.2 MB** (x2/x3/x4 same
  size); general `realesrgan-x4plus` RRDBNet is 33.4 MB — do not use.
  Input 0..1 RGB, blobs `data`→`output`, 10px replicated border per tile.
  Source: https://huggingface.co/edgetools/realesrgan (mirror of upstream
  xinntao/Real-ESRGAN release v0.2.5.0 ncnn weights).
- License **BSD-3-Clause** (weights + code), attribution required.
- Runtime **ncnn** (Tencent, BSD-3, no third-party deps, Vulkan compute,
  Android prebuilts per ABI). Library itself is small (<700 KB claimed,
  realistically a few MB linked arm64 with Vulkan), **but** the prebuilt
  dev package is ~40–60 MB compressed and integration needs NDK/CMake/JNI
  in the GitHub build — a build-system change, not a dependency line.
  Sources: https://pypi.org/project/ncnn/1.0.20260114/ ,
  https://deepwiki.com/nihui/ncnn-android-ppocrv5/2.1-prerequisites-and-installation
- Caveats: trained for **anime video**; on realistic 3D game frames it can
  over-smooth/paint. The clamped-residual design (±0.06, EMA, freshness
  fade) bounds visible damage. Real-CUGAN up2x-conservative (MIT, ~2.6 MB
  fp16) is the fallback candidate if animevideov3 looks wrong on games:
  https://huggingface.co/quantum-suite/Real-CUGAN-MLX
- Tiny classic SR (ESPCN ~21k params / FSRCNN ~13k) would be ~100 KB but
  no clearly-licensed deployable export was found; not worth training.
  XLSR TFLite is 115 KB fp32 / 45.6 KB w8a8 (Qualcomm AI Hub terms need
  checking before any use): https://huggingface.co/qualcomm/XLSR

### MiDaS v2.1 Small — DEFERRED (size/heat vs payoff)
- "Small" = 16.6M params: **~63 MB fp32 / ~33 MB fp16 / ~17 MB int8**
  TFLite. Input 1×256×256×3 float ImageNet-normalized, output 256×256
  relative inverse depth (near=bright). Weights MIT (Intel ISL),
  EfficientNet-Lite3 backbone Apache-2.0.
  Sources: https://huggingface.co/litert-community/MiDaS-small ,
  https://huggingface.co/qualcomm/Midas-V2 ,
  https://huggingface.co/nxp/midas-v2-imx
- Reported latency varies wildly by runtime/device (1–3 ms best-case
  LiteRT GPU on Pixel 8a vs ~93 ms CPU on a flagship; ~20 ms classic GPU
  delegate). POCO X7 Pro (Dimensity 8400 Ultra) is unmeasured —
  assume tens of ms and real heat next to a running game + overlay.
- Runtime cost: bundled LiteRT ≈ **+8 MB per ABI**; LiteRT in Google Play
  services (`play-services-litert`) ≈ +0 MB but adds a Play-services
  dependency and availability risk. NNAPI is deprecated (Android 15+).
  Sources: https://developers.google.com/edge/litert/migration ,
  https://developers.googleblog.com/smaller-apps-and-faster-gpu-inference-with-litert-in-google-play-services
- Depth Anything V2 Small is no better: 27.7 MB int8 / 99.5 MB fp32,
  Apache-2.0 (Small only; Base/Large CC-BY-NC — never use those).
  Source: https://huggingface.co/litert-community/depth-anything-v2-small/blob/main/README.md
- Payoff today is fog/contact-shadow quality only. Not worth +17–41 MB
  APK and heat until ESRGAN residual proves the async-AI budget on phone.

## Why not full-frame / per-frame AI
Overlay already renders every frame over a running game on a mid-range
SoC. Full-frame 1080p SR or 60 Hz depth would fight the game for GPU,
heat-throttle, and flicker. The only sane shape is the existing design:
downscaled input, 5–10 Hz background inference, clamped/EMA-blended
residual or depth, freshness fade to the shader-only look. Any backend
must also solve frame readback: the capture SurfaceTexture is GL-only
today, so a backend needs a downscale FBO + `glReadPixels` (or PBO) at
480×270 / 256×256 — budgeted, async, never on the render thread's
critical path. Texture row orientation vs `vUv` must be verified on
phone (flip check) before `depthModelAmt`/detail amount go above 0.

## Gated plan (each step needs Muhammad's go-ahead; free only)
1. **Now (done locally):** stubs/slots/status/benchmark gates. No size,
   heat, or behaviour change; panel tells the truth.
2. **ESRGAN prototype (separate approval):** GitHub Actions fetches pinned
   ncnn Android-Vulkan prebuilt + the 1.2 MB model pair (record SHA-256
   here + license text in NOTICE), NDK/JNI backend behind
   `AiDetailEngine.Backend`, arm64-v8a only, readback FBO, panel toggle
   default OFF. Expected APK growth: model 1.2 MB + native lib a few MB.
3. **Phone benchmark:** Silver Palace 10 min, `AiBenchmark.passes(ESRGAN)`
   (p95 ≤150 ms @ ~6 Hz fixed-period, overlay ≥30 FPS, no thermal collapse) + human
   flicker/quality judgement while running. Fail = stays off/removed.
4. **MiDaS only if step 3 passes with headroom:** int8 model + Play-
   services LiteRT first (zero APK growth), `depthModelAmt` ramped in
   slowly; re-benchmark heat. Fail = proxy stays, honestly labelled.

## Risks / honesty rules
- Never label proxy/residual-off states as "AI working" in UI or README.
- Anime-trained SR on realistic games may look painted — residual clamp
  is the seatbelt; quality verdict is Muhammad's on his phone.
- Vulkan contention: ncnn Vulkan + game + GLES overlay share one GPU;
  CPU ncnn fallback must exist if Vulkan stalls or black-frames.
- All routes free + permissive licenses (BSD-3/MIT/Apache-2.0) with
  attribution; no NC-licensed weights, no paid services, no downloads
  on the phone at runtime (models bundled at build time or not at all).
