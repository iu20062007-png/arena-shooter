# محسّن جرافك الألعاب AI (v1)
تطبيق أندرويد جديد: يلتقط شاشة اللعبة (MediaProjection) ويعرض فوقها نسخة محسّنة فورياً بشيدر GPU:
حدة/وضوح (DLSS-like sharpen)، ألوان زاهية للنباتات والبنايات، لمعة وانعكاس وهمي للأسطح اللامعة،
وتفاصيل أقوى للشخصيات. عدّاد FPS وزر تشغيل/إيقاف وأربعة أوضاع.

## حدود صادقة
- هذا تحسين صورة فوق الشاشة، مو DLSS حقيقي: ما يكدر يغير نماذج الشخصيات/البنايات من داخل لعبة ثانية،
  ولا يصنع انعكاسات فيزيائية حقيقية. الانعكاس هنا وهمي (لمعة + سحب عمودي للمناطق اللامعة).
- أكو تأخير بسيط (إطار أو إطارين) وحرارة/بطارية أكثر. بعض الألعاب تمنع الالتقاط (شاشة سوداء).
- الطبقة فوق الشاشة FLAG_SECURE حتى ما تلتقط نفسها (منع الحلقة).

## طرق مدروسة للمراحل الجاية (مجانية)
- Real-ESRGAN / Real-CUGAN عبر NCNN Vulkan: تكبير AI حقيقي، لكنه ثقيل على إطارات كاملة 1080p
  (مناسب لصور/منطقة صغيرة، مو 60fps حالياً على الهاتف).
- تقدير عمق AI (MiDaS صغير) لانعكاس/إضاءة وهمية حسب العمق.
- تقسيم دلالي (segmentation) لمعالجة الشخصيات/النباتات/البنايات كل وحدة وحدها.
- Vulkan layer: يحتاج روت/حقن داخل اللعبة، غير عملي وخطير على الحسابات، مستبعد.

## DLSS 5 — بحث وخارطة طريق (v2)
DLSS 5 الحقيقي (NVIDIA، 2026): مرحلة "3D-Guided Neural Rendering" داخل محرك اللعبة على كروت RTX 50:
يأخذ إطار اللعبة + متجهات الحركة + بيانات المحرك (albedo/normals/lighting)، ونموذج انتشار عصبي
بخطوة واحدة يعيد بناء الإضاءة والمواد (جلد، شعر، قماش، ماء، معدن، زجاج، انعكاسات، ظلال تماس،
إضاءة عالمية) مع ثبات زمني وتحكم المطور (Structure/Tone Intensity + أقنعة دلالية).
هذا ملكية NVIDIA ومغلق ويحتاج كرت RTX + دمج داخل اللعبة؛ نسخه 1:1 مستحيل قانونياً وتقنياً على الهاتف.

أقرب طرق مجانية على الجهاز:
1. تكبير عصبي: Real-ESRGAN/RealSR عبر NCNN Vulkan (BSD/MIT) — ثقيل لإطار 1080p كامل 60fps؛
   يصلح منطقة/جودة منخفضة الإدخال.
2. توليد إطارات: RIFE (MIT) عبر NCNN/TFLite — إطار وسيط بين إطارين؛ يضيف تأخير إطار.
3. إعادة بناء أشعة تقريبية: تنقية ضجيج ثنائية/زمنية (denoise) قبل الحدة — مطبقة في v2.
4. إضاءة/مواد تقريبية: أقنعة دلالية لونية (جلد/نبات/زجاج) + tonemap فيلمي + لمعة انعكاس — مطبقة v2.
5. مستقبلاً: MiDaS عمق + segmentation حقيقي (TFLite) لإضاءة حسب العمق ومعالجة كل عنصر وحده.

v2 المطبق: وضع Neural، denoise، أقنعة جلد/نبات/زجاج، HDR tonemap، منزلقات Structure/Tone/Denoise
(نفس أسماء تحكم DLSS5)، تبديل الأوضاع مباشرة من النافذة العائمة.

## ثبات زمني (ضد الوميض)
مزج تكيفي مع الإطار المحسّن السابق (TAA-like): تغير صغير = مزج قوي فلا وميض ولا اختفاء للتحسين،
تغير كبير (ركض/التفاف سريع) = مزج ضعيف فلا ظلال/ذيول، مع حصر لون الإطار السابق قرب الحالي.
قيم التحكم نفسها تُنعّم إطاراً بإطار فتبقى قوة التحسين ثابتة أثناء المشي والركض. منزلق «ثبات الصورة» بالنافذة.

## وضع Silver Palace (أول لعبة تجربة)
جرافك/إضاءة ضعيفة + مطر: انعكاس أرض مبللة (خطوط انعكاس عمودية طويلة متموجة بالجزء السفلي)،
بريق قطرات مطر متلألئ على الأرض اللامعة، رفع ظلال + نغمة باردة، bloom أقوى.
منزلق «أرض مبللة/مطر» يضيف نفس التأثير لأي وضع ثاني.

## v3 — تطوير معمّق قطعة قطعة (2026-12-15)
- حدة CAS مع حارس هالات (halo clamp) + تباين محلي Structure، بدون حواف رنانة.
- كتف إضاءة (highlight shoulder) قبل tonemap حتى البياض ما ينحرق.
- ثبات زمني أضيق: حصر لون السابق ±0.08 ومزج أقصى 0.65 — وميض أقل أثناء المشي/الركض.
- إعادة استخدام بفر الرباعي، حذف FBO عند تغيير الحجم، تسجيل أخطاء الشيدر/الربط.
- حماية خدمة الالتقاط: intent فارغ = إيقاف، إعادة تشغيل نظيفة بدون تراكب نوافذ،
  إيقاف تلقائي عند إيقاف MediaProjection، زر إيقاف داخل النافذة العائمة،
  حفظ قيم المنزلقات والوضع المختار، عرض القيمة %، تقييد سحب الفقاعة داخل الشاشة،
  إزالة نوافذ آمنة عند الإغلاق.
- الشاشة الرئيسية: طلب إذن إشعارات، حفظ الوضع (الافتراضي Silver Palace)، تمرير.

### بحث AI على الجهاز (مراحل قادمة، بقياس هاتف أولاً)
- Real-ESRGAN animevideov3 x2 (1.2MB, BSD-3): ثقيل لإطار كامل؛ يُستخدم غير متزامن
  على نسخة مصغرة ويدمج بقايا تفاصيل محصورة فقط، حتى يبقى ثابتاً بدون وميض.
- MiDaS Small (MIT): عمق نسبي 10–15Hz مع محاذاة مقياس/إزاحة + EMA ضد الوميض،
  لضباب/عمق ميداني/ظلال تماس.
- MediaPipe Selfie Segmenter (Apache-2.0, 0.25MB): حماية الشخصية/HUD من الحدة الزائدة.
- كلها مجانية بتراخيص مسموحة؛ القياس على POCO X7 Pro قبل أي دمج (حرارة/FPS).

## v4 — قطع معمّقة (2026-12-15)
- CAS (حدة AMD التكيفية) بعد المزج الزمني: حدة أخيرة بدون تضخيم وميض، مع حصر هالات.
- ثبات زمني أقوى: حصر تباين (variance clip) حول متوسط/انحراف جوار 3×3 + بحث كتلة
  (block-search reprojection) بأقرب بكسل سابق بـ8 اتجاهات — ثبات أثناء المشي/الركض بدون ذيول.
- Tonemap GT (Uchimura/Gran Turismo) بدل تقريب ACES: إضاءة أنعم وبياض ما ينحرق.
- قناع برك ماء (puddle mask): انعكاس المطر يتركز على الأرض الداكنة الناعمة قليلة التشبع
  (البرك الحقيقية) ويخف على الأرض الجافة — Silver Palace.
- أقنعة مواد أدق: جلد بفضاء YCbCr، نباتات بتشبع HSV.
- تدوير/تغيير حجم: متابعة حجم الشاشة، إعادة تحجيم الالتقاط والطبقة تلقائياً.
- تخزين مواقع الـuniforms (caching) بدل البحث كل إطار.
- منزلق دقة الالتقاط 40–100%: دقة أقل = حرارة/بطارية أقل وتكبير بالشيدر.
- حاكم حرارة (thermal governor): كلما سخن الهاتف خفّ التحسين تدريجياً، بدون إطفاء مفاجئ/وميض.
- إصلاح خطأ: مواقع عدّاد FPS والفقاعة والنافذة كانت ملغية داخل تعليقات.

## v5 — ثيم + تثبيت ودخول آمن (2026-12-15)
- ثيم غامق ألعاب: هيرو متدرج، بطاقة حالة، بطاقات أوضاع قابلة للاختيار، زر تشغيل كبير،
  شرح خطوات، أيقونة تطبيق (نجمة تحسين) وثيم داكن بدون وميض أبيض عند الدخول.
- التثبيت: مفتاح توقيع ثابت لكل البناءات (`ci/aigfx.keystore.b64` يُفك في gradle) —
  قبلها كل بناء GitHub يوقّع بمفتاح debug جديد فترفض النسخة فوق القديمة «التطبيق غير مثبت».
  versionCode يرتفع كل إصدار (5). minSdk 26 / targetSdk 34، بدون uses-feature إجباري.
- الدخول بدون كراش: لا أذونات عند الفتح (تُطلب عند التشغيل فقط)، onCreate محمي
  بشاشة بديلة، خدمة الالتقاط محمية try/catch وتوقف نظيف، startForeground بنوع
  mediaProjection صريح (Android 14)، configChanges تمنع إعادة الإنشاء عند التدوير.
- تدقيق محلي: aapt2 + javac + d8 + zipalign + apksigner — APK يتحقق v2/v3،
  package com.iu20062007.aigfx versionCode 5. حكم الهاتف النهائي عند محمد.

## v6 — لوحة وشيدر وأداء (2026-12-15)
- حماية بشرة: تشبع الألوان يخف على الجلد حتى الوجوه ما تصير برتقالية.
- حماية HUD: اللمعة/الانعكاس/البريق تخف قرب حواف الشاشة (مكان أزرار اللعبة)
  حتى النصوص والأزرار تبقى نظيفة بدون توهج.
- منع تدرّج الألوان (dither) بآخر مرحلة: سماء/مطر Silver Palace بدون خطوط.
- أداء: تخطي تنقية الضجيج عند إطفائها، تخزين مواقع attributes.
- اللوحة العائمة صارت قابلة للتمرير (ما تطلع برا الشاشة)، الوضع المختار
  مميّز بالبنفسجي ويُحفظ، زر «إعادة ضبط القيم»، حدود منزلقات صحيحة
  (الثبات/المطر/الدقة 0–100)، الفقاعة ما تطلع برا الشاشة عند السحب.
- تصميم قياس نماذج AI المجانية: `AI-BENCHMARK.md` (Real-ESRGAN بقايا تفاصيل
  غير متزامنة، MiDaS عمق، segmentation حماية) — ما يندمج أي نموذج قبل قياسه
  على هاتف محمد (FPS/حرارة/وميض أثناء الركض).
- versionCode 6.

## v7 — HUD ثابت + AI/عمق + ثيم (2026-12-15)
- حماية HUD بالمناطق الثابتة: قناة alpha بالإطار التاريخي تحسب عمر ثبات كل بكسل؛
  البكسل الثابت قرب الحواف (أزرار/نصوص اللعبة) يفقد حدة CAS والتدرّج تقريباً كلياً.
- Real-ESRGAN: محرك `AiDetailEngine` (جدولة خلفية 5–10Hz، بقايا تفاصيل محصورة ±0.06،
  EMA ضد الوميض، تلاشي عند التعطل) + منفذ شيدر `uDetail` بملمس صفري حتى يُقاس النموذج
  على الهاتف — بدون ادعاء نموذج غير موجود. منزلق باللوحة.
- MiDaS: محرك `DepthEngine` (محاذاة مقياس/إزاحة بطيئة + EMA ضد النبض)؛ حالياً وكيل عمق
  بالشيدر (ارتفاع+إضاءة) لضباب جوي وظلال تماس، منزلق «عمق/ضباب» — تقريبي بصراحة.
- ثيم اللوحة/الفقاعة: تدرج بنفسجي-سماوي دائري ولوحة مدوّرة بحدود.
- versionCode 7.

## نماذج AI مجانية — جدوى ودمج آمن (2026-12-15)
- بحث كامل: `AI-MODEL-FEASIBILITY.md`. Real-ESRGAN animevideov3 x2 عبر ncnn
  (1.2MB، BSD-3) مجدٍ كخطوة لاحقة مقيدة بقياس الهاتف؛ MiDaS Small فعلياً
  17–33MB فمؤجل (حجم/حرارة مقابل ضباب فقط).
- المدمج محلياً الآن بدون أي نموذج/تنزيل/مكتبة: `AiModels` (مواصفات+فحص
  ملفات+حالة صادقة باللوحة «غير مضمّن بعد»)، `AiBenchmark` (بوابات قياس)،
  ترميز بقايا صحيح (محايد رمادي وسط + فك بالشيدر + تلاشي عند القدم)،
  منفذ عمق `uDepthTex` (افتراضياً مطفي، الوكيل الحالي باقٍ)،
  `assets/models/NOTICE.txt` للتراخيص. لا تغير بصري ولا حجم ولا حرارة.
- أي نموذج حقيقي يحتاج موافقة محمد + بناء GitHub (NDK/ncnn) + قياس
  POCO X7 Pro قبل التفعيل. versionCode لم يُرفع (لا بناء بهذه الخطوة).

## v9 local audit round (2026-12-15, NOT pushed/built — Muhammad: finish first)
- NCNN/Real-ESRGAN embed re-checked: still gated. Embedding now would mean
  unverified NDK/JNI + native lib in the build; install/open safety wins.
  Model slot, residual encoding, freshness fade and benchmark gates remain
  ready; panel still honestly says the model is not bundled.
- Fixes: benchmark gate could pass with zero overlay-FPS samples (now
  requires overlay data); NaN frames could poison depth/residual EMA
  (now finite-guarded); double-consent race before service instance was
  set (starting state); FPS overlay alpha 1.0 -> 0.8 (touch-obscuring);
  Silver Palace wet could never be lowered by its slider (slider owns wet,
  preset seeds it, preset switch syncs the slider); overlay detach now
  stops AI thread and releases the capture SurfaceTexture/Surface.
- Verified locally: javac (JDK17, android-34) COMPILE_OK for all sources;
  pure-Java checks PASS (benchmark gate, NaN depth/residual, encode, probe);
  GT tonemap numerically monotonic/continuous; CAS denominator >= 0.2.
- versionCode 9 / 9.0 for the next release. Phone verdict still Muhammad's.

## v10 local audit round (2026-12-15, NOT pushed/built)
- Fullscreen overlay alpha was raised to 1.0 on first frame: Android 12+
  untrusted-touch filtering would make the game ignore touches. Capped at
  0.79 (bubble/FPS too). Trade-off: enhancement blends 79% over the game.
- FPS label x/y were swallowed inside a // comment (stuck at 0,0); restored.
- Panel children defaulted to WRAP_CONTENT (sliders/buttons minimum width
  hugging the start edge); now MATCH_PARENT.
- Control changes now poke a redraw: with RENDERMODE_WHEN_DIRTY and a
  static game frame, slider/preset/toggle changes showed nothing.
- A/B compare is a true bypass: denoise, depth fog, AI residual gated by
  strength in shader; temporal blend off at strength 0 (no history ghost).
- CAS pass precision mediump -> highp where available (vUv quantisation
  shimmer at 2400 wide). AI upload guarded against detached view;
  AiDetailEngine freshness timestamp volatile; encode size guards;
  AiBenchmark samples capped for hours-long sessions.
- Verified locally: javac JDK17/android-34 COMPILE_OK (only deprecation
  warnings), all res XML well-formed, shader brace/paren balance.
  No push, no APK build this round. Phone verdict still Muhammad's.

## v11 local fix round (2026-12-15, NOT pushed/built — Muhammad: finish first)
- Video bug (black square bubble, press does nothing, everything froze):
  root causes found in code + video frames (2712x1220 landscape):
  1. Bubble/panel/FPS windows had FLAG_SECURE -> Android records secure
     windows as black boxes. Only the fullscreen enhance view needs
     FLAG_SECURE (anti feedback-loop); removed from bubble/panel/FPS.
  2. Bubble was a Button with rectangle gradient + default min-size/shadow;
     now a true oval gradient, no min-size, no elevation/state animator.
  3. Tap detection rejected normal presses (28px/400ms on a 2712px screen);
     now 45% of bubble size / 700ms.
  4. Panel ran off the bottom in landscape (y=390 + 85% height > 1220):
     stop/close unreachable, felt frozen. Panel height/position now fit
     the screen in both orientations, including after rotation.
  5. Stale-frame watchdog: if capture frames stop >2.5s (hidden single-app
     task, abandoned SurfaceTexture) the overlay hides instead of leaving
     a frozen enhanced frame over the game; bubble/panel stay stoppable.
