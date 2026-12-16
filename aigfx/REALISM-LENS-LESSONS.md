# دروس من Realism Lens (2026-12-16)

Muhammad tested our v18: «لعبه تتوقف عن عمل حرفيا بس افعله يتوقف كل شي و باقي
تحسينات زفت ماتغير شي», then sent the realism-lens APK and ordered «تعلم من هذا».
Studied its source (realism-lens_1_oe55.zip). Architecture/method lessons only —
no code copied; v19 implements these in our own code.

## What realism-lens does differently

- **Capture**: Android 14+ `createConfigForUserChoice()` — user picks ONE app
  (the game). The overlay is never in the captured frame, so no feedback loop
  and no FLAG_SECURE needed. Whole-screen capture decays to black; a tiny
  32x18 brightness meter (read every 20 frames) detects that, hides the
  overlay, and stops after 3 repeats with an honest toast.
- **Overlay alpha**: fixed 0.79 (Android 12+ touch-obscuring cap is 0.8),
  alpha 0 until the first finished frame, then straight to 0.79. No alpha
  escalation state machine, no alpha compensation — the grade itself is
  strong enough to read through 0.79.
- **Resolution**: capture at 75% default (100/75/50 user choice). Scene copy
  at capture size. Bloom chain at 1/4, 1/8, 1/16 of capture size. Only the
  final composite runs at full output resolution.
- **Passes/fetches**: copy (1 fetch @ cap px) + 3 downsamples + 6 separable
  9-tap blurs + 2 streak blurs, all on tiny targets + composite ~13-18
  fetches/output px (sharpen near+far rings, 3 bloom levels, streak, mirror
  reflection 3). Total ≈ 18 fetches per output pixel.
- **Thread/pacing**: one private GL HandlerThread; frame-available coalesced
  with an AtomicBoolean (never queues a backlog); always `updateTexImage()`
  even when hidden so capture never stalls; hidden = copy + meter only;
  eglSwapInterval(1). No settling redraws, no governor, no temporal history.
- **Visible by default**: master 100, saturation ~1.24x, contrast, clarity
  sharpen+local contrast, bloom 0.5 with gain 2.6, vignette, warm grade.
  Reflection default OFF (opt-in), so the default look is grade+bloom.
- **Bubble/panel**: tap = on/off toggle (instant A/B compare), drag = move,
  long-press = small panel (strength, capture quality, presets, stop),
  panel auto-closes after 9 s. Bubble hides when the game is not visible
  (captured-content visibility callback).

## Why our v18 froze everything and showed nothing

- Three passes (enhance, temporal, CAS) ALL at full surface resolution
  2712x1220 = 3.31 Mpx, enhance shader ~131 fetches/px in HQ wet mode:
  ~434M fetches/frame before temporal/CAS, at up to 120 Hz capture.
  The overlay alone saturates the GPU; the game and system compositor
  starve — «يتوقف كل شي». Capture scale 85% did not help: FBOs and
  viewports were surface-sized regardless.
- Governor started at HQ and needed dwell time to step down; by then the
  phone was already frozen/thermal-throttling.
- Probe readback every 750 ms, settling redraws, alpha-escalation and
  gating state machines (56 rounds of them) could keep alpha low/hidden,
  so even when frames drew, the effect was diluted to invisibility.

## v19 redesign (performance-first, our own implementation)

- Lean pipeline: grade copy at capture res (default 50%), one small
  bright-pass/blur target at capture/4, one composite at output res.
  ~14 fetches/output px total — roughly 10x less GPU work than v18.
- Frame pacing: coalesced frame-available, draw at most ~60/s, always
  latch the newest captured frame; hidden/off = latch + meter only.
- Alpha: 0 until first frame, then fixed 0.79; no escalation, no
  compensation, strong visible grade at defaults.
- Black-capture meter 32x18 every 20 frames; hide + honest stop.
- Bubble tap = panel, long-press = stop, drag = move; compare toggle in
  panel (alpha 0) for instant before/after.
- Keep: theme, presets, sliders/prefs, fixed signing key, honest wording
  (AI models not bundled, not real DLSS).

## v19 verdict + v20 (2026-12-16)
v19 still froze everything; screenshot showed wet mirror copying the
logo/UI and bubble at 56fps (our draw counter — our loop ran while the
game/touch was stuck, so not GPU saturation; our load was ~54% of RL's).
Proven from code: black-meter rescue was dead (metered graded scene;
shadow lift floors black at ~0.026 luma vs 0.006 threshold), GLSurfaceView
+ frame callbacks on main thread + full-res composite, wet on by default
mirroring UI, panel ~700dp tall vs ~443dp landscape height with its
window always added GONE.
v20 (our own structure): plain SurfaceView + private EGL/GL thread,
frame callbacks on GL thread, drop-if-behind + ~60/s pacing, composite
into capture-sized overlay buffer (SF upscales, ~6.4 fetches/output px
vs RL ~20.7), raw-capture meter every 90 frames, reflection off by
default and strictly masked when enabled, compact two-column panel
(~330dp, close/stop pinned top, window added only while open), stall
watchdog hides overlay instead of freezing the game.