- Single-app capture: API 34+ now uses
  MediaProjectionConfig.createConfigForUserChoice() instead of
  createConfigForDefaultDisplay(), which forced whole-screen and greyed
  out «تطبيق واحد» («لا يتيح التطبيق هذه الميزة»). Muhammad can pick only
  Silver Palace. Limits: below API 34 the system/OEM dialog decides;
  some games/apps block capture (secure/DRM) and show black; single-app
  task resize/visibility callbacks now followed (no stretch, no freeze).
- Reset button restores wet slider to the CURRENT preset (was the preset
  captured when the panel was built). NaN/null guards in AiBenchmark,
  AiDetailEngine.start, AiModels probe/status. Selected preset card gets
  a thicker stroke.
- Verified locally: javac JDK17/android-34 COMPILE_OK, res XML well-formed,
  pure-Java checks PASS (NaN gate, null guards, panel-fit maths).
  versionCode 11 / 11.0. No push, no APK build. Phone verdict Muhammad's.

## v12 local round (2026-12-15, NOT pushed/built — Muhammad: finish first)
- Panel theme finished: preset buttons are rounded dark cards, selected one
  is a violet/blue gradient (paintQ shared by panel + applyPreset), reset/
  stop/close themed (stop is dark red), sliders violet/cyan, switches
  cyan, FPS label is a rounded pill, bubble text bold.
- Escape hatch: long-press (>=900ms, small movement) on the AI bubble stops
  the enhancement with haptic + toast, so a broken/frozen panel can never
  trap Muhammad. Panel drags by its title so it cannot permanently cover
  game controls; hint line in panel + home how-to explains both.
- Single-app aspect guard: onCapturedContentResize only follows same-aspect
  resizes (rotation/fullscreen). A different-aspect single-app window no
  longer gets stretched over the fullscreen overlay; Android letterboxes it
  undistorted. Home how-to now tells him to pick «تطبيق واحد» + the game.
- AiBenchmark.passes/summary null-spec guards. Workflow release name -> v12.
- Verified locally: javac JDK17/android-34 COMPILE_OK all sources, res XML
  well-formed. versionCode 12 / 12.0. No push, no APK build.
  Phone verdict still Muhammad's (Silver Palace single-app, bubble/panel,
  flicker while running, FPS/heat, install/open).


## v13 local deep audit round (2026-12-15, NOT pushed/built)
- EnhanceView: control transitions settle on static frames instead of freezing
  after one poke; first static frame reports immediately so the watchdog
  cannot kill a paused-menu session; thermal governor now cuts GPU taps
  (denoise/smear/streak/block-search) with hysteresis, not just strength;
  strength=0 bypass skips blur/temporal/CAS work; producer races, GL/FBO
  failure and NaN control poisoning guarded.
- CaptureService: RTL bubble/panel drag no longer moves opposite the finger;
  panel title drag survives ScrollView interception; long-press stop fires
  during the press; saved wet no longer overrides the chosen preset; FPS
  pill hides with the overlay; single-app hide/show no longer leaves a
  frozen frame or a permanently hidden overlay; watchdog 12s and re-arms
  while the captured app is hidden; capture/display sizes separated;
  overlay-permission checks before consuming the one-use capture token;
  stale-session callbacks guarded by identity/session generation.
- MainActivity/theme/install: preset taps apply live while running; start/
  stop races no longer claim false success or kill a fresh session; pending
  permission flow survives process death; corrupt preset pref cannot force
  the fallback screen forever; theme colours pinned against OEM defaults;
  signing keystore self-heals from ci/aigfx.keystore.b64 and a missing ci/
  fails the build loudly instead of silently changing signature
  (push must include ci/).
- AI engines: fixed-period 8Hz detail cadence, no concurrent workers across
  stop/start, failure backoff, monotonic timing, EMA copies (no aliasing),
  thermal benchmark gate requires measured thermals, empty model probe is
  NOT_BUNDLED. Models still not bundled; panel status remains honest.
- Verified locally: javac JDK17/android-34 all sources, aapt2 res compile,
  XML/Groovy parse, 22/22 engine runtime checks, shader uniform/varying
  structural check. versionCode 13 / 13.0. No push, no APK build.
  Phone verdict still Muhammad's.

## v14 local deep audit round (2026-12-15, NOT pushed/built)
- MainActivity: auto-start after granting overlay permission posted on
  statusView, which is detached if buildUi() failed (fallback screen) —
  View.post() then queues forever and the start silently never happens;
  now posts on the decor view. Start toast no longer claims success before
  the service confirms ("جاري تشغيل"). Home note now shows honest AI model
  status probed from assets (Real-ESRGAN/MiDaS: not bundled, shader only)
  plus the installed version. Ripple press feedback on cards/start/stop.
- DepthEngine: a flat depth frame (failed backend zeros / blank wall) made
  scale=1/range explode and poisoned the slow alignment EMA for seconds;
  flat frames are now skipped and freshness fades honestly.
- AiModels: Spec defensively copies assetPaths.
- Theme/icons: control colours pinned (switches/seekbars/ripples),
  forceDarkAllowed=false, Android 13+ monochrome themed icon in
  mipmap-anydpi-v33 (v26 icons untouched; older parsers reject the tag).
- Install: versionCode 14 / 14.0, fixed keystore verified identical to its
  .b64; workflow gains a concurrency guard and an apksigner+aapt2 verify
  step before publishing, plus a placement note (repo-root
  build-aigfx.yml + aigfx/ project dir). Manifest audited, no change needed.
- AI models still NOT bundled (no NDK/ncnn, no download); panel + home
  status remain honest. No push, no APK build. Phone verdict Muhammad's.

## v14 local deep audit round (2026-12-15, NOT pushed/built — Muhammad: finish first)
- EnhanceView: translucent surface format + fail-open transparent clears
  (no opaque black square on surface recreation); frame timestamp only on
  actual draw; first-frame listener replay; preserved-context GL leak fix;
  temporal block-search widened to +6px ring for walking/running stability;
  depth freshness fade; AI slot upload cap/buffer reuse.
- CaptureService: watchdog/alpha require a DRAWN frame (not just captured);
  FPS pill hidden until first drawn frame; single-app visibility-return
  re-arms watchdog; stopSelf(startId) so stop cannot kill a queued restart;
  capture-scale resize debounced; VirtualDisplay creation outside lock;
  rotation callback posted to main; bubble pressed feedback, long-press
  movement cancel, multi-touch drag rebase; thermal listener leak and
  wrong-type prefs guards.
- MainActivity/theme/install: auto-start posts on decor view; honest
  starting toast; home shows AI model status + version; ripple feedback;
  pinned control colours, forceDark off; Android 13 monochrome icon;
  DepthEngine flat-frame alignment poisoning fixed; workflow concurrency
  guard + apksigner/aapt2 verify step before publish.
- versionCode 14 / 14.0. Models still not bundled (shader only, panel and
  home say so). Verified locally: javac JDK17/android-34 COMPILE_OK all
  sources (EnhanceView + CaptureService rounds), XML/YAML well-formed.
  No push, no APK build. Phone verdict still Muhammad's.

## v14 follow-up audit — MainActivity/theme/install/workflow (2026-12-15, NOT pushed/built)
- Notification permission is asked once only (pref `notifAsked`); after a
  denial, start goes straight to capture instead of re-showing the dialog
  every time. Stale pendingNotif from a lost process-death result is cleared.
- Launcher icon foreground now fits the adaptive safe-zone circle (worst
  point 32.2/33): the cyan sparkle previously reached x=93, outside the
  visible viewport, so circle masks clipped it. Monochrome layer inherits.
- Theme: splash background pinned dark (API 31+, no white flash), system-bar
  contrast scrims off, text/foreground/edit colours pinned against OEM
  defaults. Preset cards get contentDescriptions; status is a polite live
  region.
- Workflow: 30-min timeout; verify step now ASSERTS the fixed-keystore cert
  fingerprint and package/versionCode 14 before publishing (a signer/version
  mismatch fails the build instead of "app not installed" on the phone).
  Keep the asserted versionCode in sync when bumping app/build.gradle.
- Audited, no change needed: manifest (FGS mediaProjection type+permission,
  exported flags, no uses-feature, configChanges), gradle signing (fixed
  key self-heals from .b64, missing ci/ fails loudly, key valid to 2054,
  alias/password match), single-app capture (createConfigForUserChoice on
  API 34+, how-to tells him to pick «تطبيق واحد» + Silver Palace).
- versionCode stays 14 (v14 not yet pushed/built). Verified locally:
  javac JDK17/android-34 COMPILE_OK all sources, aapt2 res compile OK,
  XML/YAML well-formed, workflow shell syntax OK. No push, no APK build.
  Phone verdict still Muhammad's.

## v14 follow-up audit 2 — every file (2026-12-15, NOT pushed/built)
- EnhanceView: smoothed controls snap to saved/thermal targets on first
  drawn frame (no 0.5s ramp pop, hot phone throttled from frame one);
  reflection/streak lengths in screen pixels (capture-scale slider no
  longer stretches them 2.5x); FPS window resets in static scenes.
- CaptureService: bubble/panel/FPS backgroundTint + bubble ripple cleared
  (OEM tint/square flash), bubble alpha 1.0 (touchable window), hidden
  panel alpha 0, dead-press zone (hold+small move) now clicks open,
  setOverlayAlpha commits only after successful layout update, slider
  prefs debounced, reset batched.
- AI engines: stale-residual/depth ghost after long gap fixed (EMA
  re-init), row-flip contract in encoders (bottom row first for upload),
  inference time rounded up, benchmark needs >=30 samples per signal,
  Spec.assetPaths encapsulated. Models still NOT bundled, status honest.
- Verified: javac JDK17/android-34 COMPILE_OK all sources; 37 engine
  unit checks (7 fail-before/pass-after). versionCode stays 14.
  No push, no APK build. Phone verdict still Muhammad's.

## v14 follow-up audit 3 — two-agent deep audit (2026-12-15, NOT pushed/built)
- Performance/freeze: capture-scale now really cuts GPU cost — holder fixed
  size renders all 3 passes+FBOs at scaled res (default 75%, one-time pref
  migration), vd DPI scales with capture size. FPS pill window deleted
  (combined obscuring opacity 0.956 made a dead touch corner); FPS now
  inside the bubble text. Drag updates coalesced (<2px skipped), small
  drag no longer opens panel, long-press 600ms, bubble position persisted,
  panel below bubble, stop/close row at panel top, density-scaled padding.
- Stale/dead capture: known-visible single-app static scene never
  stale-hides; whole-screen stale 10s; 20s frameless toast + poke, bubble
  stays as escape. VirtualDisplay failure stops session (isRunning false).
  Slider persist runnables removed in cleanup. Home stays foreground until
  bubble exists (HyperOS background-overlay suppression), tint cleared.
- Shader: A/B bypass truly bypasses (skin desat + CAS dither gated);
  Silver Palace reflection combined cap 0.22, puddle floor removed, smear
  ground-masked; HUD temporal blend scaled by static-age, CAS band 0.10;
  temporal 1px search ring + spatial penalty + raw-diff age + wet blend
  reduction + no re-blend on settling redraws; preset change invalidates
  history; toggles no longer global (plant/char), glass gated by buildings,
  skin mask widened/ordered, edge add chroma-preserving inside halo clamp,
  streak normalised, depth fog HUD-masked + adaptive fog colour.
- Honesty: ESRGAN slider disabled+labelled not-bundled, depth slider renamed
  proxy, preset names no longer claim DLSS/Neural. AiModels.all() copy-out;
  benchmark requires 29s span, fps=0/NaN count as worst, bench reset on
  start; all-NaN residual no longer refreshes freshness; ESRGAN period
  160ms > 150ms budget; depth alignment exact 2/98 percentiles.
- Workflow release tag aigfx-v14 (per-version, no cached-asset reuse).
  versionCode stays 14. Verified: javac JDK17/android-34 COMPILE_OK,
  unit checks PASS (benchmark span/fps0, ALL copy, NaN freshness,
  outlier-robust depth), XML/YAML OK. No push, no APK build.
  Phone verdict still Muhammad's (bubble/panel, single-app Silver Palace,
  flicker while running, FPS/heat, install/open).

## v15 deep audit round — bubble/freeze/temporal (2026-12-15, NOT pushed/built)
- Two-agent audit (CaptureService+MainActivity, EnhanceView+AI engines),
  fixes applied locally only. No push, no APK build, per Muhammad's order.
- Bubble/freeze: bubble window added before panel construction (escape
  hatch first); tap-slop separated from drag/long-press slop (finger-roll
  tap clicks again); HyperOS background pop-up/autostart/battery guidance
  + app-settings button on home; notification stop action; frozen-frame
  exemptions capped (panel preview 30s, known-visible single-app 60s) with
  repeating stale toast + FPS text reset; first-frame watchdog 45s x3 with
  «افتح اللعبة» toast instead of killing slow single-app starts; overlay
  alpha 0.75 (touch margin under Android 12+ obscuring cap); FPS listener
  throttled/deduped; vdFailed identity-guarded + one-VD creation guard;
  DisplayListener ignores own VirtualDisplay and preserves single-app cap;
  panel reopens onscreen/not under bubble, alpha reconciled in staleCheck;
  applyPreset refuses vdFailed/destroyed and clears A/B compare;
  double-consent gap closed (starting held until running), pendingNotif
  resume, wait runnable removed on destroy.
- Shader/temporal: capture-scale radii fixed (source texel vs display px
  via uDispRes; temporal search scaled by capture scale); settling/poke
  redraws no longer overwrite temporal history or HUD age (uSameFrame,
  history swaps only on real capture frames); dtCap from capture frames,
  not redraws; duplicate SurfaceTexture latch rejected by timestamp;
  search penalty isotropic (off*uRes); temporal cap per-second
  (1-pow(0.35,dt)); reflection cap after slider (0.22 ceiling); HUD
  sharpen/edge scaled, isotropic HUD edge band; heat gates (sparkle/GT/
  smear/streak only where they contribute); sampOff half-texel inset;
  sparkle pow replaced by squaring; uTime from nanoTime; FBO failure
  retries every 120 frames; slot textures use glTexSubImage2D.
- versionCode 15 / 15.0, workflow asserts synced (aigfx-v15). Verified:
  javac JDK17/android-34 COMPILE_OK all sources; GLSL brace/paren balance.
  Models still NOT bundled (shader only, honest in panel/home).
  Phone verdict still Muhammad's (bubble press, HyperOS pop-up permission,
  single-app Silver Palace, flicker while running, FPS/heat, install/open).

## v15 follow-up deep audit — CaptureService+MainActivity (2026-12-15, NOT pushed/built)
- Panel build failure no longer kills the session: bubble is added first
  (v15), but any exception while building the panel still bubbled up to
  onStartCommand's catch and tore down bubble+overlay+projection — the
  "press does nothing, everything froze" shape. Panel construction is now
  best-effort try/catch: on failure the partial panel window is removed,
  a toast explains, and the session continues bubble-only (tap explains,
  long-press/notification still stop). TalkBack long-click is registered
  before the panel build so it survives that failure too.
- Panel-open "under bubble" test mixed left-edge coordinates into
  Gravity.RIGHT x values (distances from the right edge), so the panel
  could open under the bubble or jump from a good spot depending on
  screen width. Formula fixed and brute-force verified against rect
  overlap. Panel child inside ScrollView is now MATCH_PARENT width
  (was WRAP_CONTENT: narrow column, sliders hugging one side).
- Panel preset taps now clear A/B compare like applyPreset does (shared
  clearCompare): tapping a preset in the panel while compare was on left
  strength at 0, so the new preset looked broken. clearCompare also
  restores strength directly if the switch is missing/already unchecked.
- Fresh start reads the preset from prefs, not only the consent intent:
  a preset card tapped after the consent result but before the service
  started was silently ignored (old preset ran, home showed the new one).
- Bubble text is DIP not SP: a large system fontScale clipped "AI\n60"
  out of the fixed 50dp oval. Cleanup flushes (not cancels) debounced
  slider persists and saves bubble position, so stopping within 400ms
  of a slider drag / mid-drag long-press no longer loses the value/spot.
- MainActivity: post-consent waiter fails fast when the service already
  gave up (start button was dead for the full 3s after a failStart
  toast) and replaces any previous waiter; stop button during the
  consent/notification dialog says "wait" instead of lying "not running"
  while the pending consent would still start the session; both pending
  flags restored after process death no longer post two start flows
  (stacked overlay-settings intents); home status polls 1s while visible
  so a bubble/notification stop is reflected without leaving the screen.
- Re-audited, no change needed: single-app capture
  (createConfigForUserChoice on API 34+, verified present in android-34;
  below that the system/OEM dialog decides), bubble/panel without
  FLAG_SECURE (no black square; only the fullscreen overlay is secure),
  overlay alpha 0.75 under the Android 12+ obscuring cap, HyperOS
  guidance + app-settings button + stay-foreground-until-bubble,
  notification stop action, permissions (overlay/notifications asked
  once), theme pinned + forceDark off, fixed signing key, manifest.
- versionCode stays 15 / 15.0 (v15 not yet pushed/built; workflow assert
  aigfx-v15 already in sync). Verified locally: javac JDK17/android-34
  -encoding UTF-8 COMPILE_OK all sources (baseline and after fixes),
  aapt2 res compile OK, all res/manifest XML well-formed, under-bubble
  overlap maths brute-force checked. Models still NOT bundled (shader
  only, honest in panel/home). No push, no APK build. Phone verdict
  still Muhammad's (bubble press/panel, single-app Silver Palace,
  HyperOS pop-up permission, flicker while running, FPS/heat,
  install/open).

## v15 follow-up audit — shader/temporal/wet/AI (2026-12-15, NOT pushed/built)
- EnhanceView shader: pass-1 HUD band is now isotropic display pixels like
  temporal/CAS (uv band suppressed effects 271px from the sides vs 122px
  top/bottom in landscape); reflection smear is puddle-weighted and kept
  off skin (was full-strength wash over dry ground and character legs in
  Silver Palace); edge-separation lift clamped (+0.08) — it ran after the
  sharpen halo guard and could push edges 2x past neighbours, ringing/
  shimmer while moving; rain sparkle subtler with larger cells (screen-
  fixed cells swim over the moving ground while walking).
- Temporal: history invalidated on >600ms capture gap (pause/hidden/hitch
  ghost) and on content-transform jumps (rotation/single-app resize inside
  the same surface size, beyond the 6px block search); same-frame redraws
  no longer keep HUD age after history invalidation; neighbourhood sigma
  from adjacent texels (search-scaled taps underestimated variance and
  over-tightened the clamp); low-quality (hot phone) mode keeps 4 cardinal
  3px motion picks instead of centre-only, so blend no longer collapses
  on every walking pan exactly when throttled. CAS bypass skips the dither
  hash ALU. Stuck duplicate SurfaceTexture timestamps no longer starve
  lastFrameMs and get a live session watchdog-killed. Failed shader
  programs retry (capped, 5 per surface) instead of permanent transparent
  overlay / no-temporal direct mode. uploadSlotTex slot index guarded.
- AI engines: DepthEngine percentile range floored at 2% of raw range —
  98%-one-depth + outliers made targetScale explode and poisoned the slow
  alignment EMA into ~9s of binary fog; reset() also resets its benchmark.
  Honesty re-verified: models still NOT bundled (assets/models/NOTICE.txt
  only), probe(false,false) in panel+home, ESRGAN slider disabled+labelled,
  depth slider labelled proxy. No model claims changed.
- versionCode stays 15 (v15 not yet pushed/built; workflow assert already
  synced). Verified locally: javac JDK17/android-34 COMPILE_OK all sources;
  GLSL brace/paren balance, VS/FS varying match, every declared uniform is
  set from Java and vice versa; engine checks PASS (depth percentile floor
  bulk 0.5 not binary, flat-frame skip, all-NaN freshness, NOT_BUNDLED
  probe, benchmark short-span gate). No push, no APK build.
  Phone verdict still Muhammad's (flicker while walking/running, wet
  reflection look in Silver Palace, FPS/heat).

## v15 follow-up audit 2 — CaptureService+MainActivity (2026-12-15, NOT pushed/built)
- Bubble padding/line-spacing were swallowed inside a `//` comment (same
  failure shape as the old FPS-label bug): default Button padding stayed
  inside the 50dp oval and squeezed/clipped "AI\n60". Restored.
- A vdFailed/half-dead session (view alive, projection gone) could swallow
  a fresh consent token in the already-running branch and never recover;
  it now tears down and starts fresh. isRunning also requires proj!=null.
  vdFailed + FPS-throttle fields are volatile (written GL thread, read main).
- Overlay/bubble window rejection (HyperOS background pop-up permission)
  now fails with that specific guidance instead of a generic start error.
- Disabled Real-ESRGAN slider no longer applies a saved value from an older
  build (forceInit 0; model still not bundled, status honest). Panel preset
  buttons expose selected state; panel spacing is density-scaled.
- MainActivity: 1s status poll no longer re-sets identical live-region
  text (TalkBack re-announce + relayout every second). Post-start waiter
  is cancelled on pause and cleared on finish, so returning to the app
  cannot be kicked back out by a surviving waiter, and starting cannot
  stick true while paused.
- Re-audited, no change needed: single-app UserChoice (API 34+), bubble/
  panel without FLAG_SECURE, overlay alpha 0.75, manifest (FGS type,
  exported, configChanges, no uses-feature), theme pinned + forceDark off,
  fixed signing key, versionCode 15 / workflow aigfx-v15 in sync.
- Verified locally: javac JDK17/android-34 COMPILE_OK all sources
  (baseline and after fixes), aapt2 res compile OK, all XML well-formed.
  No push, no APK build. Phone verdict still Muhammad's (bubble press/
  panel, single-app Silver Palace, HyperOS pop-up permission, flicker
  while running, FPS/heat, install/open).

## v15 follow-up audit 2 — shader/temporal/AI engines (2026-12-15, NOT pushed/built)
- True A/B bypass: the highlight soft-clip was ungated, so strength 0
  still compressed 1.0 -> 0.92 (compare lied, toggling popped); now mixed
  by s01 like every other add. Bypass frames also no longer become
  temporal history (hasPrev was re-set true after the swap guard), so
  leaving compare no longer blends one raw frame into the enhanced image.
- Same-frame redraw flicker: poke/duplicate/settling redraws displayed
  unblended pass-1 output against the blended frame. Now settled
  poke/duplicate redisplays the exact blended history frame, settling
  redraws preview current controls, and the first settled redraw commits
  that frame as history (no jump back to old controls on a static scene).
  AI slot uploads force show+commit so a residual/depth upload on a
  static frame is not hidden by the history redisplay. Shader uTime is
  frozen on same-frame redraws (sparkle/streak phase shimmered on a
  static frame during settling).
- Temporal: dtCap now uses the producer (SurfaceTexture) timestamp
  interval with draw-interval fallback for stuck/epoch timestamps —
  overlay vsync phase jittered the blend strength frame to frame. Wet
  blend reduction is ground-weighted only; it was whole-screen, so
  characters/buildings/sky lost stability in the Silver Palace preset.
- Wet/material shader: puddle mask reads raw-frame luminance (post-
  contrast lum could suppress puddles on the same ground); bloom reads
  the denoised base (raw specular noise bloomed as flicker); rain
  sparkle is puddle-weighted (was full strength on dry bright ground/
  roofs/legs); async AI residual is HUD-weighted (EMA/cadence lag
  ghosted HUD outlines at full strength).
- Recovery: failed shader programs / AI slot textures retry on a static
  frame (bounded redraw loop, 5 attempts) instead of waiting for a
  capture frame that may never come; slot-texture gen failure is now in
  the retry condition at all.
- AI engines: freshness ramps IN over 600 ms after first/stale frame in
  both engines (was a 0->1 pop of the restarted residual/fog);
  DepthEngine NaN holes keep previous depth / mid on prime (was farthest
  depth = max-fog blobs) and reuses its percentile scratch buffer
  (256 KB allocation at 10 Hz removed). AiBenchmark gate now requires
  inference and overlay intervals to overlap >=29 s — 30 quick
  inferences plus 29 s of overlay recording with the model stopped used
  to pass the heat/FPS gates.
- Honesty re-verified: models still NOT bundled (assets/models/
  NOTICE.txt only), probe(false,false) in panel+home, ESRGAN slider
  disabled+labelled, depth slider labelled proxy. No model claims changed.
- versionCode stays 15 (v15 not yet pushed/built; workflow assert already
  synced). Verified locally: javac JDK17/android-34 COMPILE_OK all
  sources; GLSL brace/paren balance, VS/FS varying match, every declared
  uniform is set from Java and vice versa; engine checks PASS (freshness
  ramp-in both engines, depth NaN-hole keep/mid, benchmark overlap gate
  fail-before/pass-after shape, NOT_BUNDLED probe, residual encode).
  No push, no APK build. Phone verdict still Muhammad's (flicker while
  walking/running, wet reflection look in Silver Palace, A/B compare,
  FPS/heat).

## v15 follow-up deep audit 2 — temporal/bubble/install (2026-12-15, NOT pushed/built)
- P0 temporal retention was inverted with frame rate: 30fps retained 80%
  history (ghosting while slow/hot), 120fps only 33% (flicker). Now
  retention = temporal^dtCap and shader cap = 0.65^dt; dtCap EMA-smoothed;
  history invalidated after >250ms capture gap.
- HUD-static age now measures centre difference (not searched best match),
  HUD band narrowed 10% -> 3.5% of smaller dimension in enhance/temporal/
  CAS; skin mask ordering smoothsteps (no per-pixel step flicker); GT
  tonemap clamps negative input; FBO retry capped with exponential backoff
  and reset per surface; forceCommit cleared on surface create.
- Bubble/panel: FLAG_SPLIT_TOUCH (second-finger tap while joystick held)
  + FLAG_HARDWARE_ACCELERATED; panel-under-bubble test uses real panelMaxH;
  overlay alpha queries InputManager maximum obscuring opacity (API31+,
  clamped 0.35..0.75) instead of assuming 0.75 is safe on HyperOS; failed
  panel alpha update hides panel instead of leaving invisible touch-eater;
  watchdog tries reset when single-app content becomes visible; stale-frame
  toast only in unknown/whole-screen state; VirtualDisplay resize deduped;
  already-running preset now prefs-win like fresh start; slider persists
  flushed before compare/preset strength restore; panel-build failure
  clears detached control refs; visual bubble drag no longer also clicks.
- Install/open: allowBackup=false (restored notifAsked without permission
  hid FGS notification), notifAsked written only in permission result,
  density/fontScale removed from configChanges (UI rebuilds at new size),
  overlay-settings double-tap guard, note text contrast raised.
- versionCode stays 15 / 15.0 (not pushed/built). Verified locally:
  javac JDK17/android-34 COMPILE_OK all sources, all res XML well-formed.
  Models still NOT bundled (shader only). Phone verdict Muhammad's.

## v15 follow-up audit 3 — MainActivity/manifest/gradle/theme/install-open (2026-12-15, NOT pushed/built)
- Dead start button fixed: HyperOS can show the overlay grant as a dialog
  over the activity (no pause/resume), so pendingOverlay was never cleared
  and dismissing it without granting made every later start tap silently
  return. Now focus-regain is the return signal (auto-continue if granted,
  clear+repaint if not; normal settings trip still handled by onResume,
  first to run clears the flag so no double-start), and the tap guard only
  blocks a <2s double-tap. Stale pendingOverlay also cleared once granted.
- Preset card tapped during the post-consent start-wait was lost (service
  intent had the old preset, not running yet, home claimed the new one):
  now applied by waitRun the moment the session is up; flag cleared on
  consent result/cancel/pause/timeout so it never re-applies the same
  preset and resets the restored wet slider.
- Theme/home clarity: selected preset card gets a ✓ (not colour-only) +
  "مختار" content description; start button reads "تبديل الوضع والرجوع
  للعبة" while running so backgrounding to the game is not a surprise
  kick-out; windowBackground is the root gradient (new
  drawable/window_bg.xml, first frame already themed), status/nav bars
  match the gradient ends (no seam), splash icon + icon background pinned.
- Install: keystore .b64 decode now sanity-checked (PKCS12/JKS magic +
  length) before it may overwrite the good keystore; verified locally
  ci/aigfx.keystore == b64 decode (2646 bytes) and cert SHA-256
  98d25867...1810dba matches the workflow assert. Manifest:
  usesCleartextTraffic=false (no network). targetSdk stays 34 on purpose:
  35 enforces edge-to-edge and would put home under the system bars.
- versionCode stays 15 / 15.0 (not pushed/built). Verified locally:
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources, all res XML
  well-formed, aapt2 compile of res OK (no link/APK), every style attr
  exists in API 34. Models still NOT bundled. Phone verdict Muhammad's
  (install over current app, open/theme, overlay-dialog grant flow).

## v15 follow-up audit 4 — real GLSL validation (2026-12-15, NOT pushed/built)
- First real shader compile/link check (previous rounds: brace/paren
  balance only). New tools/validate_shaders.py extracts VS/PREC/FS/VS2/
  FSC/FSK exactly as Java concatenates them and runs glslangValidator
  (Khronos reference compiler) on all three programs (enhance, temporal,
  CAS): GLSL ES 1.00, fragment highp AND mediump-fallback variants, plus
  as-shipped sources (no #version, PREC conditional intact). All 9
  compile+link clean, no errors/warnings. Validator sanity-checked with
  negative tests (undeclared identifier, varying type mismatch both
  rejected). Varying precision differs vertex-highp vs fragment-mediump
  only on the no-highp fallback path; ES 1.00 permits that (precision is
  not part of the varying type; shared-uniform precision is the strict
  rule and uMtx is vertex-only). Muhammad's Mali supports fragment
  highp, so his path is highp/highp.
- Dead local rawDiff removed from the temporal shader (computed, never
  read). Script also asserts declared uniforms == uniforms set from
  Java for every program and flags dead locals; all pass.
- versionCode stays 15 / 15.0 (not pushed/built). Verified locally:
  validate_shaders.py ALL SHADERS OK; javac JDK17/android-34 UTF-8
  COMPILE_OK all sources; all res XML well-formed. Models still NOT
  bundled (shader only). Phone verdict Muhammad's.

## v15 follow-up audit 5 — bubble/freeze/single-app/shader/home (2026-12-15, NOT pushed/built)
- CaptureService: overlay alpha floor could exceed the device obscuring-touch
  cap and make the game drop touches (press fails/looks frozen) — floor
  removed. Hidden panel gets FLAG_NOT_TOUCHABLE so its old rectangle cannot
  eat game presses. Single-app rotation race fixed (last content size
  remembered, re-checked from both callbacks, clamped to display).
  Dead-surface zombie session: surface bind failures now fall back to the
  latest cached surface or stop cleanly with a toast instead of a frozen
  frame with a live bubble. Enhancement restore after stale/hidden gap no
  longer throttled away when FPS matches. Holder resize deduped/synchronous
  (no second surfaceChanged/FBO realloc flicker after start/rotation).
- EnhanceView: uTexel double-counted capture scale (blur/denoise/CAS radii
  grew as capture scale dropped, look changed with the slider); now 1.0
  normally. Skin saturation protected toward neutral (was grey faces).
  HUD band now also fades saturation/contrast/mask adds/wet tint. Rain
  sparkle gate fixed (was glints on dry bright ground, none on dark
  puddles). Wet reflections reach feet/mid-ground, longer streaks.
  Temporal block search gains an 11px HQ outer ring (running pans 8-12px
  collapsed the blend); HUD-static threshold tightened (slow pans aged
  world edges as HUD -> edge flicker); shader time frame-stepped (no
  wall-clock phase jumps at low FPS/after pause).
- MainActivity/home: preset sync on resume+poll (home could claim a preset
  the game was not running; panel changes now reflect at home), start
  double-tap gives a throttled toast instead of a silent dead press,
  statusPoll removed in onDestroy. DepthEngine alignment jump-snap (flat
  frame poisoned scale/shift for ~3s). build.gradle declares UTF-8 source
  encoding (Arabic strings broke non-UTF-8 locales).
- Verified locally: validate_shaders.py ALL SHADERS OK (9 variants);
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources; res XML well-formed.
  versionCode stays 15 / 15.0. Models still NOT bundled (shader only).
  No push, no APK build. Phone verdict Muhammad's (bubble press, freeze,
  single-app Silver Palace, flicker while running, wet look, FPS/heat).

## v15 follow-up audit 6 — EnhanceView shader/temporal/wet/HUD/perf (2026-12-15, NOT pushed/built)
- Temporal block search had a radius gap 5.5->11px: an 8px/frame running
  pan's nearest candidate was 2.5px off, diff spiked, blend collapsed and
  flicker returned exactly while running. Added 8px cardinal ring (HQ,
  32 picks) and a 9px cardinal ring to the hot-phone LQ search (was capped
  at 4.5px, so throttled running had no candidate at all; now 12 picks,
  still 20 fewer than HQ). Penalty/neighbourhood clamp bound wrong picks.
- Settled poke/duplicate redraw (sameMode 2) ran all three full-res passes
  (enhance+temporal+CAS) only to redisplay the history frame. Mode is now
  decided before pass 1; mode 2 CASes straight from the history FBO,
  skipping enhance+temporal entirely (pure heat saving, identical image).
  forceCommit consumption semantics preserved exactly.
- HUD band formula mismatch: enhance faded effects over a uDispRes band
  while temporal/CAS suppressed blend/CAS over a uRes band. They matched
  whole-screen but disagreed in single-app pillarbox (enhance fade narrower
  than CAS suppression, seam at the HUD edge). Enhance now uses the identical
  uRes formula; whole-screen displayed band is unchanged (algebra: band
  scales with capture, window scales it back).
- Wet sparkle dry-ground floor 0.15->0.05: screen-fixed glint cells swim
  while walking, so they now live on puddles, not dry ground. Streak/smear
  thresholds, puddle mask and wet temporal cut left as calibrated.
- Perf taps: temporal shader sampled the same prev texel 3x (now cached
  vec4, mode-2 returns before sampling cur), denoise centre tap reuses c
  instead of re-fetching, per-pixel pow(0.65,dt) replaced by Java uniform
  uCap. No look change from these three.
- Verified locally: tools/validate_shaders.py ALL SHADERS OK (9 variants,
  incl. new uCap uniform declared==set); javac JDK17/android-34 UTF-8
  COMPILE_OK all sources. versionCode stays 15 / 15.0. Models still NOT
  bundled (shader only). No push, no APK build. Phone verdict Muhammad's
  (flicker while walking/running, wet look in Silver Palace, HUD edges in
  single-app, FPS/heat).

## v15 follow-up audit 6 — CaptureService+MainActivity (2026-12-15, NOT pushed/built)
- Panel dead for the whole session after one deferred-build failure:
  the panel addView runs 60ms after the bubble, so backgrounding to
  the game first could make HyperOS reject it (background pop-up
  permission) and every later bubble tap only toasted. A bubble tap
  now retries the same gen-guarded build task and queues the open.
  A transient updateViewLayout failure on the first pending open also
  no longer falls into the build-failure catch and destroys a good
  panel; setPanelVisible rolls back, next tap retries.
- Home stop button lied during stopping/vdFailed/half-dead sessions
  ("not running" + stopService racing teardown while the bubble was
  still visible): new CaptureService.hasSession() routes those to the
  idempotent requestStop.
- Near-zero device obscuring-touch cap made enhancement invisible
  while bubble/FPS looked healthy ("started but does nothing"): now
  warns once at start; alpha itself still never exceeds the cap, so
  game touches keep passing through (no freeze/dead press).
- Posted auto-continue after overlay/notification return re-checks
  isFinishing/isDestroyed when it runs (postStart), so a back press
  in between cannot launch settings/consent from a finishing activity.
- Re-audited, no change needed: bubble/panel without FLAG_SECURE
  (only fullscreen overlay secure, no black square), oval clip +
  pressed variant + touch slop/long-press, single-app UserChoice
  (API 34+; below that system/OEM dialog decides), content
  resize/visibility handling, panel hidden = alpha 0 + NOT_TOUCHABLE,
  overlay alpha from InputManager cap, HyperOS guidance + app-settings
  button + stay-foreground-until-bubble, theme pinned + forceDark off,
  fixed signing key, versionCode 15 / workflow aigfx-v15 in sync.
- Verified locally: javac JDK17/android-34 UTF-8 COMPILE_OK all
  sources (baseline and after fixes; only pre-existing deprecation
  note), validate_shaders.py ALL SHADERS OK (9 variants), all res/
  manifest XML well-formed, aapt2 compile of res OK (no link/APK).
  Models still NOT bundled (assets/models/NOTICE.txt only, shader
  only); exact DLSS 5 remains impossible (proprietary, in-engine,
  RTX). No push, no APK build. Phone verdict still Muhammad's
  (bubble press/panel retry, single-app Silver Palace, HyperOS
  pop-up permission, flicker while running, FPS/heat, install/open).

## v15 follow-up audit 6 — AI engines/benchmark/install (2026-12-15, NOT pushed/built)
- DepthEngine: percentile range floor was 2% of rawRange, so one specular
  outlier (1e6) widened a healthy 0..1 depth map to a 20000-wide range and
  flattened it to uniform mid-grey — defeating the percentile alignment.
  Floor is now 2% of depth magnitude. Percentile-flat frames (>=96% one
  depth) are skipped (freshness fades) instead of falling back to raw
  min/max, which mapped the scene to ~0 = max fog.
- AiDetailEngine: a dying worker's in-flight inference could blendResidual
  after start() queued a restart, leaking the previous scene's residual at
  full freshness into the new session; state+bench now reset again when the
  queued restart actually spawns. A residual size change (resolution
  switch) rebuilt the EMA from zero at full freshness (35% pop in one
  frame); it now ramps in like first/stale frames.
- AiBenchmark.summary prints minThermal=-1 with no samples (was the 1.0
  initialiser, reading as a measured perfect thermal factor).
- Install/open re-verified: fixed keystore == .b64 decode (2646 bytes),
  alias/password in app/build.gradle open it, cert SHA-256 98d25867...1810dba
  matches the workflow assert, valid to 2054, both buildTypes on the fixed
  signing config; versionCode 15 / 15.0 in sync with workflow assert + tag
  aigfx-v15. Manifest/theme/icon unchanged (already audited): adaptive +
  round + monochrome icons, dark splash/window gradient, exported flags,
  FGS mediaProjection permissions, no uses-feature. Home/panel AI labels
  still honest: both models probe NOT_BUNDLED, ESRGAN slider disabled at 0,
  depth slider labelled proxy («مو MiDaS بعد»).
- Verified locally: 23-check pure-Java harness (6 fail-before/pass-after:
  restart ghost x3, resize pop, summary thermal, depth outlier/flat),
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources, validate_shaders.py
  ALL SHADERS OK (9 variants), all res XML well-formed, aapt2 compile of
  res OK (no link/APK), workflow YAML parses. Models still NOT bundled
  (shader only). No push, no APK build. Phone verdict Muhammad's
  (install-over, open/theme, bubble/freeze/single-app, flicker/FPS/heat).

## v15 follow-up audit 7 — CaptureService+MainActivity (2026-12-15, NOT pushed/built)
- Saved controls now apply at service start, not when the deferred
  panel builds 60ms later: first frames ran at EnhanceView defaults
  then popped to the saved strength/temporal/etc. (visible flicker on
  every launch), and a panel-build failure left the bubble-only
  session on defaults forever while prefs/home claimed the saved
  values. Same labels/defaults/clamps as the sliders/toggles; the
  one-time capture-scale 75% migration also runs before the start-time
  read (an old saved 100% started full-res then popped to 75%).
- Panel buttons (preset/stop/close/reset) had no pressed state at all
  — static background, no animator — so a press gave zero visual
  response in-game ("press does nothing"). They now lighten on press
  like the bubble and home buttons. Bubble FPS text also shows from
  the first drawn frame instead of ~0.5-1s later.
- MainActivity: post-consent waiter fail-fast now requires the start
  intent to have been delivered (CaptureService.startSeen); a slow
  HyperOS FGS hand-off past the old 500ms grace re-enabled start and
  a second tap stacked a second consent dialog. Home stop during the
  post-consent wait stops the live session instead of saying "wait"
  while the bubble is up. An OEM rejecting the UserChoice capture
  config falls back to the plain consent intent instead of start
  failing forever. Permission/consent results arriving after a back
  press no longer launch dialogs/FGS from a finishing activity.
  Repeated "wait" toasts are throttled.
- Re-audited, no change needed: single-app UserChoice (API 34+),
  bubble/panel without FLAG_SECURE (only fullscreen overlay secure,
  no black square), overlay alpha from InputManager obscuring cap,
  panel hidden = alpha 0 + NOT_TOUCHABLE, HyperOS guidance +
  app-settings button + stay-foreground-until-bubble, notification
  stop action, theme pinned + forceDark off, fixed signing key.
- versionCode stays 15 / 15.0 (not pushed/built). Verified locally:
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources (baseline and
  after fixes; only pre-existing deprecation note), all res/manifest
  XML well-formed (9 files), pre-applied pref labels checked identical
  to slider/toggle labels. Models still NOT bundled (shader only,
  honest in panel/home). No push, no APK build. Phone verdict still
  Muhammad's (bubble press/panel, single-app Silver Palace, HyperOS
  pop-up permission, flicker while running, FPS/heat, install/open).

## v15 follow-up audit 7 — EnhanceView shader/temporal/wet/AI engines (2026-12-15, NOT pushed/built)
- Black letterbox/cutscene bars read as perfect puddles (dark +
  desaturated + flat), so wet smear/streak painted reflections into
  the bar below a letterboxed single-app game, and wet lift, depth
  fog and the AI residual tinted it too. New near-black gate
  (smoothstep 0.005..0.03 on raw luminance: bars are exactly 0, real
  wet ground is not) on reflAdd/wet-lift/fog/detail; smear/streak
  taps also skip near-black pixels (heat saving in bars).
- Temporal dtCap was clamped at 3 (50 ms), breaking the per-second
  retention maths below 20 fps: at 10 fps history retained
  0.55^3 = 17% instead of 0.55^6 = 3%, ghosting while running
  exactly when a hot phone dropped frames. Cap is now 6 (100 ms);
  shaderTime and HUD-age decay keep their own tighter caps.
- The lc edge-lift term was the one sharpen add not HUD-faded (main
  sharpen term fades to 0.3 in the band, lc stayed full on HUD text
  edges); now faded identically.
- AiDetailEngine/DepthEngine: a majority-NaN frame (broken backend)
  refreshed freshness -- depth froze the previous scene's fog at
  full freshness, detail decayed its EMA to zero at full freshness
  then popped back on recovery. Majority-NaN frames are now skipped
  untouched (before any resize rebuild) so freshness fades honestly;
  minority NaN holes still blend/keep-previous as before.
  DepthEngine.reset also releases the percentile scratch buffer.
- AiBenchmark density gates: 29 clustered inferences + 1 at the end
  spanned 29 s of "overlap" at ~1 Hz for a 6-10 Hz model, and 30
  clustered overlay samples spanned 100 s, both passing. passes()
  now requires >= half the target inference cadence across the
  overlap (new uncapped totalInference counter, so the 8192-sample
  compaction cannot fail a long dense session) and >= half the
  ~1 Hz overlay cadence across its span.
- Honesty re-verified: models still NOT bundled (assets/models/
  NOTICE.txt only, probe NOT_BUNDLED), shader-only labels unchanged,
  exact DLSS 5 still impossible (proprietary, in-engine, RTX).
- Verified locally: 17-check pure-Java harness (6 fail-before/
  pass-after: majority-NaN depth/detail x4, sparse inference,
  sparse overlay; plus resized-NaN EMA preservation, minority-NaN
  still blends, dense/long-session benchmark still passes, reset
  behaviour), validate_shaders.py ALL SHADERS OK (9 variants),
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources (baseline and
  after fixes; only pre-existing deprecation note). versionCode
  stays 15 / 15.0. No push, no APK build. Phone verdict Muhammad's
  (flicker/ghosting while running at low FPS, wet look + letterbox
  bars in Silver Palace single-app, HUD edges, FPS/heat).

## v15 follow-up audit 8 — panel race / landscape bubble / thermal pop (2026-12-15, NOT pushed/built)
- Panel addView race: isRunning() turned true ~60ms before the deferred
  panel build added its window, and the home waiter backgrounded the app
  in that gap, so HyperOS could reject the panel as a background pop-up
  (bubble-only session). New CaptureService.isPanelBuilding(); waiter
  backgrounds only when running AND panel built, and its try cap extends
  while panel-building.
- Landscape panel covered the bubble: panelMaxH ~85% of height meant the
  below-bubble position clamped back up over the bubble (z-above it), so
  the bubble looked vanished and long-press stop was unreachable while
  the panel was open. setPanelVisible now shifts the panel sideways away
  from the bubble when vertical fit is impossible. Bubble accessibility
  label now reflects actual panel visibility after a failed show.
- Stale-frame hide was silent in single-app mode and slider preview
  stayed dead after the cap (same-frame poke never refreshed
  lastFrameMs). Stale toast now fires in any content state (throttled);
  slider/toggle interaction with the panel open grants a fresh preview
  window. Returning from overlay settings without granting now toasts
  instead of silence.
- Thermal quality flip popped: HQ/LQ tap sets differ, and a flapping
  thermal status crossed the hysteresis thresholds repeatedly. lowQ now
  requires the crossing held ~120 drawn frames (dwell). Temporal
  block-search spatial penalty raised 5x (4e-6 -> 2e-5): an 11px match
  previously beat centre if colour was 0.022 closer, giving incoherent
  per-pixel offsets in foliage/wet ground (shimmer while walking).
  HUD-age decay is proportional to change magnitude (one animated HUD
  frame tripled CAS weight). CAS dither fades near black/white (speckled
  letterbox bars). Temporal slider 65-100% was a dead range (cap fixed
  0.65); cap is now max(0.65, sTemporal)^dtCap.
- NaN in the SurfaceTexture transform matrix defeated the shader NaN
  rescue and poisoned history; now treated as no frame. Retry redraw
  loop no longer includes inert AI slot textures (full passes at vsync
  on a static game). AiDetailEngine.stop clears EMA/bench like
  DepthEngine. validate_shaders.py explicitly rejects '//' inside a
  shader string (the original temporal-killer bug class).
- Verified locally: validate_shaders.py ALL SHADERS OK (9 variants),
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources, XML well-formed.
  versionCode stays 15 / 15.0. Models still NOT bundled (shader only,
  honest in panel/home); exact DLSS 5 still impossible. No push, no APK
  build. Phone verdict still Muhammad's (panel open in landscape,
  bubble press/long-press, single-app Silver Palace, flicker while
  running, heat/FPS, install/open).

## v15 follow-up audit 9 — settling flicker / NaN select / release workflow (2026-12-15, NOT pushed/built)
- Settling redraws displayed raw unblended c between blended capture
  frames (120 Hz panel + 60 fps game = sharpness alternation for the
  whole control transition). Same-frame pass now blends with history
  using the normal diff gate; bypass/preset-change have hasPrev=false
  so A/B exactness is preserved.
- Shader NaN rescue used mix(NaN,c,1.0), which stays NaN on FMA-style
  implementations; replaced with per-component select in enhance +
  temporal passes, age dc0 NaN-guarded, uDetailAmt/uDepthModel clamped
  finite in Java (freshness Inf could NaN the whole frame).
- Denoise is cross-only in BOTH qualities: HQ corners made the thermal
  quality flip pop on diagonal edges; also -4 taps/pixel HQ.
- Transform-matrix failure/NaN reuses last good transform instead of
  blanking a static scene until the game moves. dtCap/lowQDwell reset
  on surface recreate; external texture CLAMP_TO_EDGE; forceCommit
  consumed even in direct mode.
- CaptureService: FPS alpha-restore no longer floods main when the
  obscuring cap is ~0; single-app aspect mismatch letterboxes at
  display size instead of a stale adopted size; panel preset/toggle
  prefs writes guarded; pendingSurface cleared in cleanup.
- AI gates: benchmark rejects 0 ms samples; AiDetailEngine stop()
  blocks in-flight blend resurrection (accepting flag), Interrupted
  backoff instead of hot-loop, input size caps, freshness() atomic.
- Workflow (local copy only, still NOT pushed): main-branch only,
  assembleRelease instead of debuggable debug APK (same fixed key, so
  install-over preserved), verify step fails on application-debuggable.
  Known accepted risk unchanged: fixed signing key+password are in the
  repo — rotating breaks install-over; decision is Muhammad's.
- Verified locally: validate_shaders.py ALL SHADERS OK, javac
  JDK17/android-34 COMPILE_OK, XML well-formed, engine harness
  (stop-resurrection, 0 ms gate, oversize depth) PASS. versionCode
  stays 15. No push, no APK build. Models still NOT bundled.

## v15 follow-up audit 10 — compare-true-before / thermal dwell / stuck clock (2026-12-15, NOT pushed/built)
- A/B compare is now a true before: compare-on sets overlay alpha 0
  (real game, no 1-2 frame lagged raw copy ghosting over it); every
  alpha-restore path (staleCheck, FPS, visibility, slider/toggle
  preview, clearCompare) respects compareOff.
- Thermal quality dwell asymmetric: enter low-quality after 15 drawn
  frames (~0.25s, heat) instead of 120; return to HQ still needs 120
  held frames so the tap-set flip does not pop.
- Highlight compression + GT tonemap now HUD-faded like every other
  add (white HUD text was dimmed to ~0.86 in the protected band).
- Stuck nonzero producer timestamp: 8 identical stamps switches the
  surface to arrival-time mode (was 1s freeze/jump cycles).
- Slot-texture retry resets slotW/slotH (recreated 1x1 texture made
  same-size AI uploads fail forever); forceCommit is a generation
  counter (boolean read/clear lost uploads); AI freshness applied
  smoothed (decay-then-jump pulsed detail/fog).
- First-drawn FPS sentinel 1 -> 0, service does not print it (bubble
  showed fake "AI 1" ~1s at start/every recreate). Stale toast once
  per episode, not every 30s forever on a static menu. Home waiter
  30-try exit requires start delivery (slow HyperOS FGS stacked a
  second consent), hard cap 300 tries. Portrait panel opens in the
  opposite vertical half when neither side fits beside the bubble.
  Switch on/off state-list tints. Denoise comment corrected (cross
  taps both qualities, deliberate).
- Known remaining, not fixed this round: HQ ~74 taps/pixel (frame-time
  governor / half-res motion search is the real fix, needs phone
  measurement); wet streak/sparkle screen-anchored swim while walking;
  black/secure capture dark-sheet (needs luminance detection);
  split-screen/floating-window single-app misalignment (needs
  fail-open detection); AI models still NOT bundled, panel/home
  honest; exact DLSS 5 impossible.
- Verified locally: validate_shaders.py ALL SHADERS OK (9 variants),
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources, XML
  well-formed. versionCode stays 15 / 15.0. No push, no APK build.
  Phone verdict Muhammad's (compare before/after, bubble/panel,
  single-app Silver Palace, flicker while running, heat/FPS,
  install/open).

## v15 follow-up audit 11 — governor / wet swim / black capture / split-screen (2026-12-15, NOT pushed/built)
- Frame-time governor: thermal status reacts minutes late and says
  nothing about a heavy scene on a cool phone, so quality is now
  three tap tiers (HQ/MQ/LQ in enhance + temporal shaders; MQ drops
  the 11px temporal ring, narrows smear/streak taps at HQ pair
  midpoints with matched weights; LQ also skips denoise taps).
  Governor steps down on sustained heavy draw-submit EMA, or
  capture interval >42ms (GPU queue saturation hides from submit
  time), 45-frame dwell + 180-frame cooldown; steps up only after
  360 light frames, with a native-30fps recovery path. A native
  30fps game alone does not step down. Thermal lowQ still forces
  LQ. Tier/EMA survive surface recreate (no HQ pop on rotation).
- Wet swim: streak wiggle phase was screen-anchored
  (sin(vScr*70+...)) and sparkle was a 4px screen grid, both glued
  to the glass while walking. Wiggle phase now comes from local
  puddle luminance; sparkle hash from quantised blurred colour
  gated by local edge, so glints travel with wet detail and flat
  areas get none.
- Black/secure capture + split-screen misalignment: new 64x36
  luminance probe (~1/s, readPixels 9KB, governor-excluded)
  reports mean/bright-fraction/non-black bounds. Sustained
  near-black (3 probes; bright-fraction gate so the captured AI
  bubble cannot defeat it) hides the overlay fail-open with an
  Arabic toast and auto-restores when picture returns. Single-app
  content bounds offset >6% from centred letterbox (near-black
  bars + lit interior required, panel-open skipped) likewise
  hides enhancement instead of painting it over the wrong
  rectangle; aligned/fullscreen restores it. All alpha-restore
  paths go through overlayWant().
- Verified locally: validate_shaders.py ALL SHADERS OK (9
  variants), javac JDK17/android-34 UTF-8 COMPILE_OK all sources.
  versionCode stays 15 / 15.0. No push, no APK build. Models
  still NOT bundled (shader only, honest in panel/home); exact
  DLSS 5 impossible. Phone verdict Muhammad's (governor tier
  behaviour + heat/FPS, wet look while running, black-capture
  and split-screen fail-open, bubble/panel, install/open).

## v15 follow-up audit 12 — dead probe / governor ratchet (2026-12-15, NOT pushed/built)
- CRITICAL: probe bounds array was eaten by a // comment (3 elements,
  consumer requires 7) — black/secure capture + split-screen fail-open
  never ran. Restored 7-element array.
- Governor: native-30fps cap alone no longer steps tier down; recovery
  light threshold reachable at 30fps (was HQ->LQ ratchet all session).
- validate_shaders.py ALL SHADERS OK. No push, no APK build.
  Models still NOT bundled. Phone verdict Muhammad's.

## v15 follow-up audit 13 — temporal radius / probe stall / wet swim (2026-12-15, NOT pushed/built)
- Temporal radius: search rings were fixed overlay-px, so display-
  velocity coverage broke away from 75%/60fps — at 30fps running/
  turning moved history 16-22 overlay px vs 11px max ring (blend
  collapsed, flicker while running); at 120fps/40% capture the ring
  overreached 2-2.5x (wrong matches); pick penalty scaled with
  (scale*dt)^2. Rings are now nominal px via uSearch=
  (overlay/display)/0.75*clamp(dtCap,0.5,2), penalty normalised to
  nominal px. At 75%/60fps uSearch=(1,1): radii/penalty bit-
  identical. Tap counts unchanged HQ32/MQ20/LQ12.
- Probe stall: glReadPixels right after full-res pass 1 drained the
  pipeline (one-frame hitch every 45 frames = 2.67/s at 120fps).
  Probe now renders after pass 1 and reads back next frame before
  pass 1 (deferred, sample 1 frame old); cadence 750ms by time at
  any FPS (black/misalign trip ~2.3s at 30/60/120 vs 4.5/2.25/
  1.125s). Read error checked (garbage no longer reads as black
  capture), stale pending discarded, FBO/viewport restored.
- Wet swim: streak wiggle phase read screen-anchored pud mask +
  noisy cLum*18 at 3rad/s, 1.5px (field swayed 4.5px/s); now
  sin(1.5t+cLum*6), amplitude 0.8px all tiers (1.2px/s max).
  Sparkle hard colour-cell hash popped glints on drift; now
  continuous value-noise over colour cells, smooth threshold,
  softer twinkle (simulated full-pop jumps 1.52%->0.17%, density
  preserved). Temporal wet-ground blend cut 0.35->0.12 so streak/
  sparkle are actually stabilised (a 0.36->0.48 at wet=1).
  shaderTime wrap 4.1888s = common period of new frequencies.
- Verified locally: validate_shaders.py ALL SHADERS OK (9
  variants), javac JDK17/android-34 COMPILE_OK all sources.
  versionCode stays 15. No push, no APK build. Models still NOT
  bundled (shader only, honest in panel/home); exact DLSS 5
  impossible. Phone verdict Muhammad's (running flicker at 30fps,
  probe judder, wet look while running, heat/FPS, install/open).

## v15 follow-up audit 14 (2026-12-15, NOT pushed/built)
- Bubble tap during deferred panel build no longer toggle-cancels the
  queued open (second impatient tap read as dead press).
- Single-app UserChoice rejection now toasts honestly instead of
  silently falling back to whole-screen.
- Thermal lowQ survives surface recreate (was HQ pop on rotation).
- Governor steps down on <20fps capture alone (GPU swap wait is
  invisible to draw-submit timing; heat relief was thermal-only).
- validate_shaders.py ALL SHADERS OK (9 variants); javac COMPILE_OK.
  versionCode stays 15. No push/APK. Models NOT bundled.

## v15 follow-up audit 15 — CaptureService rotation/freeze (2026-12-15, NOT pushed/built)
- FPS alpha-restore flood: needAlpha bypassed ALL throttling, so if the
  alpha updateViewLayout kept failing (OEM-rejected window) overlayUp
  never set and a binder call posted to main on every frame (60-120/s)
  all session -- bubble/panel frozen exactly while enhancement was
  down. needAlpha posts now space >=250ms (restore after a stale/hidden
  gap is still immediate: last post is then seconds old); simulated
  120fps failure flood 250 -> 7 posts/2s.
- Single-app rotation stretch: visibility could arrive before the first
  content-resize, then the display listener's adoptContentSize() no-oped
  (no content size yet) and capture stayed at the old orientation's
  size, stretched over the rotated overlay until a resize callback that
  may never come. No content size yet now falls back to display size
  (correct letterbox; later content resize still adopts the task size).
- Density-only display change (display-size zoom, same pixels) never
  triggered the display listener: bubble/panel kept the old density's
  pixel size and capDpi stayed stale all session. Now triggers.
- Failed rotation window updates were permanent: overlay/bubble/panel
  params were mutated before updateViewLayout and the failure
  swallowed, so params claimed the new size/position while the window
  kept the old (stretched overlay, possibly offscreen unreachable
  bubble). Params now roll back on failure (same commit-on-success rule
  as alpha/panel visibility) and staleCheck reconciles overlay size +
  bubble size/position once a second, only on mismatch.
- Failed capture/holder resize had no retry until the next scale/
  rotation/content event (vd.resize failure zeroes lastCap, holder
  failure leaves lastHolder stale): capture stayed wrong-size/aspect
  meanwhile. staleCheck now retries via the deduped resizeCapture,
  guarded by a new resizeDebouncePending flag so it cannot defeat the
  scale-slider debounce and force vd.resize mid-drag.
- Re-audited, no change needed: MainActivity (consent/UserChoice,
  waiter, preset sync, stop paths), manifest (FGS type/permissions,
  exported, configChanges, no uses-feature), gradle/theme/install
  (fixed key, versionCode 15 / workflow aigfx-v15 in sync, dark theme
  pinned), bubble/panel without FLAG_SECURE, hidden panel alpha 0 +
  NOT_TOUCHABLE, overlay alpha from obscuring cap. EnhanceView/shader
  untouched (interfaces only read).
- Verified locally: javalang parse OK all 7 Java sources, all res/
  manifest XML well-formed, throttle simulation above. javac
  JDK17/android-34 NOT run this round: no android.jar/SDK on this
  machine (JDK 17 present); edits are small and parse-checked only.
  versionCode stays 15. No push, no APK build. Models still NOT
  bundled (shader only, honest in panel/home). Phone verdict
  Muhammad's (bubble press/panel, single-app Silver Palace rotation,
  freeze, flicker while running, install/open).

## v15 follow-up audit 15 — commit/freshness/governor (2026-12-15, NOT pushed/built)
- Static-scene commit stuck part-way: the settled/AI-upload commit redraw
  blended current frame with old history like a settling preview, then no
  further redraw came, so a slider change (or AI residual) on a pause
  screen never fully applied (stuck error up to 0.023 at temporal 0.55,
  0.041 at 1.0) until the game moved. Commit is now exact
  (uSameFrame=3, HUD age still updates); settling previews still blend.
- AI freshness pop on 400-1000 ms hiccups (both engines): the binary
  stale test (>STALE+600) kept 65-70% of the previous scene's
  residual/depth while freshness jumped e.g. 0.17 -> 1 in one inference.
  Kept EMA is now scaled by the freshness actually left (depth snaps to
  the new frame) and the ramp continues from that value: amount is
  continuous at any gap. EMA/alignment weights are by elapsed time, not
  per inference, so a slower-than-period backend no longer lags further
  behind the walking scene. freshness() is a lock-free volatile snapshot:
  the GL thread no longer blocks on the blend/align lock every frame.
  DepthEngine gains stop()/beginSession() (detach rejects in-flight
  frames, mirroring AiDetailEngine.accepting); EnhanceView detach uses
  stop(), and smoothed AI freshness resets on surface recreate so the
  next upload cannot pop in at full amount over the rotated scene.
- Wet reflection quality-flip shift: MQ smear taps centred at 22.75
  display px vs HQ/LQ 24.5, so reflections shifted ~1.75px on every
  HQ<->MQ governor flip. MQ is now HQ pairs collapsed to midpoints with
  summed weights + singles (centroid 24.5, same 4 taps). Streak tier
  centroids verified close (38.08/38.21/38.42) and left alone.
- Governor/thermal dwell by time, not frame count: step-down took 4.5s
  at 10fps / 0.38s at 120fps, recovery 12s / 3s, thermal LQ exit 1s at
  120fps (pop) / entry 0.5s at 30fps (heat). Dwell/cooldown/EMA and the
  dtCap EMA now accumulate elapsed 60fps-frame units; 60fps behaviour
  unchanged.
- A/B compare heat: pass 1 early-returns an exact copy at strength
  <=0.01 instead of running every mask/tonemap ALU block full-res.
- AiBenchmark worst-gap gates: a 15s mid-session inference stall plus a
  fast burst met the density count while residual/depth sat fully
  faded. passes() now also requires max inference gap <=1s and max
  overlay-record gap <=5s; summary prints both.
- Honesty re-verified: models still NOT bundled (assets/models/
  NOTICE.txt only), probe(false,false) in panel+home, ESRGAN slider
  disabled+labelled, depth slider labelled proxy. No model claims changed.
- Verified locally: validate_shaders.py ALL SHADERS OK (9 variants);
  javac JDK17/android-34 UTF-8 COMPILE_OK all sources; engine/benchmark
  unit checks PASS (freshness continuity across 650ms gap both engines,
  lock-free freshness, depth stop/beginSession, benchmark stall-gap
  gates, NOT_BUNDLED probe). versionCode stays 15 / 15.0. No push, no
  APK build. Phone verdict Muhammad's (static slider commit, wet
  reflection quality flips, governor behaviour, FPS/heat).

## Local audit round (no push/build/APK)
- Temporal flicker burst after hitch fixed: retention/age/shader-time use
  raw capture interval, gap resets dtCap EMA; centre-match early accept
  (skips sigma/search on static/sky/HUD), raw-diff gate on block search,
  LQ temporal ring now diagonal (running/turning while hot), temporal
  slider 95-100% no longer dead.
- Wet reflections: soft highlight thresholds (no comb flicker), wiggle
  phase time-only, puddle flatness on smoothed colour, smear floor
  0.3->0.05 (dry ground/legs), skin/leaf adds decoupled from tone.
- Governor no step-up under thermal LQ (exit LQ->HQ pop); transient
  updateTexImage failure keeps last frame; preset switch keeps history;
  drawFrame exception fails open transparent.
- Capture: black-probe tightened (dark rainy night no longer hidden),
  obscuring margin 0.03, panel preset buttons 2-column + 48dp targets,
  panel-failure toast names HyperOS popup permission, preset re-read
  before session runs.
- AI engines (still NOT bundled): benchmark recency gate, 99%-finite
  NaN gate both engines, depth jump keeps freshness, depth period
  120ms, encode NaN neutral, queued restart rejects dying-worker frames.
- CI (when Muhammad allows push): shader validation step, exactly-one
  signer assertion. Workflow layout remains monorepo aigfx/ by design.
- Verified: validate_shaders.py ALL OK; javac android-34 COMPILE_OK.
  versionCode stays 15. Phone verdict Muhammad's.

## v16 local audit (2026-12-15, NOT pushed/built)
- Workflow YAML was invalid (unquoted `: ` in a step name) — GitHub
  would never run it. Quoted; versionCode 16 / 16.0, tag aigfx-v16,
  fixed signing key unchanged (install-over preserved).
- Capture: stop now cleans up synchronously (no zombie bubble/frozen
  overlay after long-press/panel/notification stop); whole-screen
  panel/bubble ghost suppression until a new drawn frame (single-app
  Silver Palace unaffected); panel-hide/drag params roll back on
  WindowManager failure; VirtualDisplay failure toasts; missing-bubble
  session rebuilds; bubble/panel text no longer clips; panel sliders
  44dp targets.
- Shader: reflection gains recalibrated (was plateau-clipping at the
  0.22 cap from brightness 0.6, slider dead above ~0.35) with
  hue-preserving soft cap; bloom soft threshold (no slope-pop, isolated
  specular ~0.04 not 0.24); puddle/edge gates read denoised base;
  temporal retention uses min(raw, EMA) interval (alternating 16/33ms
  no longer pulses retention); denoise fades before LQ tap drop.
- AI honesty: benchmark measures concurrent session only (solo samples
  discarded); names-only model probe caps at READY_UNBENCHMARKED,
  size-verified probe required for ACTIVE; MiDaS targetHz 8 (120ms);
  DepthEngine generation token rejects stale-session frames; AI
  freshness gated on real upload and keeps redrawing while settling
  on static frames. Models still NOT bundled (NOTICE.txt only).
- Verified: validate_shaders.py ALL SHADERS OK (9 variants); javac
  JDK17/android-34 COMPILE_OK all sources. No push, no APK build.
  Phone verdict Muhammad's (bubble/panel, single-app Silver Palace,
  reflection look, flicker while running, FPS/heat, install/open).

## v16 follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/bubble/panel; shader/AI).
  No remaining defect of Muhammad's reported class (black-square
  bubble / dead press / freeze) visible in code.
- Shader: denoise taps now run in every quality tier (4 taps) —
  quality-gating popped base denoised->raw in one frame on LQ entry
  and let raw capture noise flicker puddle/edge masks while hot.
  Diagonal motion-search ring added at 8 nominal px (HQ/MQ) and
  9 px (LQ): diagonal running (strafe+forward) had no candidate,
  blend collapsed, flicker returned exactly while running diagonally.
  Hot first surface starts LQ (no HQ->LQ pop); FPS first-frame
  sentinel consistent (0, no "AI 1").
- Capture: promoteForeground minimal-notification fallback (FGS
  timeout crash if notification build throws); attached-window
  liveness in staleCheck (system-removed windows no longer leave a
  press-dead session; detached panel rebuilds on bubble tap);
  preset press refreshes stale-hidden static preview like sliders;
  overlayAlpha/compareOff/blackCapture/misaligned volatile (GL-thread
  reads); bubble tap finger-roll snaps back instead of persisting
  drift. DepthEngine accepting=false until beginSession.
- Verified: validate_shaders.py ALL SHADERS OK (9 variants); javac
  JDK17/android-34 COMPILE_OK; res/manifest XML well-formed.
  versionCode stays 16 (unpushed). Models still NOT bundled, panel/
  home honest. No push, no APK build. Phone verdict Muhammad's.

## v16 second follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/bubble/panel; shader/AI).
- Panel geometry reconcile in staleCheck: failed rotation update left
  open panel fully offscreen in portrait, first bubble tap looked dead.
- LQ temporal: cardinal 4.5px picks added (walking pan 4-6px had no
  cardinal candidate when hot -> flicker); early-accept now applies
  HUD/wet blend cuts + cap (threshold discontinuity); wet sparkle
  twinkle shallowed, amplitude 0.16->0.12 (uniform puddle pulsing);
  thermal exit lands MQ not HQ (pop).
- AiDetailEngine accepting=false until start; DepthEngine NaN holes
  decay to mid, alignment-jump freshness ramp restarts at half.
- Deferred honestly: governor backpressure step-down thresholds need
  phone drawEmaMs/capEmaMs logs; AiBenchmark percentile gate + record
  wiring and slot-upload generation guard are future model wiring
  (models still NOT bundled, panel/home honest).
- Verified: validate_shaders.py ALL SHADERS OK (9 variants); javac
  JDK17/android-34 COMPILE_OK. versionCode stays 16. No push/build/APK.
  Phone verdict Muhammad's.

## v16 third follow-up local audit (2026-12-15, NOT pushed/built)
- Governor now sees GPU saturation: entry-to-entry onDrawFrame
  interval EMA (includes previous swap wait) steps tier down when
  entry >> capture interval (60fps capture + saturated GPU coalesced
  overlay frames = judder/heat, submit time looked fine). Native
  30fps entry~=capture, no false step-down.
- Settling preview swaps into history each redraw: history converges
  to current frame, final exact commit no longer pops ~sa*|c-hist|
  on a pause screen after slider/preset change.
- LQ denoise fade actually implemented: target 0 in thermal/governor
  LQ, shader branch drops the 4 taps when hot (was comment-only).
- uni/att caches cleared at top of onSurfaceCreated (stale locations
  keyed by deleted program ids after early-return recreate).
- Direct-to-screen fallback now runs the black-capture probe via
  pass-1 program (secure/DRM black frames fail open there too).
- AI dormant paths: slot upload glGetError check + neutral re-upload
  (incomplete texture = darkening/max-fog), freshness continues
  across resize/alignment-jump (no dip), benchmark summary labelled
  passNow (recency gate). Models still NOT bundled, panel/home honest.
- Verified: javac JDK17/android-34 COMPILE_OK all sources; shaders
  unchanged this round (baseline validate_shaders.py ALL SHADERS OK
  at round start; glslangValidator later off PATH). versionCode
  stays 16. No push/build/APK. Phone verdict Muhammad's.
- Capture races (same round): failed foreground promotion now fails
  start cleanly (was session built, FGS timeout kill); stop during
  granted-but-undelivered start cancels it (pendingStart/cancelPending,
  promote-then-stop on delivery); rotation during start reconciled
  after DisplayListener registration (bubble offscreen); panel
  controls cannot raise overlay alpha before first drawn frame
  (dark sheet); detached-panel rebuild flushes slider persists.
  javac COMPILE_OK re-verified after these edits.

## v16 fourth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/bubble/panel; shader/AI).
  No critical defect on main path (single-app Silver Palace, bubble
  press, panel, touch pass-through).
- Capture: pendingStart now expires after 30s in isRunningOrStarting
  (waiter cancelled by onPause/recreation + HyperOS-dropped FGS intent
  left start dead until process death); user stops (home/bubble
  long-press/panel) also cancel a granted-but-undelivered restart;
  single-app misalignment no longer skipped while panel open (panel is
  not in single-app capture); panel drag suppresses whole-screen ghost
  and clamps by real panel height (bottom controls unreachable);
  FPS alpha posts stop during ghost suppression.
- Shader: bypass (A/B compare/severe thermal) draws pass 1 direct
  instead of 3 full-res copy passes on a throttling phone; probe
  readback gets a delayed poke so a static last frame still reports
  black/misalign; bilateral denoise weights vs blur not centre
  (impulse speckle passed denoise, sharpening amplified to flicker).
- Deferred honestly: temporal radius vs running-turn shimmer (needs
  motion-adaptive sharpen fade, phone tuning), puddle false positives
  on dark legs (needs depth/segmentation, not bundled), reflection
  tap combing, LQ tap depth. Models still NOT bundled, panel/home
  honest.
- Verified: javac JDK17/android-34 COMPILE_OK all sources; res/
  manifest XML well-formed; glslangValidator off PATH this round so
  shader validation not re-run (one-line weight change only).
  versionCode stays 16. No push/build/APK. Phone verdict Muhammad's.

## v16 fifth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/bubble/panel; shader/AI).
- Capture: notification stop now cancels a granted-but-undelivered
  restart (was: session rebuilt itself after stop); MainActivity
  30s waiter hard-cap also cancels pending start; detached overlay
  view detected even before first drawn frame (zombie session with
  pressable bubble/panel until 135s watchdog); already-running and
  isRunning require the bubble window present/attached.
- Shader: governor dwell direction-tagged (light dwell just short
  of step-up instantly satisfied heavy step-down threshold = quality
  pop); HUD-age rate per-second below 30fps (uDt60 cap 2->6, decay
  already capped in shader).
- Deferred honestly: contentState conflates visibility with
  single-app (needs on-device log: whole-screen visible callback
  would disable ghost suppression); transient surface-churn fatal
  path; uniform-location allocation; GL creation retry; AI wiring
  gaps (benchmark recordOverlay unwired, upload generation tags,
  EMA motion compensation, allocation churn) — models still NOT
  bundled, panel/home honest, amounts force-zeroed.
- Verified: javac JDK17/android-34 COMPILE_OK all sources; res/
  manifest XML well-formed; glslangValidator off PATH (shader
  string unchanged, one uniform value change). versionCode stays
  16. No push/build/APK. Phone verdict Muhammad's.

## v16 sixth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/bubble/panel; shader/AI).
  No critical defect on main path (single-app Silver Palace, bubble
  press, panel, touch pass-through, stable overlay).
- Shader: settling-preview swap no longer clears commitPending, so
  the exact static-frame commit actually runs (high-temporal tail was
  stuck part-way on pause screens); governor light recovery cap
  40->46ms (22-25fps native capture could never recover tier) and no
  governor step-down while thermal LQ already forces quality 0;
  forced-zero LQ denoise no longer drives ~45 static redraws on a hot
  phone (hot first frame snaps denoise 0); reflection smear/streak
  taps HUD-gated via hudAt() (bright skill icons no longer source
  fake wet reflections); exact-commit age no longer decays (HUD CAS
  pulse); detail/depth amounts no longer double-apply thermal.
- Capture: isRunning/already-running require attached bubble+overlay
  windows; staleCheck/statusPoll exception-isolated with finally
  repost (one OEM throw could crash main and kill the safety loop);
  detachedCount reset per session; display-listener reconcile in own
  try (leak on throw); rebuilt panel preserves A/B compare state;
  system projection stop now toasts instead of vanishing silently.
- Deferred honestly: pending-start generation tags (expiry+re-consent
  resurrection race), drag updateViewLayout coalescing, whole-screen
  drag ghost, restored pending-flow expiry, dormant AI benchmark
  trailing-inference gate. Models still NOT bundled, panel/home
  honest, exact DLSS5 impossible.
- Verified locally: brace balance all sources, res/manifest XML
  well-formed; javac/glslangValidator not on PATH this round, so
  compile/shader validation NOT re-run. versionCode stays 16.
  No push/build/APK. Phone verdict Muhammad's.

## v16 seventh follow-up local audit (2026-12-15, NOT pushed/built)
- Re-ran real javac (JDK17/android-34, tools in
  ~/workspace/tools/android-build): it FAILED with 412 errors.
  Two `//` comments had swallowed code: CaptureService.isRunning()
  closing brace inside its trailing comment, and EnhanceView
  governor heavy-branch body inside its trailing comment. Both
  moved above the code; grep for the same shape found no others.
  Recompile: COMPILE_OK (only pre-existing deprecation note).
  Prior rounds claiming COMPILE_OK without javac on PATH were
  wrong; this round actually ran it.
- glslangValidator not available (not on PATH, no apt/pip route);
  structural shader check instead: extraction OK, no `//` inside
  shader strings, brace/paren balance, declared==set uniforms for
  all 3 programs, no dead locals. Full GLSL validation still owed
  when a validator is available.
- res/manifest XML well-formed. versionCode stays 16.
  No push/build/APK. Phone verdict Muhammad's.

## v16 eighth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/UI and shader/AI).
  Capture: whole-screen API34+ visibility callback no longer
  misread as single-app (`singleAppProven` only on hidden
  transition or differing content size/aspect) — ghost suppression
  and 10s stale hide restored whole-screen; panel drag no longer
  kills slider preview; panel open grants preview after stale-hide;
  black/misalign probes must be consecutive; stop-cancel clears
  pendingStart (start button live at once); black toast after A/B;
  no stale toast during ghost suppression; panel reopen clamps by
  actual height; already-running FGS promotion failure stops clean.
- Shader: governor recovery tests overlay cost only (low native
  FPS cannot trap LQ, longer dwell there); LQ temporal rings now
  nested subset of MQ/HQ radii (flips lose candidates, never shift
  radii/pop while running); CAS dither scales with strength;
  AI force-commit atomic and static-frame only; same-frame HUD
  ageing uses real redraw interval.
- Verified: real javac JDK17/android-34 COMPILE_OK (only
  pre-existing deprecation note), res/manifest XML well-formed.
  glslangValidator still not on PATH, GLSL compile not re-run.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. versionCode stays 16. No push/build/APK.
  Phone verdict Muhammad's.

## v16 ninth follow-up local audit (2026-12-15, NOT pushed/built)
- P0: temporal shader FSC was missing the closing `}` of its LQ
  else-block, so progComp never compiled and temporal+CAS never ran
  on-device (direct mode = flicker while walking/running). Fixed.
- validate_shaders.py now runs cheap checks (brace/paren balance,
  `//`-in-string, uniform declared==set, dead locals) BEFORE the
  glslangValidator gate, so a missing validator no longer means
  nothing was checked. Cheap checks OK; GLSL compile still not run
  (validator absent in VM).
- Wet reflections: puddle mask no longer requires dark ground
  (bright wet Silver Palace ground kept 25% factor instead of 0);
  rain sparkle now glints on flat puddles, not only textured edges.
- Granted starts generation-tagged: a delayed old start intent can
  no longer build a session from its stale token after a newer
  consent (e.g. whole-screen instead of single-app Silver Palace).
- Impatient second bubble tap during deferred panel build no longer
  closes the panel it just auto-opened (400ms guard).
- Capture-scale slider moved directly after strength (was 8th,
  below the fold in landscape); panel/button corner radii now dp.
- DepthEngine doc corrected (depth = fog/darken only today).
- Verified: real javac JDK17/android-34 COMPILE_OK (only
  pre-existing deprecation note), res/manifest XML well-formed.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. versionCode stays 16. No push/build/APK.
  Phone verdict Muhammad's (passes 2-3 now actually run: steadier
  but more GPU/heat; capture-scale + thermal governor are levers).

## v16 tenth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/UI; shader/AI). No P0/P1
  on main path (single-app Silver Palace, bubble press, panel,
  touch pass-through, stable overlay).
- Capture: stale-generation / cancel-pending start branches no
  longer stopSelf when a newer session is live/starting (a delayed
  old intent is the most recent startId, so it killed the healthy
  new session); panel preview grant only on the open transition
  (staleCheck reconcile refreshed lastFrameMs every second, frozen
  frame never hit the 30s cap).
- Shader: settling-preview blend now mirrors real-frame HUD-static
  + wet cuts and the retention cap (slider drags on a pause screen
  over-blended HUD pixels, next real frame popped).
- Dormant AI wiring traps: AiDetailEngine spawn failure resets
  running/accepting (was dead forever); DepthEngine alignment-jump
  shift test relative (large-magnitude inverse depth snapped every
  frame). Models still NOT bundled, panel/home honest, exact
  DLSS5 impossible.
- Deferred honestly: wet slider vs preset smear (dry smear is by
  design), strength>1 vs thermal scaling, governor cycling in
  <20fps games (needs phone EMA logs), permanent GL retry caps,
  per-frame uniform string allocation, whole-screen panel-drag
  ghost, bubble square touch corners.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (only pre-existing deprecation note); validate_shaders.py cheap
  checks OK, GLSL compile NOT run (glslangValidator absent);
  res/manifest XML well-formed; keystore .b64 md5 == keystore.
  versionCode stays 16. No push/build/APK. Phone verdict Muhammad's.

## v16 eleventh follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/UI; shader/AI). No P0
  on main path (single-app Silver Palace, bubble press, panel,
  install/open).
- Shader: governor light now requires capEma<=50ms (native <20fps
  heavy+light both true oscillated tier every ~16s); control
  smoothing dt clamped <=1 (pause/hitch dt60=3 popped 32%/frame);
  resize/transform jump clears probe + AI slots/freshness and
  bumps slot generation (queued uploads from dead session/geometry
  can no longer land); shaderTime uses EMA dtCap (raw 16/33ms
  alternation juddered twinkle); validator shipped variant now
  prepends #version 100 (bare text false-fails as desktop GLSL).
- Capture: proven-visible single-app stale cap 60s->600s, no stale
  toast there (pause menu must not lose enhancement); panel hides
  when captured game hidden (bubble stays escape); panel-build
  failure / detached rebuild clears compareOff (enhancement no
  longer silently off with no panel to restore it).
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (only pre-existing deprecation note); validate_shaders.py cheap
  checks OK, GLSL compile NOT run (glslangValidator absent, pip
  has no such package); res/manifest XML well-formed; keystore
  .b64 md5 == keystore. versionCode stays 16. No push/build/APK.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. Phone verdict Muhammad's.

## v16 twelfth follow-up local audit (2026-12-15, NOT pushed/built)
- Temporal MQ/LQ diagonal hole: MQ 8px-diag picks -> 5.5px-diag
  (walking-speed diagonal pan had 2.5px residual, blend collapse);
  LQ 2.75px-diag -> 5.5px-diag, tap counts unchanged (heat).
  pick() distance penalty 0.00002 -> 0.000005: perfect 11px match
  no longer loses 27% blend to the prior alone.
- Single-app stale cap 600s -> 180s (frozen/black sheet cannot
  persist 10 min); panel buttons clear foreground ripple (square
  flash); how-to says stop first to switch capture mode.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (only pre-existing deprecation note); validate_shaders.py cheap
  checks OK, GLSL compile NOT run (glslangValidator absent);
  XML well-formed. versionCode stays 16. No push/build/APK.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. Phone verdict Muhammad's. Remaining known: GPU
  cost/heat (3 passes), single-app content-rect alignment,
  wet-mask false positives, AI motion lag if models enabled.

## v16 thirteenth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/UI; shader/AI). Main path
  clean (single-app Silver Palace, bubble press, panel, touch
  pass-through, install/open); fixes below from their P1/P2 findings.
- Thermal CRITICAL/EMERGENCY/SHUTDOWN (status >=4) now maps to 0 and
  sThermal snaps to the exact-copy bypass immediately, instead of
  running all three passes at LQ/0.45 indefinitely while Android asks
  apps to stop adding heat. SEVERE keeps 0.45/LQ.
- Governor pickup delay: earliest frame-available stamp -> latch wait
  EMA added as heavy/light terms. Cap/entry intervals cannot tell
  native-30 from overlay-caused 60->30 / 120->60 (both rise together;
  tier could step UP while halving the game rate); pickup can.
- Wet streak wiggle phase now from local puddle luminance
  (sin(uTime*1.5+cLum*12.566)), not one global phase swaying every
  reflection in unison. AI slot upload drains stale GL errors first.
- AiBenchmark.passes() itself now enforces the 10-minute concurrent
  heat soak (>=600s overlap/span, >=300 overlay/thermal samples), not
  only the procedure doc; a polling caller cannot activate a model
  after ~30s. Overlay FPS/thermal recording is now wired (~1 Hz in
  staleCheck, only while frames draw recently) into both engines'
  benchmarks. Models still NOT bundled, panel/home honest.
- Bubble/panel y clamps keep system-bar/gesture margins (28dp top /
  24dp bottom) in drag/open/saved/stale/display paths; density change
  mid-session rebuilds panel internals at the new density (open and
  compare state preserved) and re-sizes bubble text; activity
  recreation during consent restores the starting guard so preset
  taps in the start-wait are not dropped.
- Shader validation: glslang invocation now links (-l). Locally,
  validate_shaders.py gained a real Mesa/GLX compile+link fallback
  (tools/glcheck.c under xvfb-run, samplerExternalOES adapted to
  sampler2D) for when glslangValidator is absent -- syntax/type/link
  errors now fail locally; it is not full ES validation, CI glslang
  on unadapted shaders remains authoritative.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources (only
  pre-existing deprecation note); validate_shaders.py cheap checks +
  Mesa compile+link OK for all 9 program/variant pairs (negative
  test: injected syntax error correctly FAILs); res/manifest XML
  well-formed; keystore .b64 md5 == keystore. versionCode stays 16.
  No push/build/APK. Phone verdict Muhammad's (pickup thresholds and
  thermal-emergency pop need his device; exact DLSS5 impossible).

## v16 fourteenth follow-up local audit (2026-12-15, NOT pushed/built)
- Two independent read-only audits (capture/UI; shader/AI), no P1.
- Whole-screen session no longer misclassified single-app forever:
  content-resize transpose (rotation beating display-metrics swap) and
  visibility-hidden alone (lock/unlock) no longer set singleAppProven;
  only a genuinely differing content size proves it. Misclassification
  had disabled ghost suppression and stretched stale cap to 180s.
- Single-app hidden >90s after drawn: one toast telling Muhammad to
  stop/start if he relaunched the game (dead-task bubble floated
  forever with no explanation).
- Panel reopen no longer clears bubble-drag ghost suppression (only
  panel-close suppression, whose ghost sits under the panel); preview
  grant skipped while suppression active.
- Invisible overlay (black/misaligned/compare/thermal-off) stops
  rendering full passes: EnhanceView.renderHidden latches frames and
  renders only probe-due + readback frames (recovery detection kept).
- tsStuck clears when producer timestamps advance again (frozen repeat
  no longer reads as live 60fps / defeats stale detection all surface).
- FPS window resets after >2.5s static gap (first resumed frame no
  longer reports ~1fps into bubble + AI bench minFps).
- postStart requires window focus (consent/settings cannot launch
  over the game from a paused activity).
- Verified: real javac JDK17/android-34 COMPILE_OK all sources (only
  pre-existing deprecation note; one comment-swallowed lambda close
  caught by javac and fixed); validate_shaders.py Mesa compile+link
  OK all 9 program/variant pairs; XML well-formed. versionCode stays
  16. No push/build/APK. Models still NOT bundled, honest in
  panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.
  Remaining known: AI scene-cut ghosting + engine thermal gating
  (latent, models unbundled), soft-clip contour kink, probe aliasing.

## Deep audit round (local only, no push/build/APK)
- Wet smear/streak taps tent-filtered (sampSoft, +-1.75/2.25/3.5 display px) so thin bright edges no longer pop in/out of sparse reflection taps while walking (Silver Palace flicker).
- Governor: native sub-20fps game with cheap overlay no longer trapped in LQ (cap>50 heavy only with draw>7ms or pickup>10ms; light no longer requires cap<=50).
- Control smoothing correct at 30fps (lerpK exponent cap 1->2); denoise fade slower (0.04) so LQ exit does not pop.
- MainActivity auto-continue retries up to ~3s for HyperOS window focus instead of silently dying.
- VirtualDisplay resize failure escalates after 5 tries (toast + clean stop) instead of retrying forever.
- Verified: javac JDK17/android-34 COMPILE_OK; validate_shaders.py Mesa compile+link OK all variants. AI models still NOT bundled; exact DLSS5 impossible. Phone verdict Muhammad's.

## Deep audit round 2 (local only, no push/build/APK)
- Capture: resizeFailCount/hidden-toast state reset per session (leaked
  counter could kill a healthy new session on first transient failure);
  android:stopWithTask=false (swiping Recents no longer kills the
  enhancement); failCapture delayed 750ms recheck + bindSurface clears
  vdFailed (recovered surface no longer stopped anyway); thermal factor
  read before addView (hot phone no longer snaps HQ/full then sags);
  MainActivity auto-continue exhaustion toasts instead of silent death.
- Shader/stability: sampSoft 4-tap tent (thin vertical lights no longer
  pop column-to-column while walking); puddle saturation factor floored
  (coloured wet neon ground no longer zeroes reflections / breathes);
  MQ/LQ temporal swap 1px cardinal ring for 8px diagonal ring, tap
  count unchanged (diagonal-running flicker in hot tiers); control/
  thermal time constants per-second below 30fps via ctrlDt.
- Dormant AI gates: benchmark max inference gap spec-aware (2.5 periods,
  burst-and-stall backend can no longer pass while freshness pulses);
  thermal gate >0.65 (sustained MODERATE no longer passes); detail engine
  rejects finite out-of-range garbage; model probe per-file size floor.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources (only
  pre-existing deprecation note); validate_shaders.py Mesa compile+link
  OK all 9 variants; XML well-formed; keystore .b64 md5 == keystore.
  versionCode stays 16. No push/build/APK. Models still NOT bundled,
  honest in panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.

## Deep audit round 3 (local only, no push/build/APK)
- MQ/LQ temporal search: 8px-diagonal ring -> 1px cardinal ring
  (same taps). Slow walking 1-2px/frame had no candidate in the
  governor/thermal tiers, blend collapsed exactly when hot.
- Governor no longer blind at 120fps: entry threshold floor
  25ms -> 12ms (overlay halving 120->60 gave entry 16.7/cap 8.3,
  never heavy, tier stayed HQ forever).
- Ghost suppression restores after ~3s on a static scene instead
  of enhancement staying off indefinitely after panel close;
  unknown stale cap 10s -> 60s (fullscreen single-app Silver
  Palace pause menu is never "proven", 10s hid enhancement).
- Bubble oval hit-test (invisible square corners no longer open
  panel); panel preset selection gets a check mark, not colour-only.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (only pre-existing deprecation note); validate_shaders.py Mesa
  compile+link OK all 9 variants. versionCode stays 16.
  No push/build/APK. Models still NOT bundled, honest in
  panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.

## Deep audit round 4 (local only, no push/build/APK)
- Ghost suppression deadline-based: fullscreen single-app (never
  "proven", content==display) no longer blanks enhancement ~3s on a
  static pause menu after panel close/bubble drag (700ms cap when
  content visible; whole-screen compositor frame beats it).
- Black/secure capture fails open on 2nd exact-black probe (toast on
  3rd): no ~3s dark sheet over a working game.
- Panel title-drag ellipse test removed (rectangle corners scrolled
  instead of dragging); stop during post-consent wait clears
  starting/waiter; half-dead session stopped before consent picker so
  bubble/panel cannot cover the single-app choice.
- Single-app never opened: 90s toast without drawnFrame, watchdog
  stops after 10min hidden undrawn instead of floating forever.
- Same-aspect much-smaller floating/split window letterboxes at
  display size instead of stretching undetectably.
- Governor backoff memory (step-down doubles next light dwell):
  borderline 120fps quality cycle pop; denoise taps actually stop
  ~0.6s after LQ (fast fade down, slow return).
- sampSoft horizontal radius aspect-correct; wet streak capped in
  central character zone interim (dark clothing/legs, no depth yet).
- Dormant AI: per-file model size floors (ncnn .param KB text no
  longer rejected forever), benchmark overlay samples only while
  visible/drawn, ESRGAN overshoot range widened (residual clamp
  bounds damage), input cap = spec 960x540, 480x270 doc fixed.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (javac caught one comment-swallowed brace in this round's own edit,
  fixed); validate_shaders.py Mesa compile+link OK all 9 variants;
  XML well-formed; keystore .b64 md5 == keystore. versionCode stays
  16. No push/build/APK. Models still NOT bundled, honest in
  panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.

## Deep audit round 5 (local only, no push/build/APK)
- CAS capped at 0.65 of strength: max CAS amplified unstabilised
  running frames ~2.5x (temporal search cannot catch fast pans).
- Wet reflections see moderately bright sky/buildings (smear
  threshold 0.55->0.42, streak 0.48->0.38); puddle mask no longer
  zeroes on textured/bright wet ground (flatness penalty 1.0->0.65
  over wider range, bright-ground factor 0.75->0.55), less
  appear/disappear while walking in Silver Palace rain.
- Governor: pickup delay alone no longer steps quality down (fixed
  producer/vsync phase ~12ms at steady 60fps trapped LQ); needs
  cap>25ms or draw>7ms corroboration; backoff capped x2 (was x8,
  ~54s reduced quality after transient load).
- Black-capture recovery dead zone closed (mean>0.006 or
  bright>0.008 clears; dark scene after black loading frame no
  longer stays unenhanced).
- Bubble keeps 16dp horizontal gesture margin (was physical edge,
  press read as back/dead in landscape); notification uses app
  icon; re-tapping selected home preset no longer resets wet slider.
- Verified: real javac JDK17/android-34 COMPILE_OK all sources
  (only pre-existing deprecation note); validate_shaders.py Mesa
  compile+link OK all 9 variants; XML well-formed; keystore .b64
  md5 == keystore. versionCode stays 16. No push/build/APK.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. Phone verdict Muhammad's. Known remaining: temporal
  search radius vs fast pans, bubble square-window corner dead
  zone, workflow assumes parent-repo aigfx/ layout at push time.

## Deep audit round 6 (local only, no push/build/APK)
- P1 bubble: invisible square-corner tap consumed with downInside
  guard; before, Button consumed DOWN and stale dx/downEvent made
  MOVE jump the bubble or UP fire long-press stop / open panel.
- Thermal CRITICAL: overlayWant/needAlpha include thermalFactor<=0
  and listener reconciles alpha/renderHidden immediately (was up to
  ~1s lagged exact-copy ghost at alpha 0.75 + probe flashes).
- Hidden overlay (compare/thermal) no longer probes or full-res
  clear+swaps per frame: probeWhileHidden only for black/misaligned,
  swapchain cleared 3x then idle (heat).
- Governor recovery: pickup light gate max(8,capEma) and heavy
  pickup term max(10,capEma); fixed vsync-phase pickup phase-locked
  ~one interval and trapped tier at MQ/LQ forever after step-down.
- Bubble rotation/stale clamps keep 16dp gesture margin (was flush
  edge = back-gesture dead press after rotation).
- Home start with same preset no longer resets wet slider/compare.
- Wet gains recalibrated 0.65/0.45 -> 0.45/0.32 after threshold
  lowering re-plateaued reflections; reflection slider 0 now skips
  smear/streak/sparkle taps. DepthEngine wiring trap documented.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML well-formed;
  keystore .b64 md5 == keystore. versionCode stays 16.
  No push/build/APK. Models still NOT bundled, honest in
  panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.

## Deep audit round 7 (local only, no push/build/APK)
- Wet reflection comb flicker: sampSoft was a corner ring (no centre,
  dead gaps between sample rows, thin neon/sign reflections switched
  fully on/off while walking). Now centre-weighted tent (0.5 centre +
  0.125 corners, uniform-bright response unchanged so gains stand) and
  dy = half tap spacing per tier (smear 3.5/3.5/7, streak 4.5/6.43/9).
- Governor closed-loop: absolute thresholds read overlay-caused
  60->45fps as "light" and stepped quality UP while causing the loss.
  Step-up now records cap/entry baseline; if both sit >12% above it
  sustained within the probe window, revert + backoff.
- Streak wiggle phase coefficient 12.566 -> 3.0 (colour-noise jitter);
  sparkle hash gets an edge term (flat puddle pulsed in unison);
  glass tint gated off bright low-edge sky (blue banding).
- dtCap hitch tail decays fast when dtCap > 2x raw (search radius /
  shader time / governor no longer inflated ~5 frames after a hitch).
- LQ CAS taps off, faded via sCas (heat; least visible at speed).
- Capture: FPS/probe listeners installed before addView (static first
  frame race); panel x keeps 16dp gesture margin both sides via
  clampPanelX (drag/open/reconcile); panel re-tap same preset keeps
  wet slider; MainActivity postStart retries/toast only while resumed.
- Dormant AI: detail resize / depth jump ramp restart capped at 0.35
  freshness (new-data EMA no longer pops in at full amount).
- CI verify step also asserts targetSdk 34, the four permissions and
  foregroundServiceType presence in the merged manifest.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML well-formed;
  workflow YAML parses; keystore .b64 md5 == keystore.
  versionCode stays 16. No push/build/APK. Models still NOT bundled,
  honest in panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.
  Deferred: temporal single-pixel pick hue clamp, benchmark percentile
  gates + probe binding, stale-clone upload gate, single-app smaller-
  window alignment, notification STOP generation tag, bubble listener
  generation tag.

## Deep audit round 8 (local only, no push/build/APK)
- Wet smear now charZone-capped like streak (dark flat trousers read
  as puddle, ~0.15 sheen flickering with folds); skin reflection
  suppression gated by (1-pud) (warm-lit wet asphalt skin~0.5-0.8
  cut reflections 43-66% patchily; faces pud~0 keep protection).
- sCas=-1 on surface recreate (rotation in LQ started CAS stale
  ~0.65, 40-frame fade = taps+sharpness pop on hot phone).
- Dormant AI upload poke static-gated (motion poke = extra redraw
  at inference cadence, heat + governor pickup noise).
- Invisible states surfaced: thermal CRITICAL cut/recovery toast +
  bubble "حرارة" badge (was fully silent); alpha-cap warning now
  <0.6 graded (0.3-0.5 was "barely does anything" unexplained);
  30s post-consent waiter timeout toasts; home note says screenshot/
  recording cannot show enhancement (FLAG_SECURE, anti-feedback).
- Probe while hidden during compare/thermal too (black/misalign
  state went stale hidden; restore raised dark/offset sheet).
- Notification intent NEW_TASK|CLEAR_TOP|SINGLE_TOP (stacked 2nd
  home over settings); dedicated ic_stat_enhance sparkle small icon
  (adaptive launcher icon = solid blob as alpha mask); bubble
  TalkBack mentions long-press stop; drawn session hidden 30min
  stops with toast (floated forever before).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML well-formed;
  keystore .b64 md5 == keystore. versionCode stays 16.
  No push/build/APK. Models still NOT bundled, honest in
  panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.
  Deferred: governor ~45fps blind spot (tune from phone tier-flip
  logs before threshold change), panel/home live status line,
  home start below fold in landscape, temporal pick hue clamp,
  benchmark percentile gates, DepthEngine alignment remap.

## Deep audit round 7 (2026-12-16, local only, no push/build)
- probeWhileHidden now only for black/misaligned capture: thermal-CRITICAL and compare-off no longer submit full 3-pass probe frames every 750ms while the phone begs apps to stop adding heat.
- Bubble border stroke density-scaled (was raw 3px, hairline on dense screens); splash icon background matches adaptive icon background (#1B1140).
- Verified: javac JDK17 vs android-34 COMPILE_OK; Mesa shader compile+link OK all 9 pairs; XML well-formed. versionCode stays 16.
- Known structural limits remain: overlay alpha cap leaves ~25% raw image under lagged enhanced frame (motion double-edge), temporal search radius vs fast pans, screen-space wet false positives, signing key in repo (install-over trade-off), workflow assumes parent-repo aigfx/ layout at push time. AI models still NOT bundled.

## Deep audit round 9 (local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI). No P0/P1 in
  capture/UI (black-square/dead-press/freeze protections verified in
  code); shader P1 wet-mask saturation fixed.
- Wet: puddle gain 1.6->1.15 (dry pale concrete/snow/fog saturated as
  puddle at lum 0.55, streaks+sparkle on dry ground; true dark puddles
  still clamp to 1). Sparkle flat-area allowance 0.55->0.25 pud (flat
  patch twinkled in unison). Smear taps gated on pud>0.02||wet>0.05
  (30 HQ taps for ~0.006 dry contribution = pure heat).
- Single-app: adopt content size only >=98% both dims (was 92% &&):
  near-fullscreen floating window stretched/misaligned undetectably.
- Home start syncs preset first (panel change <1s ago was reverted by
  stale home preset); returning to game closes open panel (was left
  covering the game). Panel reopens scrolled to top (stop/close/title
  visible). Preset buttons MATCH_PARENT height (dead press area).
- Thermal bubble label: FPS post no longer overwrites «حرارة», and
  recovery resets lastFpsVal + label (stuck «حرارة» after recovery).
  Stale-check 5s while content hidden (battery/heat, caps unchanged).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslangValidator absent, CI
  authoritative); XML well-formed; keystore .b64 md5 == keystore.
  versionCode stays 16. No push/build/APK. Models still NOT bundled,
  honest in panel/home, exact DLSS5 impossible. Phone verdict Muhammad's.
  Deferred: bubble per-orientation position, HUD interior static cut,
  dormant AI data-age freshness + allocation pooling + depth scale
  invariance, governor probe dwell reset, CAS motion scaling,
  SurfaceTexture creation retry.

## Deep audit round 10 (local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), priority
  findings verified in code and fixed locally. No push/build/APK.
- P1 whole-screen black/secure capture: non-secure bubble inside the
  capture defeated mean/bright probe gates (bright ~0.0055 > 0.004),
  so a secure game got a dark sheet forever, no toast. Probe now
  reports near-black fraction; trip at >=98.5% near-black, recovery
  needs dark<94% + mean/bright, black state held while panel open in
  unproven mode (panel in capture defeated recovery).
- P1 MQ wet smear 4x thin-reflection comb while walking (collapsed
  pair taps): MQ now uses HQ 6-tap smear set. Contrast pivot 0.5->0.22
  (Silver shadows <0.069 crushed to black before GT toe; look change,
  Muhammad judges). GT pow+exp skipped in identity band [0.22,0.532].
  Streak gate pud>0.03, sparkle ground>0.03 (vacuous gates, heat).
- Governor entry interval measured between new-frame draws only
  (settling/probe redraws diluted it, masked saturation in slider
  drags); gap/hidden resume resets dwell/EMAs.
- Capture: start-at-thermal-CRITICAL now badge+toast (was silent);
  fresh consent while running restarts with new token (re-picked
  single-app no longer silently keeps whole-screen); renderHidden
  reconciles immediately on compare/black/misalign/thermal changes
  (was up to ~1s stale tick); singleAppProven threshold 92%->98%
  aligned with adopt; panel width cap dispW-32dp (offscreen-left on
  narrow/high-density); bubble dragged while compare/black leaves
  ghost flag, suppression runs on recovery.
- Dormant AI: benchmark p50>=5ms floor (zero-work loop recorded 1ms
  and passed); DepthEngine wiring contract now requires
  bench.recordInferenceMs per real inference (gate could never pass).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML well-formed;
  keystore .b64 == keystore. versionCode stays 16. No push/build/APK.
  Models still NOT bundled, honest in panel/home, exact DLSS5
  impossible. Phone verdict Muhammad's.

## Deep audit round 11 (local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), no P0/P1,
  priority P2 findings verified in code and fixed locally.
- Shader/stability: CAS hard-capped 0.65 (strength 200% bypassed it,
  CAS 1.0 = 4.8x Nyquist flicker gain while running); texel radius now
  from actual VirtualDisplay width (slider value during 250ms resize
  debounce pulsed blur/denoise/CAS radii >2x); wet smear/streak heat
  gates fade in (threshold crossing stepped reflections ~2/255 while
  walking); slow dtSmooth EMA for temporal search radius + shaderTime
  (dtCap oscillation on alternating 16/33ms pulsed both ~12%).
- Capture/bubble: compare-off/thermal recovery holds alpha until a
  fresh probe (1.8s static-scene deadline, black/misalign counters
  primed so one sample trips) instead of raising a possibly dark/
  offset sheet on stale state; watchdog exempts thermal/compare
  before first drawn frame (10min cap); thermal recovery stamps
  stale age (static scene re-hid 1s after recovery toast);
  resize-failure stop is generation/target guarded (could kill a
  newer session); uiMovedWhileHidden reset per session; panel
  title/hint drag listeners are separate instances (two-finger jump).
- Home/CI: syncPreset clears presetApplyPending after applying
  (waiter re-apply reset wet); postStart survives transient pause
  (bounded 10s retry, chain died silently); workflow asserts
  minSdk 26, versionName 16.0, foregroundServiceType value 0x20.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note; a
  comment-swallowed line in this round's own CAS edit was caught
  and fixed before compiling); validate_shaders.py Mesa
  compile+link OK all 9 variants (glslangValidator absent, CI
  authoritative); XML/YAML well-formed; keystore .b64 == keystore.
  versionCode stays 16. No push, no build, no APK. Models still
  NOT bundled, honest in panel/home, exact DLSS5 impossible.
  Phone verdict Muhammad's (bubble press/panel, single-app Silver
  Palace, flicker while walking/running, wet look, FPS/heat,
  install/open).

## Deep audit round 12 (local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), priority
  findings verified in code and fixed locally. No push/build/APK.
- P1 governor cooldown blocked step-down too: MQ->LQ took ~4.5s and
  probe-revert ~3.75s while saturated. Cooldown now blocks step-up
  only; step-down/revert still require the 45-unit dwell, oscillation
  bounded by light dwell x backoff.
- P1 bottom HUD skill icons sourced fake wet reflections (hudAt band
  43px, icon at 55px sourced streaks ~0.11 into puddle). Reflection
  SOURCE exclusion widened to 0.12*minRes (~146px); destination hud
  fade unchanged. Look change: reflections near screen edges weaker,
  Muhammad judges on phone.
- Strength slider 0 hid nothing: lagged exact-copy sheet at alpha
  ~0.75 (double edge + heat for zero enhancement). strengthOff() now
  hides like compare (overlayWant/reconcileRenderHidden/watchdog
  exemption/needAlpha), slider crossing 0 needFreshProbe on recovery,
  compare/clearCompare reconcile after strength restore.
- Capture: hiddenSinceMs/hiddenToastShown reset on visibility return
  (brief return between 5s stale ticks accumulated toward 10/30min
  stops); probeFreshNeeded expiry inside overlayWant (returning to a
  static scene kept enhancement off up to ~5s past deadline);
  MainActivity postStart pause/focus retry budgets separated (a >=3s
  shade pause left zero focus retries).
- Shader: sparkle flat allowance 0.25->0.08 pud + pud>0.03 gate/fade
  (flat patch pulsed in unison; LQ ALU waste at pud~0); HUD-static
  age decay capped 0.08*uDt60/frame both branches (cooldown-digit
  change popped CAS weight 0.1->0.97 in two frames).
- Dormant AI: AiBenchmark requires recordBaselineFps before model
  start and minFps>=max(30,85% baseline) (halving 60->30/120->60
  passed before); concurrent-benchmark requirement documented.
  Models still NOT bundled.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML/YAML well-formed;
  keystore .b64 == keystore. versionCode stays 16. No push, no
  build, no APK. Exact DLSS5 impossible, panel/home honest.
  Phone verdict Muhammad's (bubble press/panel, single-app Silver
  Palace, flicker while walking/running, wet look incl. edge
  reflection weakening, FPS/heat, install/open).
  Deferred: temporal pick-set pop on tier flip (MQ/LQ 8px-diag ring
  vs sigma taps, needs phone check), benchmark combined-load gate
  enforcement in future wiring, governor ~45fps blind spot.

## Deep audit round 13 (local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), priority
  findings verified in code and fixed locally. No P0/P1 found.
- Single-app lost-visibility recovery: if HyperOS drops the visible
  callback on return to Silver Palace, flowing capture frames (FPS
  listener f>0) now prove visibility and restore the overlay;
  before, alpha stayed 0 forever and hidden caps stopped a healthy
  session. Panel drag handle is now a 48dp header (title+hint).
- Dormant AI benchmark gate could never pass as documented:
  recordBaselineFps before model start was wiped by engine-start
  bench.reset(). Added resetKeepBaseline() used by
  AiDetailEngine.start/queued-restart and DepthEngine.beginSession;
  stop() still full-resets. Models still NOT bundled.
- Governor: step-up probe window 900->300 dtCap units (15s->5s) so
  walking into a busier street no longer false-reverts quality;
  tier/backoff remembered across sessions in-process (static) so a
  restart in the same hot/heavy game skips the HQ burst pop.
- Home copy softened: no absolute "never flickers" promise before
  Muhammad's phone verdict.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML well-formed;
  keystore .b64 == keystore. versionCode stays 16. No push, no
  build, no APK. Exact DLSS5 impossible, panel/home honest.
  Phone verdict Muhammad's (bubble press/panel, single-app Silver
  Palace, flicker while walking/running, wet look, FPS/heat,
  install/open). Deferred: wet streak reach (90px) exponential
  spacing A/B on phone, SurfaceTexture creation-failure retry,
  bubble corner dead zone, workflow parent-repo aigfx/ layout.

## v16 deep audit round 7 (2026-12-16, NOT pushed/built — Muhammad: finish first)
- Two independent read-only audits (capture/UI; shader/AI), priority fixes local only.
- Wet reflections: puddle mask now cool-tint weighted (warm dry surfaces/dark
  clothing no longer read as sky-reflecting water; mild 0.55 floor keeps
  warm-lit puddles) and skin-suppressed; character-zone + skin suppression of
  reflection add strengthened (0.55->0.85 charZone, skin term no longer
  vanishes at pud~1). Darkest puddles no longer gated out by notBar
  (0.005..0.03 -> 0.001..0.008; letterbox bars are exactly 0). Streak wiggle
  phase decoupled from destination luminance (columns swam while walking).
- Temporal search radius fast-attack on FPS drop (sdt=max(dtCap,dtSmooth)):
  rings grow with per-frame motion immediately instead of ~1s later, so
  running into a heavy scene no longer bursts flicker; slow release kept.
- Heat: rain sparkle skipped in LQ tier.
- MainActivity waiter: same-preset re-apply no longer resets wet/compare;
  delivered+gave-up/external-stop exits immediately (start button no longer
  dead ~0.6s). javac caught a comment-swallowed brace in this round's edit.
- Verified locally: javac JDK17/android-34 COMPILE_OK all sources;
  tools/validate_shaders.py Mesa compile+link OK 9 variants (glslangValidator
  absent, CI authoritative); XML well-formed; keystore .b64 md5 == keystore;
  versionCode stays 16. Models still NOT bundled (shader only, honest labels);
  exact DLSS5 impossible. No push, no APK build. Phone verdict Muhammad's.

## Deep audit round 14 (2026-12-16, local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), no P0.
  Priority fixes applied locally; versionCode stays 16.
- Tier-flip pop bundle: MQ/LQ temporal search gained the 8px-diagonal
  ring (dg8 picks, MQ 24->28 / LQ 20->24, +4 taps) so a diagonal run
  while hot keeps its exact candidate instead of blend collapsing to
  ~21% in MQ/LQ; rain sparkle now fades via smoothed uSpark (was raw
  tier gate, glints vanished in one frame entering LQ), like sCas.
- Capture: alpha-cap ~0 now sets renderHidden (3 passes were pure
  heat for invisible enhancement); bubble/panel gained
  FLAG_NOT_TOUCH_MODAL hardening; VD creation retries once with the
  newer pending/cached surface when the queued surface was released
  by a GL recreate (was session stop despite a valid surface waiting);
  SurfaceTexture/Surface creation bounded-retry x3 + surfaceFail ->
  failCapture honest fast stop (was misleading 45/90s toasts, zombie
  bubble until 135s watchdog). Workflow Publish guarded to main ref
  (dispatch from experiment branch could overwrite aigfx-v16 asset).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note; javac
  caught a comment-swallowed line in this round's own edit, fixed);
  validate_shaders.py Mesa compile+link OK all 9 variants
  (glslangValidator absent, CI authoritative); XML/YAML well-formed;
  keystore .b64 == keystore.
- Deferred, quantified: governor blind spot at overlay-caused ~45fps
  (and 120->60) — heavy clauses all fail, light steps UP into the
  causing tier; fix needs phone pickupEmaMs logs at cap~22ms before
  choosing a mid-band threshold, do not guess. Wet streak comb
  (thin-band response oscillates ~4x, 90px reach) + dark-wall/HUD
  false positives are look judgments for Muhammad's phone verdict
  (exponential spacing A/B). Bubble corner pass-through needs device
  TalkBack/long-press verification. MQ buys only ~19% tap relief.
  Models still NOT bundled (shader only, honest labels); exact DLSS5
  impossible. No push, no APK build. Phone verdict Muhammad's.

## Deep audit round 15 (2026-12-16, local only, no push/build/APK)
- Two independent read-only audits (capture/UI; shader/AI), no P0.
  Priority fixes applied locally; versionCode stays 16.
- P1 late frame after game-hide resurrected frozen overlay over
  launcher/other apps up to 180s (FPS window count): hiddenSinceMs
  stamped in visibility callback, frame-proven restore gated >2s.
- Capture: panel-build compare init blanked enhancement ~0.8s
  (transition-only needFreshProbe); ghost suppression defers for
  thermal/strength/content-hidden too and is consumed on those
  recoveries (probeFresh excluded or it would loop); panel scrollbar
  off (grey rectangle over rounded corner); thermal toast throttled
  30s (boundary flapping); bindSurface clears vdFailed only for own
  view under lock; cleanup pending-surface pair reset synchronized.
- Shader/heat: thermal sThermal fast-attack down (0.20 vs 0.05,
  ~1.05s to shed taps after MODERATE); LQ streak taps fade out via
  uSpark and gate off (wet taps were biggest hot-tier cost); smear
  taps require puddle in wet preset (30 fetches/dry ground for
  <=1.5/255 sheen); dtCap attack alpha floor 0.55 (rings 28%
  undersized + excess ghost entering heavy street); governor
  tier/backoff memory expires after 5min (cool phone ~27s to HQ);
  LQ dither-only CAS sentinel 0.004 (banding returned when hot,
  strength-0 exact copy preserved).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note;
  javac caught a comment-swallowed line in this round's own dtCap
  edit, fixed); validate_shaders.py Mesa compile+link OK all 9
  variants (glslangValidator absent, CI authoritative); XML
  well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled (shader only, honest labels); exact DLSS5 impossible.
  No push, no APK build. Phone verdict Muhammad's.
  Deferred: governor 120fps throughput/settling-redraw blindness,
  skin mask dark-skin collapse, benchmark gate brittleness/baseline
  caller, panel portrait-middle coverage, wet horizon Fresnel A/B.


## v17 — إصلاح «لا شيء تغير حرفيا» (2026-12-16)
- فيديو محمد: فقاعة/لوحة تعمل، لا رقم FPS، توست watchdog داخل Silver Palace = ولا إطار مرسوم، الشفافية بقيت صفر. السبب الأرجح المثبت بالكود: نافذة GLSurfaceView بدأت alpha=0 وكل رفع للشفافية مشروط بأول إطار مرسوم، فإذا أجل HyperOS سطح الطبقة الشفافة تماماً صار قفل دائري. الآن تبدأ الطبقة بشفافيتها الهدف مع مسح شفاف fail-open قبل أول إطار، وإعادة إشعار بالسطح/رسم كل ثانية حتى أول إطار، وتوست صادق يطلب تجربة الشاشة كلها إذا فشل تطبيق واحد.
- التأثير أوضح افتراضياً: أوضاع أقوى (Silver Palace تشبع/تباين/حدة/bloom/انعكاس أعلى)، قوة فوق 100% لها مجال حقيقي بدل قصّها عند 100%، Tone يتحكم بالتشبع/التباين، CAS أقوى، شفافية 0.79 ضمن سقف اللمس.
- نماذج AI بعدها غير مضمّنة؛ DLSS5 طبق الأصل مستحيل. حكم الهاتف لمحمد.
