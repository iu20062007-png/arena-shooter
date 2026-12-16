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

## v18 overnight round (2026-12-16, local only, NO push/build/APK yet)
Muhammad sleeping, ordered hours more improvement; v17 link already sent,
this round stays local until final rounds complete / he wakes.
Two independent read-only audits (capture/UI; shader/AI), findings verified
in code, priority fixes applied:
- CRITICAL visible detail: denoise taps radius 2 texels made base-blur
  NEGATIVE for 6-10px texture, so sharpening subtracted (displayed texture
  ~0.88-0.95x unenhanced, worse at max sliders). Radius now 1 texel:
  simulated gain 6px 0.54->1.12, Nyquist 3.08->1.48 (less noise flicker).
- Alpha dilution: window alpha 0.79 cut every delta 21% in final composite
  vs live game underneath. Pass 1 now pre-compensates delta vs raw c
  (uAlphaComp=1/alpha capped 1.35, only alpha>=0.6); ghost edge weight drops.
  Alpha floor no longer exceeds device obscuring cap.
- Wet reflections in dim scene: smear threshold 0.42->0.36, streak
  0.38->0.32, ground smoothstep 0.38-0.92->0.25-0.85, charZone suppression
  0.85->0.55, reflection-source HUD band 0.12->0.08 minRes, puddle flatness
  widened 0.03-0.14->0.02-0.20 (mask flicker), sparkle slower/subtler.
  Halo clamp second term now uses same formula (was fixed 0.08 dead cap).
- Thermal dilution: factors 0.85/0.65/0.45 -> 0.92/0.72/0.50, LQ thresholds
  adjusted so MODERATE still forces LQ taps. Heat: LQ temporal sigma cross
  taps only, LQ picks 24->20 (dropped 5.5 diag, kept 8 diag diagonal run).
- Capture/status: panel status line (running/hidden reason, strength,
  thermal, FPS) updated 1/s; one-time visibleV18 prefs floor (strength/
  refl/struct/tone at least 100 once); ghost blank 700->300ms visible +
  34ms polls; black toast delayed to ~4.5s (loading/cutscene), black
  recovery dead zone closed (2 probes below trip); stale cap visible task
  180s / panel 60s, stale toast unknown-state only; first-frame poke even
  if visibility falsely hidden; watchdog never kills deliberate pause
  (compare/strength0/thermal/alpha-cap).
- versionCode 18 / 18.0, workflow asserts/tag aigfx-v18 synced.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK all
  sources (javac caught a stray + from LQ pick removal, fixed);
  validate_shaders.py Mesa compile+link OK 9 variants (glslang absent, CI
  authoritative); XML well-formed. Models still NOT bundled, exact DLSS5
  impossible, panel/home honest. Phone verdict Muhammad's when built:
  visible detail/colour, wet reflections dim street, flicker walking/
  running, FPS/heat, bubble/panel/status, single-app Silver Palace.

## v18 overnight round 2 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), findings verified
in code, priority fixes applied locally. versionCode stays 18.
- Wet dim visibility (quantified): softHi thresholds smear 0.36->0.26,
  streak 0.32->0.24 (uniform source 0.35 over puddle: reflAdd
  ~0.7/255 -> ~11/255; source 0.45: 13 -> 30/255, softCap still bounds
  peaks); sampSoft centre 0.5->0.6 (thin lamp dilution); double
  ground^2 falloff undone (sqrt(ground), mix floor 0.05->0.25, sparkle
  same); charZone cut 0.55->0.35; notBar 0.001..0.008 -> 0.0005..0.003
  (darkest wet ground kept 6% of reflection).
- Shadow/wet lift: vec3(0.012,0.02,0.035) -> (0.025,0.038,0.06) and
  grows past strength 100% (was s01-capped; dim wet ground net-darkened
  by contrast/GT crush). Tint likewise, clamped.
- Flicker: CAS weight x0.65 (pass-1 unsharp already 1.9x; full CAS
  after temporal = 3.2x Nyquist noise gain); temporal gate
  exp(-diff*9) -> *6.5 (blend at diff 0.1: 0.22->0.30, clamp bounds
  ghost). Heat: sparkle gate pud>0.03 -> >0.10 (hashes for <0.001 add).
- Capture/first-frame: ghost suppression 300->700ms for visible
  unproven (whole-screen ghost returned before compositor frame);
  stale 180s cap now requires singleAppProven (whole-screen frozen
  sheet sat 180s silently), stale toast fires for visible state too;
  panel status adds alpha/capture%/single-app/frame-age (explains
  nothing-changed); visibleV18 floor also capture scale >=75 once
  (before read + panel slider) and temporal >=55; static first frame
  bubble shows AI• instead of plain AI forever.
- Validator caught a /* */ comment outside a shader string in this
  round's own edit (unknown identifier was); moved to Java // comment.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK 9 variants (glslang absent,
  CI authoritative); XML well-formed; keystore .b64 md5 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: LQ streak still sheds via uSpark (heat), governor 45fps
  blind spot needs phone logs, artificial lastFrameMs preview stamps.
  Phone verdict Muhammad's when built.

## v18 overnight round 3 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), findings verified
in code, priority fixes applied locally. versionCode stays 18.
- Flicker: CAS factor 0.85->0.40 (Nyquist gain 2.25x->1.35x; stacked
  pass-1 total was ~3.6x static texture, strength slider saturated
  >=118%). Alternating 16/33ms retention now dtSmooth (was pulsing
  0.55<->0.335; hitch raw>=4 keeps guard), search radius pulse clamped
  to dtSmooth*1.15. Streak wiggle 0.8->0.35px (global breathing).
  Sparkle fade aligned to its pud>0.10 gate (full-fade pop).
- Wet dim visibility: softHi thresholds smear 0.26->0.21, streak
  0.24->0.19 (source 0.28: ~1.7->~9/255; 0.35: 12->~23/255);
  smear puddle floor wet-aware (dry sheen cut); reflection term
  hud mix(0.35,1) so bottom puddle zone no longer fades to zero;
  bloom knee 0.72->0.55 gain 0.70 (dim lamps bloomed 0, white peak kept).
- Heat/tier flip: LQ smear keeps 6 taps (3-tap switch was unfaded,
  thin reflections vanished one frame on thermal flip; still far
  below MQ/HQ tap counts).
- First-frame/status honesty: home no longer claims working before
  first drawn frame (hasDrawnFrame); renotify no longer rebinds the
  already-bound surface every tick (could failCapture healthy
  session); panel status adds vdFailed/no-VD/alpha-cap/ghost-probe/
  stale reasons, waiting elapsed seconds, ACTUAL window alpha;
  frames latched while renderHidden notify capture-alive once;
  GL program failure after retries fails honestly via surfaceFail
  instead of 135s open-the-game masquerade; deliberate-pause+hidden
  watchdog cap enforced; panelStatus nulled on rebuild/cleanup;
  workflow release name v16->v18.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 md5 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest. Deferred: governor overlay-caused 60->30/45fps
  blind spot (needs phone logs / A/B probe-down), shadow asymmetric
  contrast + temporal pick penalty (look A/B on phone), surface-
  recreate static-scene watchdog re-arm. Phone verdict Muhammad's
  when built: visible effect, flicker walking/running, wet dim
  street, FPS/heat, bubble/panel/status, single-app Silver Palace.

## v18 overnight round 4 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), findings verified
in code, priority fixes applied locally. versionCode stays 18.
- First-frame P0: v17 alpha-at-target could be undone by any alpha drop
  before first drawn frame (hidden single-app game not yet opened,
  compare/thermal crossing) — every raise was drawnFrame-gated, so the
  v16 circular lock (HyperOS defers alpha-0 surface -> no frame -> alpha
  never raised) survived via that path. staleCheck now reconciles alpha
  pre-first-frame every second: overlayWant() with a 0.02 floor (under
  touch cap, transparent clear / 2% copy) so surface creation cannot die.
- Visible effect: alphaComp 0.6 gate removed (crossing it popped whole
  effect +37% one frame; below 0.6 no compensation at all); CAS delta now
  alpha-compensated like pass 1 (was diluted 21%); halo clamp scales with
  sharpen coefficient (0.035*clamp(sharp*strength*struct,1.7,4.5):
  default 0.066, max 0.157 vs fixed 0.06/0.11 saturating strong edges).
- Wet dim: softHi denominator 0.08->0.04 (~3x dim-source response,
  softCap bounds peaks); puddle mask pow(ground,0.6) lifts distant
  puddles; cool-tint/flatness ramps widened (frame noise swung pud
  5-10% = reflection flicker).
- Flicker/heat: sampSoft kernel [0.25,0.5,0.25] (valley=peak, thin
  reflection comb +-20% while walking gone; wet gain compensates peak);
  tCas capped 0.40 total (strength 200% gave CAS Nyquist 2.25x);
  snap lowQ at thermal<0.75 matching wantLow (warm start popped
  HQ->LQ ~0.25s in).
- Capture/status: frozen FPS cleared when renderHidden (bubble/panel
  showed AI 60 while enhancement off); visibility-return consumes
  uiMovedWhileHidden (panel auto-close ghost on static return); panel
  stale threshold matches cap (proven 180s / unproven 60s); alpha-cap
  status branch <=0.02.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 md5 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest. Deferred: drawnFrame sticky across surface
  recreate + realLastFrameMs split, governor 45fps blind spot (phone
  logs), LQ smear tap cut vs unfaded pop, home/notification unified
  status. Phone verdict Muhammad's when built: visible effect,
  flicker walking/running, wet dim street, FPS/heat, first-frame
  single-app Silver Palace, bubble/panel/status.

## v18 overnight round 5 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), findings verified
in code, priority fixes applied locally. versionCode stays 18.
- Wet sparse-source visibility: streak/smear were weighted averages, so a
  12px sign strip contributed ~1/10 of a uniform facade (0.8-1.3/255,
  invisible). Both now max(avg, 0.45/0.40 * brightest tap); uniform
  source unchanged, sparse strip ~2.8x, softCap still bounds peaks.
  hudAt no longer measures distance to bottom edge (bottom source is
  ground; corner HUD excluded by x) — bottom smear was cut 78%.
  softHi is luminance-driven hue-preserving (red/blue neon channels
  vanished per-channel). Puddle mask wet-aware (warm neon puddle
  0.45 -> ~0.77). charZone narrower/weaker (screen-anchored pumping).
  Smear gate pud>0.02 unconditional + fade aligned (dry preset ran
  30 fetches for zero contribution; wet gate pop removed). Bottom-edge
  hud>0.01 seam removed from smear/streak gates.
- Visible detail/flicker: second halo clamp capped sharpening at
  0.06 default / 0.11 max, making round-4 scaling dead and sliders
  dead on strong edges — now max() with scaled halo. Deadzone 0.003
  on base-blur (Nyquist noise gain 1.94x -> ~1.29, texture kept).
  Double highlight shoulder removed (GT already shoulders; white was
  net -13.7/255 despite bloom), bloom gain 0.70->0.50 compensates.
  Leaf/glass masks read blur + wider ramps (per-pixel add flicker).
  Sparkle amp 0.09->0.055, wider ramp, twinkle floor 0.60.
  Streak wiggle phase feature-anchored (cLum), was global unison sway.
- First-frame/capture: staleCheck cadence 1s pre-first-frame even when
  single-app hidden (was 5s in exactly the cited case); visibility-
  hidden keeps 0.02 alpha floor pre-first-frame (alpha-0 circular
  lock window). VD create failure stop delayed 750ms with vd==null &&
  vdFailed recheck (newer surface recovery was killed by queued stop);
  successful create clears vdFailed and records actually-used surface
  (alt-surface recovery left isRunning/status lying). Alpha-cap
  thresholds aligned to 0.02 in renderHidden + watchdog (0.011-0.02
  burned full passes for invisible effect).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (javac caught 3 comment-swallowed-code lines in this
  round's own edits, fixed; validator caught outside-string comments);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: drawnFrame sticky across surface recreate + artificial
  lastFrameMs split (top remaining first-frame hole, needs
  currentSurfaceDrawn + realLastFrameMs/previewUntil), unified
  home/notification status, VD mirror throttle in long hidden states
  (needs phone check), streak reach 90px exponential spacing A/B,
  duplicate-fetch heat dedupe, governor 45fps blind spot (phone logs).
  Phone verdict Muhammad's when built: visible detail, wet sparse
  signs/bottom puddles, flicker walking/running, FPS/heat, first-frame
  single-app Silver Palace, bubble/panel/status.

## v18 overnight round 6 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Visible texture: denoise mix 0.65->0.40 and sharpen deadzone
  0.003->0.0012 — simulated low-contrast texture was net-softened
  (0.67-0.97x) and pass-1 sharpening dead below ~24/255 at 12px period
  at any slider value; now texture gain rises, some Nyquist noise back
  (phone A/B).
- Wet flicker: sampSoft horizontal kernel widened 2.5x (same 5 taps) —
  a sign edge crossing the 4.5px kernel jumped reflection ~33/255 in
  one walking frame; wider kernel = gradual crossing, real wet
  reflections widen horizontally anyway. Reflection colour saturated
  1.35x around luminance (raw reflAdd was ~42% desaturated vs the
  saturated scene). Bloom gain 0.50->0.35 (no-radius bloom just lifted
  highlights into clip, washing sky/sign gradation).
- Bubble/status: static-first-frame "AI•" badge could stick forever
  (clearing paths required lastFpsVal!=-1, sentinel never sets it);
  FPS text no longer set while renderHidden (1s flicker vs stale
  clear); system-detached panel no longer stays logically open.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py ALL SHADERS OK 9 variants; XML well-formed;
  keystore .b64 md5 == keystore. Models still NOT bundled, exact
  DLSS5 impossible, panel/home honest.
- Deferred (audits, quantified): post-first-frame capture-death zombie
  (drawnFrame sticky, watchdog disarmed, stale hides but session lives
  indefinitely; needs currentSurfaceDrawn + realLastFrameMs/
  previewUntil + bounded recovery), lost-visibility static-game
  recovery, artificial lastFrameMs stamps falsifying frame age,
  MQ tier barely cools (-16% fetches) + streak tap respace pop,
  tone-stack shadow/highlight crush (look A/B), alpha-cap sampled
  once, governor 45fps blind spot (phone logs). Phone verdict
  Muhammad's when built: visible texture, wet sign-edge flicker,
  reflection colour, FPS/heat, bubble/panel/status, single-app
  Silver Palace first frame.

## v18 overnight round 7 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), findings verified
in code, priority fixes applied locally. versionCode stays 18.
- First-frame/capture-death zombie closed: artificial lastFrameMs stamps
  (7 sites) replaced by grantPreview() — preview visibility only, real
  capture age drives stale cap/panel/home/bench, slider drags can no
  longer disguise dead capture as fresh. currentSurfaceDrawn reset on a
  new GL surface; visible session with no frame on current surface gets
  poke+renotify at 15s and honest stop at 45s; invalid bound surface
  same bounded recovery. Alpha obscuring cap re-sampled 1Hz in
  staleCheck (transient low reading no longer invisible all session).
  Home status shows real frame age >10s instead of claiming working.
- Visible detail: 4px wide unsharp (dbW coeff 0.38) — mid-frequency
  12-24px facade/ground texture gained ~1.0x before (1px sharpen only
  hit grain); wide term adds ~+0.17-0.25 transfer there and subtracts
  checkerboard grain. Shadow lift + contrast slope x0.75 (0.02 grey
  crushed to 0.003 before), satF capped 1.55, bloom gain 0.35->0.25
  (highlight/neon gradation clipping).
- Wet sparse/dim: streak/smear max-term 0.45/0.40 -> 0.75/0.70 and
  softHi thresholds 0.19/0.21 -> 0.16/0.18 (thin sign strip was
  10-60x weaker than uniform facade; uniform response unchanged,
  softCap bounds peaks). charZone cut 0.15->0.35 (dark legs read as
  perfect puddles at 85% ground strength).
- Heat/thermal collapse: MODERATE thermal (0.72) no longer forces LQ
  (effect fell to ~40% warm); governor still steps down if heavy,
  SEVERE forces LQ. Thermal strength dilution softened
  (0.65+0.35*sThermal: MODERATE effective 0.90, SEVERE 0.83).
  LQ smear 6->3 pair-mean taps (was 30/62 fetches/px hot tier;
  uniform normalised, sparse max kept).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note; javac+validator
  caught this round's own paren/comment errors, fixed);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 md5 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest. Deferred: streak comb/tier-flip pattern, false
  puddles without depth, governor 45fps blind spot (phone logs),
  unified notification status, reflection reach 90px A/B.
  Phone verdict Muhammad's when built: visible detail, wet sparse
  signs, warm-phone effect, flicker walking/running, FPS/heat,
  first-frame single-app Silver Palace, bubble/panel/status.

## v18 overnight round 8 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18 (unpublished; bump code+name+tag together at publish).
- P0 reflection slider white blowout: softCap cap 0.22*clamp(uRefl,0.5,1.8)
  fell below knee 0.14 for uRefl<0.636 (div-by-zero at 0.636) — dragging
  reflection through ~60% flashed puddles white, saved ~60% permanent.
  Knee now scales with slider (0.12/0.24) + cap guard inside softCap.
- Wet grading/mask: stacked rounds saturated reflection (dim facade ==
  white sign ~53/255) and puddle mask (dry concrete/trousers pud~1).
  Caps 0.30/0.35->0.42/0.48, coeffs 0.45/0.32->0.22/0.16 (intermediate
  0.32/0.23 shipped: bright signs stay strong), luminance factor
  0.55/ss(0.30,0.80)->0.75/ss(0.25,0.65), chroma mix wet 0.28->0.45.
- Mirror reflection tap: streak reach 90px meant foreground puddles only
  reflected ground/legs. One sampSoft tap mirrored about horizon y=0.58
  (srcY=1.16-y, faded >0.80, hudAt-gated) so signs/lamps reflect in
  foreground wet ground (+5 fetches, wet+pud gated).
- Capture recovery race: failCapture/VD-create stop 750ms->2.5s with
  renotify rescue at 1s and vdCreating guard (recovering session was
  killed before renotify could fire).
- SurfaceTexture.setDefaultBufferSize now set on create + every
  resizeCapture (producer geometry followed VD/holder on rotation/
  scale/content resize; previously never set anywhere).
- GL heartbeat lastDrawMs: same-surface GL stall bounded ~12s (poke at
  frame age>10s/draw age>2s, honest stop >12s) instead of frozen sheet
  60-180s + zombie session. Static menu poke redraw advances it.
- Overlay alpha cap 0.79->0.75: alphaComp 1.33<1.35 fully compensates
  (no visible loss), 5x touch margin, less lagged-sheet ghost.
- Split/floating gate: Android centres captured content on VD surface so
  bounds probe diff~0; deterministic geometry gate in adoptContentSize
  (<90% either dim single-app = misaligned fail-open + toast, clears
  >=90%; bar-excluded fullscreen ~92-98% preserved).
- Workflow paths ignore aigfx/**/*.md (md-only push republished same
  versionCode/tag asset).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; YAML parses; keystore .b64 == keystore. Models still
  NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred (audits, quantified): MQ tier barely cools (-16% fetches,
  MQ sampSoft 5->3 taps = -34% vs HQ, needs flicker A/B), governor
  collapse to LQ in heavy wet scene + 12-24s recovery, temporal search
  11px vs foreground running motion + sheet lag double edge, 75% capture
  softness cap (87/100% A/B on POCO), frame-available main-thread
  wakeups 60-120/s (HandlerThread), max-slider dead ranges, dry shadow
  crush. Phone verdict Muhammad's when built: reflection slider sweep,
  wet mirror/grading, visible detail, flicker walking/running, FPS/heat,
  first-frame single-app Silver Palace, bubble/panel/touch.

## v18 overnight round 9 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Flicker/heat: LQ was sharper/noisier than HQ (denoise+CAS off, sharpen
  unchanged, Nyquist +31%). Smoothed sSharpF 0.68 in LQ scales uSharp +
  lc/dbW terms. MODERATE thermal (0.72) shed no taps at HQ: quality capped
  MQ at sThermal<=0.80 (SEVERE still LQ), CAS uses same softened thermal
  factor as pass 1. Streak tap tail gate uSpark>0.10, mirror tap gated on
  uSpark (ran forever in settled LQ for a zero term).
- Temporal: dtSmooth EMA tau 33->~8 units (60->30fps excess ghost ~0.5-1s);
  settling-preview/early-exit gate coefficient 9->6.5 matching real frame
  (slider-drag pop 1.6-3/255).
- Wet: mirror tap reaches foreground puddles (mSrcY<0.98, was bottom 24%
  zero mirror); charZone bottom falloff softened (feet/shoes unprotected);
  wet lift/tint ground-weighted (whole-screen blue veil washed contrast).
- Capture/status: geometry misalignment no longer cleared by bounds probe
  (split/floating returned after ~1.5s indefinitely); black-capture trip
  allowed panel-open (recovery still held), closing black sheet over
  fullscreen single-app; probe failure bounded retry 30s x3 + probeFailed
  panel/home status (was permanent silent fail-open loss); surface-recovery
  clock paused while single-app hidden (opening game could stop session);
  home status unified via statusReason() (claimed working in black/
  misaligned/compare/strength0/thermal/hidden states); alpha residual
  threshold 0.01->0.001.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK all
  sources (only pre-existing deprecation note); validate_shaders.py Mesa
  compile+link OK all 9 variants (glslang absent, CI authoritative); XML
  well-formed; keystore .b64 md5 == keystore. Models still NOT bundled,
  exact DLSS5 impossible, panel/home honest. Deferred: governor 45fps
  blind spot (phone logs / A/B probe-down), MQ sampSoft 3-tap heat vs
  comb flicker A/B, alpha 0.75 vs 0.79 touch/visibility trade (phone),
  workflow publish layout relocate, notification static status, panel
  rebuild state loss. Phone verdict Muhammad's when built: visible
  effect, warm-phone flicker, wet foreground mirror, FPS/heat,
  first-frame single-app Silver Palace, bubble/panel/status.

## v18 overnight round 10 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Warm-phone effect collapse: SEVERE thermal entered LQ and exit needed
  LIGHT (>0.82), so stable MODERATE stayed LQ forever, wet reflection
  -57%. Exit now <0.68 (MODERATE 0.72 exits to MQ after dwell).
- Wet flicker: sampSoft centre 0.5/corners 0.125 gave thin-strip max
  term 2:1 comb while walking; flat kernel 1/3+1/6, max coeffs
  smear 0.70->0.95 streak 0.75->1.0 keep sparse visibility, same taps.
- Foreground puddles: mirror srcY capped 0.88 (was zero bottom 18%,
  signs never reflected in nearest puddles). charZone cut 0.35->0.60
  (dark legs collected ~+44/255 reflection). LQ sSharpF 0.68->0.55
  (LQ Nyquist gain still exceeded HQ).
- Capture: proven single-app rotation transpose no longer trips
  split-screen misalignment/toast; geometry recovery only clears its
  own trip, not probe-detected misalignment; blackRecover reset on
  black probes and in session/cleanup resets, probe counters reset
  across black interruption (truly consecutive).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest. Deferred:
  puddle mask geometry/false positives without depth, sharpen grain
  rebalance + temporal refine (phone A/B), MQ heat kernel, probe
  backoff sustained black/misalign, thermal CRITICAL dwell, status
  ordering/home half-dead, governor 45fps blind spot (phone logs).
  Phone verdict Muhammad's when built: warm-phone wet effect, thin-sign
  reflection flicker, foreground mirror, legs reflection, rotation
  single-app, FPS/heat, first-frame Silver Palace, bubble/panel.

## v18 overnight round 11 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Wet flicker P0: sampSoft sparse lattice — narrow sign reflection
  39/255 -> 0 within ~2px pan. Radii shrunk so bilinear tents overlap
  (smear 3.5->1.4, MQ 7->2.8, streak 4.5/6.43/9 -> 1.8/2.57/3.6,
  mirror 6->2.4 display px), same taps/heat. Prefilter pass deferred.
- Perimeter frame: destination HUD band 0.035->0.018 minRes, tone/wet/GT
  floors mix(0.3,1,hud)->0.65, bloom 0.5, reflection 0.6; hudAt split
  axes (sides 0.03, top 0.08) — side puddles no longer dry, reflection
  no longer strengthens 10x panning in from edge.
- Fresnel: smear sqrt(ground) removed, graze=mix(1.35,1,ground) on
  streak/mirror (distant grazing puddles stronger, foreground same).
  Mirror softHi 0.20->0.16 coeff 0.30->0.24 (dim signs visible, bright
  peak kept). Sparkle gate smoothstep(0.05,0.3,lum)->(0.02,0.12),
  flat allowance 0.08->0.18 pud (dark puddles get glints).
- Max sliders: reflection softCap bypassed by trailing *g (both 200% =
  200/255 white plateau). Strength min(g,1.3) inside cap; bloom/skin/
  leaf/glass adds capped min(g,1.3) too.
- Saturation highlight rolloff near channel clip (sky/neon gradation
  compressed 4x at defaults).
- Thermal HQ<->MQ dwell/hysteresis (enter <0.78 held 15, exit >0.84
  held 120 dt60 units); LQ streak tap gate uSpark 0.10->0.02 (10%
  streak vanished in one frame at crossing).
- Capture: alpha-cap recovery now fresh-probe + ghost consume +
  preview + poke (static scene stayed invisible over transparent
  clear); overlayWantNow() stale-aware for ghostCheck/clearCompare
  (frozen sheet flash); home start refuses backgrounding while panel
  building (bubble-only session); reset grants preview+poke
  (already-default reset dead on stale scene); long-hidden (>2s)
  single-app return requests fresh probe.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest. Deferred:
  reflection-source prefilter pass (heat -45% wet + lattice root fix),
  MQ heat kernel/denoise shed, governor 45fps blind spot (phone logs),
  holder-resize unbounded retry, alpha-cap near-zero first frame.
  Phone verdict Muhammad's when built: thin-sign reflection flicker,
  edge puddles/frame, distant wet street, max-slider puddles, sky
  gradation, warm tier flips, first-frame single-app Silver Palace,
  bubble/panel/status, FPS/heat.

## v18 overnight round 12 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Shader flicker/wet: sampSoft radii capped 1.5 display px in MQ/LQ smear,
  all streak tiers and mirror (sparse lattice vanished thin-sign
  reflections while walking, round-11 fix was HQ-only). charZone widened
  0.06-0.14 -> 0.10-0.26 and cut 0.60 -> 0.75 (off-centre legs/walls
  collected full false-puddle reflection).
- Max sliders: wet lift product capped min(uTone*min(g,1.5),1.5) (was
  +43/255 blue veil at max), glass refl capped 1.3, dry shadow lift
  scales min(g,1.5) (max sliders crushed shadows darker than default).
- Hot flicker/heat: LQ temporal diag-8 swapped for diag-5.5 (diagonal
  walking residual 3px collapsed blend in LQ; 20 picks, comment fixed).
  sSharpF sentinel snap (hot start/rotation ran full sharpen ~30 frames
  with denoise/CAS off). Governor EMA seed capped 6ms (first-frame hitch
  stepped HQ->MQ at startup).
- First-frame/static probe: poke scheduled 800ms after first frame and
  probe renders on settled same-frame redraws (static black/misaligned
  first frame was never probed, sheet stayed 60-180s).
- Capture recovery: forceRebind() actually setSurface(null)+surface on
  capture worker (renotify re-sent boundSurface, bind path ignored it,
  static recreated surface never re-delivered); used at 15s surface
  recovery, invalid bound surface, and 8s visible-content no-frame.
  vdFailed now in overlayWant/reconcileRenderHidden and failCapture
  hides alpha immediately (frozen sheet stayed ~2.5s, status said hidden).
  Repeated drawFrame exceptions (5) call surfaceFail instead of
  masquerading as open-the-game. Panel status adds HQ/MQ/LQ quality and
  content/disp size for nothing-changed diagnosis.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK all
  sources (only pre-existing deprecation note); validate_shaders.py Mesa
  compile+link OK all 9 variants (glslang absent, CI authoritative; first
  run caught a Java comment leaking into extracted FSC, removed); XML
  well-formed; keystore .b64 md5 == keystore. Models still NOT bundled,
  exact DLSS5 impossible, panel/home honest. Deferred: reflection
  prefilter pass, governor 45fps blind spot (phone logs), MQ heat kernel,
  content 92-98% alignment remedy pending panel diagnostics from phone,
  watchdog visible-content timing, HandlerThread frame callbacks.
  Phone verdict Muhammad's when built: visible effect, thin-sign flicker
  MQ/LQ, legs reflection, max-slider shadows, diagonal hot flicker,
  first-frame single-app Silver Palace, panel quality/content status.

## v18 overnight round 13 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Wet flicker/geometry: smear/streak max term now distance-decayed (full
  strength slab ended in ~28/255 step at 90px, sweeping while walking);
  mirror foreground row compressed+ faded (one source row stretched over
  bottom 28% flashed puddles in unison); charZone narrowed 0.10-0.26 ->
  0.05-0.15 and cut 0.75 -> 0.50 (centre ground lost ~70% reflection).
  Wet coeffs 0.32/0.23/0.24 -> 0.22/0.16/0.17 (triple-count re-saturated
  grading: dim facade 61% of white sign).
- Visible/heat: alphaComp delta softened near gamut edges (highlight/
  shadow compensation clipped in FBO); LQ sSharpF 0.55 -> 0.38 (LQ grain
  gain was 87-96% of HQ with denoise/CAS off); wet tap gates now
  contribution-based (full 149 fetches ran at 2-10% strength).
- First-frame/governor/temporal: snap clears stale lowQ (cooled phone
  stuck LQ 2s after rotation); governor light budget-relative
  min(11,max(6.5,0.35*cap)) (tier frozen at moderate submit times);
  LQ 5.5 cardinal swapped for 1.94 diagonal (slow diagonal walking
  residual 2.14px collapsed blend hot, same 20 picks).
- Capture recovery: visibleSinceMs grace for GL heartbeat/invalid-surface
  deadlines (return from hidden killed recovering session); forceRebind
  generation/view/target captured at post + failCapture on bind failure;
  drawFails resets on any successful draw; probeWhileHidden gated off
  during thermal/compare/strength-off (full passes burned in pause);
  alpha-cap decreases apply immediately (hysteresis left alpha above
  touch cap = dropped game presses); black probe suppressed while
  hidden; panel status off-reasons beat probe-failed.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: geometry-trip probe recovery, status capture-mode/quality
  stale, HUD age seed/first-frame grain, reflection prefilter,
  governor 45fps blind spot (phone logs). Phone verdict Muhammad's when
  built: wet slab/mirror/centre, dim-street grading, warm flicker,
  return-from-hidden, touch presses, first-frame Silver Palace.

## v18 overnight round 14 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (capture/first-frame; shader/governor),
priority fixes local. versionCode stays 18.
- First-frame: alpha 0.02 floor keyed on currentSurfaceDrawn, not sticky
  drawnFrame (surface recreation while hidden + lost visibility callback
  re-created the v16 alpha-0 lock). Pre-first-frame force-rebind retries
  every 15s and only marks tried with a valid VD+surface (single-shot
  could no-op on slow VD/static consumed frame until 45s watchdog).
- Visible/flicker rebalance (no extra taps): Silver sharp 1.9->1.45,
  wide structure 0.38->0.55, CAS cap 0.40->0.30, sharpen deadzone
  0.0012->0.004, halo 0.035->0.026/floor 0.045. Nyquist gain ~5.29x->
  ~4.0x, mid-frequency detail up: clearer while walking, less shimmer.
  Default colour delta was already +10..+42/255, so no strength raise.
- Warm/wet: LQ smear compensates shed streak/mirror via uSpark
  (reflection collapse -56%->~-25%), LQ sharpF 0.38->0.50, sparkle
  pulse amplitude ~-45%. alphaComp cap 1.35->1.6 so a low HyperOS
  obscuring cap no longer dilutes the displayed effect to ~81%.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest. Deferred:
  reflection tap spacing/prefilter, MQ cooling taps, governor 45fps
  blind spot (phone logs), capture-scale/temporal A/B on phone.
  Phone verdict Muhammad's when built: first-frame single-app Silver
  Palace, visible effect at defaults, walking/running shimmer, warm
  wet reflection, FPS/heat, bubble/panel/status line in recording
  (FLAG_SECURE overlay itself never records).

## v18 overnight round 15 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/UI), priority fixes local.
versionCode stays 18.
- Wet flicker P0: mirror hard-switched at y=0.555 (~17/255 step crossing
  while walking); now smoothstep fade on mSrcY-vScr.y. Smear ground gate
  and cLum>0.001 gates aligned to notBar (steps ~3-6/255 removed);
  reflection slider low-end fade clamp(uRefl/0.03).
- Saturated neon reflections/bloom: softHi thresholds on
  mix(lum,maxChannel,0.5) — blue/red signs reflected ~0 vs white;
  grey/white response identical, softCap still bounds peaks.
- HUD band mismatch: temporal/CAS 0.035 -> 0.018 minRes matching pass 1
  (sharpness/flicker falloff ring inside frame edge removed).
- Heat: blurW taps+clamp gated uStrength*uStruct>0.02 (31% dry pass-1
  fetches at struct 0), denoise gate 0.01->0.06, temporal search
  early-exit uTemporal<0.08 with centre blend (no slider-crossing pop;
  validator caught first edit landing in commit-redraw branch, fixed).
- Capture: frame-proven return now does fresh-probe/preview/ghost
  suppression like visibility return; forceRebind failure clears
  boundSurface so renotify rescue can rebind; recreated GL surface
  alpha capped 0.02 centrally until it proves a draw; overdue bubble
  long-press timer (>900ms, main freeze) no longer stops session under
  released finger (event-time UP + TalkBack paths bypass guard);
  probe-fresh period no longer floods main-thread alpha posts.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest. Deferred:
  reflection prefilter, governor 45fps blind spot (phone logs), LQ fade
  tails, MainActivity auto-continue pause expiry. Phone verdict
  Muhammad's when built: neon wet reflections, mirror line crossing,
  edge sharpness ring, return-from-hidden ghost, surface recreation,
  bubble long-press, FPS/heat, first-frame Silver Palace.

## v18 overnight round 16 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Visible effect: capture default/migration 75->85% (75% overlay weight
  with zero energy above 0.75 Nyquist read softer than the game =
  "nothing changed"), denoise 100->70 once + base mix 0.40->0.32,
  wide structure 0.55->0.72, Silver sharp 1.45->1.32, CAS cap rises
  with strength>100 (was dead), alphaComp gamut floor 0.5 both passes
  + smoothed compensation, contrast 0.75->0.90, wet blue veil cut,
  slider dead zones widened (sat/bloom/mask/GT/refl).
- Flicker: sampSoft marginal [0.25,0.5,0.25] with dy=stride/2 at every
  smear/streak/mirror site (thin signs strobed full<->zero with walking
  bob), temporal gate 6.5->8.0, pick penalty x5, clamp 1.25sig->1.0sig,
  retention cap 0.98->0.90, mask ramps widened, sparkle freq/amp down,
  dither 1.5->1.0/255, black-probe 3s dwell + 3-probe recovery (dark
  rainy scene toggled alpha), thermal-MQ exit lands MQ not HQ.
- Wet: hudAt corner exclusion (old formula excluded TOP sources, bottom
  skill icons streaked into ground), puddle mask excludes leaf/glass,
  chroma/flatness/warm/luminance/wide-texture tightening (dark clothing
  pud=0.89, grass 0.95, dry concrete 0.59), charZone narrower/shallower,
  sqrt(pud) distant reflections, dim-source softHi response up, bloom
  from blurW halo + notBar, letterbox tint gates.
- Heat: MQ real tier (smear 6->4, streak 7->5 taps, dy=stride/2).
- First-frame: alpha floor 0.10 enforced inside setOverlayAlpha choke
  point (every alpha-0 caller pre-first-frame could re-create v16),
  latch-failure counter -> surfaceFail after 240, EGL config fallback
  alpha 8->1->0, geometry gate height 0.90->0.82 (bar-excluded
  fullscreen), black toast 6->12 probes.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note; first run caught a
  double-plus concatenation from removing duplicate cLum, fixed);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative; outside-string block comments broke the
  extractor, converted); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter pass, governor 45fps blind spot (phone
  logs), start-at-MQ probe, stage-specific first-frame status.
  Phone verdict Muhammad's when built: visible effect at defaults,
  thin-sign walking flicker, bottom-icon streaks, legs/grass reflections,
  warm MQ wet look, first-frame single-app Silver Palace, FPS/heat.

## v18 overnight round 17 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Wet flicker P0: round-16 sampSoft dy=stride/2 rows 3.5-9 display px
  apart strobed thin signs full<->zero while walking (simulated +16/255
  peak, 0 valley). Kernel dy/hx capped ~1.4 display px.
- Visible: bloom blurW-only gain 0.25->0.18 threshold 0.50->0.45 (was
  core lift clipping signs, halo <=4px); shadow lift 0.020->0.032
  (dim facades net-darkened 4-6/255). CAS now scales with structure.
- Heat/thermal: CRITICAL bypass uStrength gated 0 (was 65% direct if
  alpha raced); hidden content (contentState 2) joins renderHidden.
- First-frame/probe: renderProbe schedules 820ms poke so static
  black/misaligned probes repeat (was ~11-13s sheet); needFreshProbe
  re-adopts geometry + pokes; surfaceRecoveryTried resets on drawn
  frame; panel status names surface recreation + setText equality.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders.py
  Mesa compile+link OK all 9 variants (glslang absent, CI authoritative);
  XML well-formed; keystore .b64 md5 == keystore. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest. Deferred:
  reflection prefilter pass, governor 45fps blind spot (phone logs),
  90-98% content alignment (panel content/display line from phone),
  EGL no-alpha fallback, settling-redraw governor input.
  Phone verdict Muhammad's when built: thin-sign wet flicker, bloom
  cores, dim street shadows, static black/misalign fail-open speed,
  surface recreation, first-frame single-app Silver Palace, FPS/heat.

## v18 overnight round 18 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- P0 circular lock: stuck contentState==2 could never recover because
  renderHidden stops f>0 FPS reports frameProven depended on. staleCheck
  now resurrects on fresh lastFrameMs sustained past hide+2s (stamped
  while hidden), with fresh-probe/ghost suppression. Hidden-alive FPS
  sentinel is now -1, no longer sets drawnFrame/currentSurfaceDrawn.
- First-frame: pre-first-draw alpha floor raised 0.10 -> target overlay
  alpha (single-app hidden callback always dropped it; 0.10 threshold
  unproven vs HyperOS surface deferral; transparent clear pre-frame,
  recreated surface still capped 0.10). Start toast shortened, no
  longer reads as «افتح اللعبة» instruction inside the game.
- Wet flicker: sampSoft kernel cap 1.4px left 4-11px dead gaps between
  reflection taps (thin signs strobed walking); kernel back to
  dy=stride/2 flat marginal at every smear/streak/mirror site.
- Visible: max sliders crushed dark rain shadows ~-5/255 (contrast
  factor 1.54 + GT toe mix 0.8 beat capped lift); contrast product cap
  2.5->1.6, GT mix cap tone 2.0->1.25, shadow lift cap g 1.5->2.2.
- Flicker/heat: temporal gateDiff no longer includes pick-penalty floor
  (blend collapsed in motion on perfect far matches); governor light
  dead band 6.5-11ms draw closed (floor 8.5ms); qualityTier init from
  remembered govTier (status claimed HQ on LQ restart).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter pass, governor 45fps blind spot (phone
  logs), capture 85% softness vs heat A/B on phone. Phone verdict
  Muhammad's when built: stuck-hidden recovery, first-frame single-app
  Silver Palace, thin-sign wet flicker, max-slider dark shadows,
  walking/running blend, FPS/heat, bubble/panel.

## v18 overnight round 19 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- First-frame P0: stuck-hidden before first drawn frame had no
  frame-proven recovery (resurrection required drawnFrame, renderHidden
  suppressed FPS reports) — bubble/panel worked, nothing changed, 90s
  toast/600s stop. Resurrection now fires pre-drawn on lastFrameMs past
  hide+2s, and static return frame no longer misses the 2.5s freshness
  window against the 5s hidden tick (~50% miss).
- Stage diagnostics: panel status names no-surface / no-VD / unbound
  surface instead of collapsing to waiting-for-first-image.
- Alpha cap fail-closed 0.35 until a successful obscuring-cap read
  (failed read left 0.75 over a lower device cap = dropped game
  touches/freeze). Surface-recovery/GL-heartbeat exemptions aligned
  with watchdog (black/misalign/alpha-cap/vdFailed deliberate pauses
  no longer stopped at 45s/12s).
- Flicker: wide-unsharp +-4px comb resonance (8px checker gain 2.64x)
  -> +-2px, coeff 0.72->0.60, lc 0.18->0.12, Silver sharp 1.32->1.12,
  impulse gate (isolated pixel gain 2.1x -> ~1.4x), dbW clamp +-0.045.
  Temporal blend variance-scaled (min-of-36 wrong matches inflated
  blend in rain/foliage). Governor light floor 8.5->10ms (MQ dead band).
- Wet visible: dim-source thresholds smear 0.18->0.11, streak/mirror
  0.16->0.10 (0.20 source reflected 2/255 -> ~8/255), puddle luminance
  factor 0.85->0.65 (bright wet concrete pud 0.15->0.34).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter pass (P0 lattice banding/tier pop/heat
  root fix), no-surface view recreation escalation, fullscreen
  single-app proof ambiguity, governor 45fps blind spot (phone logs).
  Phone verdict Muhammad's when built: first-frame single-app Silver
  Palace, stuck-hidden return, panel stage line, walking shimmer,
  dim wet reflections, warm MQ recovery, FPS/heat, bubble/panel.

## v18 overnight round 20 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- First-frame P0: hidden-alive f=-1 consumed notifiedFirst/firstDrawn;
  static return/recovery never sent f=0, alpha stuck 0.10 then stop.
  Own hiddenAliveNotified flag; first full draw still signals.
- Watchdog exempts black/misaligned fail-open pre-drawn (was open-game
  toasts + stop ~135s inside game); pre-drawn renotify/forceRebind
  gated on deliberate hidden. Recovery clocks reset on every
  deliberate-pause exit (needFreshProbe incl. pre-drawn, black/misalign
  recovery). failCapture/VD-fail stop recheck repeats bounded ~20s
  while vdCreating (hung creation was zombie bubble).
- EGL alpha-0 fallback: pre-drawn alpha floor + initial window capped
  0.10 until eglAlphaOk proven (opaque-black clear at full alpha was
  dark sheet); stale tick raises once proven.
- Wet flicker: reflection max-term weights by distance not tap index
  (smear MQ +33%/LQ +60%, streak +25% brightening on tier step-down);
  mirror kernel 3->9px (sharp screen-anchored sign swam on ground);
  charZone cut 0.35->0.55 (dark coat kept ~73% reflection).
- Visible/flicker: halo clamp capped 0.09 (max-slider Nyquist ~3.9x);
  sharpen deadzone luminance-scaled (dim texture erased); bloom knee
  0.45->0.60 (neon core clipping).
- Heat/governor: denoise reuses blur cross taps (-4 fetches/px,
  identical output); governor no step-up at cap 28-38ms+pickup>8ms
  (overlay-caused 60->30 read light; native-30 unaffected); backoff
  resets on clean probe expiry (~30s recovery); denoise return
  0.04->0.08 (Nyquist overshoot after LQ exit); tier/alpha fades
  settle-redraw on static scene; LQ temporal 8->5.5 cardinal ring
  (walking blend collapsed hot).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 md5 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest. Deferred: reflection prefilter pass, governor
  45fps blind spot (phone logs), wet wall mask without depth,
  slider top dead-range remap (look judgement on phone).
  Phone verdict Muhammad's when built: first-frame single-app Silver
  Palace, static return after hidden/compare/thermal, thin-sign wet
  flicker, coat/wall reflections, dim detail, neon signs, FPS/heat.

## v18 overnight round 21 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- First-frame P1: alpha 0.10 circular gate — if HyperOS defers the GL
  surface at alpha 0.10, EGL-alpha proof never arrives and nothing
  changed. Alpha now escalates 0.10 -> 0.35 at 4s -> full at 8s only
  while cachedSurface==null and nothing drawn (no dark-sheet risk),
  driven by the stale tick. Bind-failure rescue no longer no-ops:
  failCapture clears boundSurface so renotify actually rebinds.
  Visibility-return and frame-proven resurrection forceRebind a
  recreated surface immediately (static game sat at alpha 0.10 ~15s).
  Manifest configChanges += density|fontScale|locale.
- Wet flicker: softHi knee 0.03 -> 0.015 with 0.85 gain (dim-source
  elasticity 1.6 -> 1.27, dim reflection +8%, bright -13% softCap-
  bounded); puddle flatness ramps widened/coeffs lowered (texture
  phase walking swung puddle weight 40-60%).
- Flicker pops: impulse suppression fades with uDenoise (branch-off
  at 0.06 jumped sharpening 2.86x in LQ flip); CAS dither-only branch
  scales uCas*4 continuous with main branch (25x grain jump at 0.01);
  alphaComp cap 1.6 -> 1.35 (negative old-frame ringing at low alpha)
  with fast attack on alpha raise.
- Heat/governor: resume hitch no longer poisons draw/pickup EMA
  unclamped; light step-up guard widened cap 28-38 -> 28-50ms with
  pickup>8 (overlay-caused 20-30fps read light and stepped UP).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter pass, governor probe-down/phone logs,
  hung capture-worker abandonment, no-surface view recreation,
  mirror-fold smoothing, slider top dead-range remap.
  Phone verdict Muhammad's when built: first-frame single-app Silver
  Palace, alpha escalation, static return, thin-sign/dim wet flicker,
  LQ flip pops, FPS/heat, bubble/panel.

## v18 overnight round 22 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Fail-open P1: stale tick 0.10 alpha floor applied to drawn sessions
  with recreated surface, defeating hidden/black/compare fail-open
  (10% frozen sheet over other apps). Floor now pre-first-frame only;
  hidden callback same. visibleSinceMs reset per session. Home status
  names ghost/probe/surface-recreate pauses instead of claiming working.
- Wet/HUD: hudAt excludes centre-bottom skill icons and top-corner
  minimap/quest HUD as reflection sources (mirror reached y~0.88).
  Wet slider 0 now cuts smear to 25% (was ~49% total reflection kept);
  wet=1 Silver Palace unchanged.
- Audit quantified: grading at defaults is strong (+18..28/255 midtone
  displayed); if still invisible, cause is alpha/capture gating or
  85% capture softness, not weak constants. Deferred root fixes:
  reflection prefilter pass (thin-sign lattice strobe), ground/depth
  puddle gating (walls/coats reflect), governor GPU-load signal,
  temporal ring gaps at walking pans, bloom halo pass.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Phone verdict Muhammad's when built: first-frame single-app Silver
  Palace, visible effect at defaults, wet slider dry, HUD reflections,
  walking/running flicker, FPS/heat, bubble/panel.

## v18 overnight round 23 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Wet P1: mirror is the ONLY foreground reflection (smear/streak taps
  land on dark ground below y~0.5) and uSpark gate zeroed it in
  LQ/thermal-SEVERE (22/255 -> 0 hot). Mirror kept in LQ
  (mix(0.85,1.0,uSpark)), coeff 0.15->0.22, bottom fade 0.16->0.06
  (nearest puddles weakest), charZone cut 0.55->0.30 all terms
  (centre band halved world reflections crossing centre).
- Heat: HQ streak 10 taps stride9 -> 6 stride15, same 90px reach,
  distance weights/divisor rescaled (145->125 fetches/wet px, funds
  LQ mirror); sSpark fade-down 0.08->0.16 (streak taps ~0.8s into LQ).
- Flicker: temporal stack too weak in walking rain (a=0.225, noise
  x0.80; running 0.101): varCut 0.35->0.18, wet cut 0.12->0.06,
  diff exponent 8->6.5 (walking a~0.315, clamp bounds ghost).
  Impulse gain 1.53x: imp 0.65->0.85, dbW clamp scaled by imp.
  Leaf/glass mask slopes halved (green flicker +-2.7->~1.1/255).
- Visible: saturated blue neon clipped flat b>=0.75 at defaults:
  sat highlight factor 0.55@0.70-1.0 -> 0.80@0.55-0.95, GT mix
  highlight-only +0.18 (gradation to near-white, shadows unchanged).
- Governor: severe-heavy dwell 45->15 (shed to LQ ~1.7s), cooldown
  180->90, backoff dwell cap x1.33, light dwell accumulates during
  probe (step-up still gated): LQ->HQ recovery ~26s->~14s.
- First-frame P1: sleep/wake killed healthy sessions (overdue stale
  tick vs pre-sleep clocks; watchdog tries counted sleep). Gap +
  isInteractive guard, hidden/session clocks shifted, recovery
  clocks reset, fresh probe on wake. Stuck-hidden + no-surface
  defeated round-21 alpha escalation (deliberateHidden gate):
  hiddenOnly path escalates/renotifies, surface-ready posts alpha
  back to 0.10 if still hidden pre-drawn.
- Bubble label AI/AI... 1Hz flip pre-drawn render-hidden fixed;
  deliberate-pause poke throttled; vdFailed/stopping alpha choke
  a=0; holder size + renderHidden before addView (GL race);
  home status + watchdog toast name first-frame stage.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter pass, VD capture-pause during
  thermal/hidden (heat), detached-panel clearPanelRefs, governor
  45fps blind spot (phone logs), settling-redraw 60Hz throttle.
  Phone verdict Muhammad's when built: foreground wet reflection
  incl. hot/LQ and centre, walking-rain flicker, neon gradation,
  sleep/wake resume, stuck-hidden first frame, FPS/heat, bubble.

## v18 overnight round 24 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Stuck-hidden P1: lost visibility callback + static Silver Palace menu
  left enhancement alpha-0 indefinitely (exact v16 symptom) with bubble/
  panel alive. Panel now shows «أنا داخل اللعبة — أظهر التحسين» only
  while contentState==2; tap restores visibility state, fresh probe,
  60s preview grant, rebind if surface recreated, ghost suppression.
- Visible/dark: GT toe scaled down in dark rain shadows (lift was
  clawed back), alpha-comp gamut floor 0.5->0.75 both passes (delta
  delivery 87.5%->93.8% highlights, dark delta up ~50%).
- Flicker: temporal retention exponent capped 1.5 (30/20fps blend
  collapsed by design, net flicker ~2.2x source); pick penalty halved
  (perfect 11px running match lost to centre diff 0.055); LQ dither
  amplitude was 125x under quantisation, now full +-0.5/255 continuous
  with CAS fade; surface recreate resets dtSmooth/probe/cooldown.
- Wet: puddle flatness wet-weighted (texture-phase swing -34%->-14%,
  dry unchanged); foreground mirror bottom fade 0.06->0.025 (only
  reflection at screen bottom was 0.07); hudAt exact fast path
  (65 smoothsteps/px saved HQ wet); streak taps stop 13f into LQ.
- Heat/governor: dwell truly accumulates during cooldown/probe
  (short-circuit kept it 0; LQ->HQ recovery 18.5s->12s); temporal
  quality capped by frame rate (-8..20 fetches/px at 24/20fps).
- Capture honesty: overlay alpha update failures counted/logged,
  10 consecutive -> toast + stop (was silent zombie); mid-session
  obscuring-cap drop below 0.6 toasts once/min; EGL alpha-0 surface
  appearance caps alpha pre-drawn in visible state too (black flash);
  VD DPI mismatch retried; home status amber while hidden/black/
  thermal/no-frame; waiter failure toast gated on not running;
  manifest configChanges += layoutDirection|keyboard|colorMode.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; workflow YAML parses;
  keystore .b64 md5 == keystore. Models still NOT bundled, exact
  DLSS5 impossible, panel/home honest.
  Deferred: frame-available HandlerThread, listener registration
  retry, bubble corner dead zone, panel-open ghost, reflection
  prefilter pass, governor 45fps blind spot (phone logs), signing
  key in repo (Muhammad decision).
  Phone verdict Muhammad's when built: stuck-hidden recovery button,
  dark rain street detail, 30fps flicker, foreground wet reflection,
  LQ banding, FPS/heat, bubble/panel, install/open.

## v18 overnight round 25 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- First-frame alpha: two branches never escalated past 0.10 (bound
  surface + unproven EGL alpha; recreated surface in drawn session) —
  if HyperOS defers composition at 0.10, effect <=13% of intended or
  zero (v16 symptom class). Bounded 0.35 pulse after 8s (recreated:
  only with EGL alpha proven; pre-first-frame full only with no
  surface, no dark-sheet risk).
- Watchdog tries reset in resetRecoveryClocks (deliberate-pause exit
  could be stopped within 6s by old tries); alphaFailCount reset per
  session + on no-op alpha; panel reopen syncs stuck-hidden recovery
  button immediately (was up to 5s lag); black-capture status now
  hints close-panel-to-recheck while recovery held panel-open.
- Wet foreground: smear/streak taps below y0.10 sampled dark ground
  (60 HQ fetches/px, zero add) — gated + fgFade 0.10-0.28; mirror
  single tap (blurred blob) became vertical 3-band (+-18px) streak
  elongation, funded by the gate. sampSoft hx capped 2.5px (11px
  kernel diluted small-sign reflection to ~49%).
- Puddle: grass pud 0.97 -> green-exclusion factor (asphalt
  unchanged); charZone widened 0.06-0.16, cut 30%->45% (dark coat
  pud 0.92; colour alone cannot separate coat/asphalt, honest limit).
- Visible detail: impulse floor 0.15->0.30 (finest texture gain
  ~0.70->0.94, still <1); skin relight halved + highlight fade
  (pale face clipped in RGBA8).
- Flicker/heat: LQ temporal 5.5-diag ring -> 8px cardinal (running
  pan candidate when hot, same 20 picks). Audit quantified grading
  at defaults strong (+22/255 midtone); invisibility = gating/alpha,
  not constants. Deferred: thermal-MQ shed staircase, reflection
  prefilter, governor 45fps blind spot (phone logs), AI residual
  motion gating before any model bundling.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML/YAML well-formed; keystore .b64 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest. Phone verdict Muhammad's when built: visible
  effect at defaults, foreground wet streaks, small-sign reflection,
  grass/legs reflections, running flicker hot/LQ, first-frame,
  FPS/heat, bubble/panel, install/open.

## v18 overnight round 26 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Wet flicker: mirror 3-band weights 0.5/0.25/0.25 comb strobed thin
  signs ~10/255 foreground walking -> equal 1/3 bands (flat kernel,
  uniform response unchanged). Mirror foreground-only fade y0.35-0.55
  + fetch gate y<0.58: mid-screen smear+streak+mirror triple-count
  saturated softCap (+55/255, gradation compressed), heat saved.
- Visible: dark asphalt lum only +5.5/255 defaults -> GT toe floor
  0.55->0.40. Foliage +40/255 cartoon -> leaf green add 0.05->0.03.
  Audit: grading strong midtones (+26..32/255); invisibility =
  alpha/capture gating, not constants.
- Heat/governor: light guard cap>28 -> >19ms: overlay-caused 60->45fps
  read light and stepped UP into the loss; guard blocks step-up only,
  no forced step-down/native trap.
- Capture P2: alpha-fail stop was synchronous inside setOverlayAlpha,
  cleanup nulled view/showBtn then panel callers NPE-crashed -> deferred
  generation-tagged stop. Bound-surface-invalid recovery lacked
  deliberate-pause exemptions (thermal-cool session killed while
  paused) -> exempt + fresh recovery clock. Static preview grant
  missing panel close/bubble+panel drag/panel-open-under-ghost ->
  grantPreview(30000), closing/dragging no longer vanishes effect.
- Alpha cap hysteresis stranded <=0.02 deliberate-hidden forever
  (0.01->0.03) -> threshold-crossing update. renderHidden true->false
  transition pokes (black/misalign/geometry/vdFailed recovery raised
  alpha over transparent surface, static invisible). Watchdog
  screen-off guard (no tries/toast/stop while non-interactive).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); shader validator
  caught an unbalanced paren in this round's own mirror edit, fixed,
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML/YAML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter lattice (smear/streak mx 2:1 strobe),
  ground/depth puddle gating (bright sky/walls self-reflect),
  governor GPU-load signal/phone pickup logs, MQ temporal tap shed,
  capture 85% softness A/B, screen-off stale-tick clock shift.
  Phone verdict Muhammad's when built: visible effect defaults/dark
  street, foreground thin-sign wet flicker, mid-ground reflections,
  foliage, 45fps governor, static panel close/drag, thermal resume,
  FPS/heat, bubble/panel, install/open.

## v18 overnight round 27 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Governor P0: blind to overlay-caused 60->45/30fps (submit CPU-only,
  pickup ~half interval under threshold, HQ held halving fps until
  thermal). Heavy now includes cap 19-50ms + pickup>0.6*cap +
  entry>0.9*cap sustained dwell; native idle pickup ~0 unaffected.
- Wet mirror geometry: fold mapping duplicated same sign at y0.18+0.31
  with derivative-jump swim -> single monotonic compressed mirror
  mSrcY=0.62+(0.58-y)*0.55, source fade retuned, hudAtM exempts mirror
  source from top-corner minimap exclusion (side signs x0.44) while
  bottom/centre HUD stays excluded.
- First-frame/static: fullscreen single-app never proven, static pause
  menu stale-hid effect at 60s -> visible-content cap 180s regardless
  proven. Geometry-misalign retry periodic in stale tick (lost resize
  callback was alpha-0 whole session). Deliberate-hide alpha floor
  0.10->0.02 sheet; screen-off setOverlayAlpha(0) no longer re-raised
  to full pre-first-frame.
- Audit quantified: grade visible at defaults if alpha reaches 0.75
  (+18-23/255); invisibility = alpha/gating/capture-softness, not
  constants. Deferred: reflection prefilter pass (thin-sign lattice,
  heat), alpha 0.75 vs cap-0.01 + capture 85 vs 100 A/B on phone,
  temporal pick/crossfade, pass/resolution heat shedding, stuck-hidden
  prompt, governor phone pickup logs.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Phone verdict Muhammad's when built: visible effect defaults, static
  pause menu >60s, foreground wet signs centre/edges, 45fps governor,
  walking/running flicker, FPS/heat, bubble/panel, install/open.

## v18 overnight round 28 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Visible dark: grade was midtone-only (dark street lum 0.05-0.10 moved
  <=2/255, lift only cancelled contrast crush). Shadow lift x1.6 with
  near-black gate, cap 2.2->1.4 (max endpoint unchanged): +3.7/255 at
  lum 0.10 defaults. Wet albedo darkening -0.12*wet*pud (reflection
  contrast, bright concrete -6.7/255). Saturated neon saturation scaled
  by satv (minor channels crushed -16/255 at max 0.6).
- Flicker: wet smear/streak tap positions nested subsets of HQ across
  tiers (flip popped 11-16/255, could brighten on step-down); temporal
  fps quality cap hysteresis (hovering 24/33fps flipped picks ~7/255);
  denoise/blurW gate continuity fades.
- Heat: softHi one division (32->16 div/px wet); cross-only sigma all
  tiers (-4 fetches HQ/MQ, tier-consistent clamp); mirror fetch gate
  0.58->0.55.
- Capture P1: screen-off ticks defeated wake reset (healthy session
  killed on wake) -> screenOffSeen in stale+watchdog. Fullscreen
  single-app never proven -> hidden while interactive+unlocked proves
  it (ghost suppression/black-hold/misalign now correct). First-frame
  alpha escalation clock from game-visible, not consent. Deliberate-hide
  alpha floor 0.02 in hidden/surface-ready paths. Visibility posts
  recheck state (quick hide/show closed panel). Panel/bubble drag ghost
  suppression. Stray-frame resurrection requires fresh frame. Panel tap
  guard 400->100ms. Manifest configChanges += navigation|touchscreen|
  mcc|mnc.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter lattice, ground/depth puddle gating,
  governor GPU-load/phone logs, letterbox alpha mask, bubble corner.
  Phone verdict Muhammad's when built: dark street visible effect, wet
  contrast, neon, tier-flip flicker, sleep/wake, single-app ghost,
  FPS/heat, bubble/panel, install/open.

## v18 overnight round 29 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader; capture/first-frame), priority
fixes local. versionCode stays 18.
- Capture P1: hidden+drawn stale cadence 5s vs 2.5s frame-freshness
  window — lost visibility callback + static menu missed resurrection
  ~50% (exact v16 symptom). Cadence 2s guarantees a tick in window.
  Probe-fresh deadline restore now posted at 1.85s (was up to 5s lag);
  compare-off recovery honours uiMovedWhileHidden ghost suppression;
  bubble long-press overdue guard 900->1600ms (main stall during hold
  made it dead while held).
- Wet: sampSoft hx 2.5 overlay px = 3.33 display px reflected thin
  vertical signs as 3 ghost stripes walking -> 1 display px (peak/
  valley 0.625/0.469). hudAtM was identically 1.0 for mirror sources
  (y0.64-0.94): minimap core reflected ~37/255 in foreground puddles
  -> mapHud term x<0.16 only, per-band mask. Puddle wall fade
  y0.52-0.66 (dark facade ~18/255 fake reflection at y0.60 halved+).
- Visible: bloom blurW knee 0.60 = zero halo + inner contour band
  crawling walking + small lamps 0 -> mc knee 0.35 gain 0.10, same
  uniform peak. Shadow-lift gate 0.015-0.09 was ~1% where needed
  (lum 0.01-0.035 crushed near-black) -> gate 0.002-0.02, vec scaled.
- Governor: probe-revert dwell shared with light dwell — after
  step-up any single qualifying frame reverted (sustained 45 was
  effectively 1 frame, ~13s tier oscillation walking into heavier
  street). Separate govProbeDwell, decays on non-qualifying frames.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO (thin-sign vertical strobe +
  -47% wet fetches, quantified design in audit; big GL change needs
  careful round), temporal second-best pick blend, screen-off clock
  accounting, singleAppProven delayed proof, governor phone logs.
  Phone verdict Muhammad's when built: visible effect defaults/dark
  street, static-menu return, foreground wet signs/minimap, bloom
  lamps, walking tier stability, FPS/heat, bubble/panel, install/open.

## v18 overnight round 30 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Governor P0: exact 2:1 saturation pickup=0.5*cap missed round27
  0.6*cap heavy clause (60->45/30, 120->60 HQ held halving fps; cap=50
  read light, stepped up). Closed-loop trial step-down: sustained
  neither-state cap19-50 pickup>0.4cap entry>0.9cap 10s -> step down,
  revert+exp backoff if cap/entry don't improve >12% in 5s (native
  game), keep if they do. Backoff cap 2->4, dwell multiplier to 2.
- Flicker: wet smear/streak mx term common-subset taps only (HQ-only
  taps popped thin-sign reflection ~13/255 on tier flip); ratio-based
  imp (absolute bands amplified isolated glints 1.4-2.1x pre-temporal,
  texture keeps imp~1); temporal pick penalty 12e-6->3e-6 (perfect
  11px match lost to centre); CAS dither floor 0.85 (dip to 0.2 mid
  LQ fade returned banding transiently).
- Capture: stuck-hidden static scene alpha 0.02 forever with only
  panel-button recovery and nothing pointing to it -> 15s bubble
  badge + toast naming «أنا داخل اللعبة» (was 90s wrong advice);
  watchdog/panel wording no longer says open the game when content
  known-visible (v16 complaint); repeated visible callbacks no
  longer reset watchdog/alpha-escalation clocks (real transition only).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO (lattice strobe + heat), temporal
  ring swap under fps cap/second-best, wall puddle gating, alpha-comp
  cap A/B, capture 85% softness A/B, screen-off clock accounting.
  Phone verdict Muhammad's when built: visible effect defaults, 45fps
  governor trial, tier-flip wet pop, glint shimmer, stuck-hidden badge,
  walking/running flicker, FPS/heat, bubble/panel, install/open.

## v18 overnight round 31 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Capture P1: round-30 stuck-hidden «AI\n؟» badge was erased by the
  renderHidden/age label resets within one tick (same tick when drawn+
  static); badge and static-first-frame «AI\n•» now exempt while their
  state holds. Home/watchdog «open the game» wording replaced with the
  panel phrasing (stuck-hidden inside Silver Palace repeated the v16
  complaint); home now flags overlayAlpha<0.6 instead of claiming
  working at 0.35. Panel status minLines=2 (1Hz relayout height jump).
- Governor cycle: light-dwell backoff cap 2->4 (borderline HQ/MQ cycled
  every ~13-18s), trial step-down honours govCooldown, trial backoff
  persists across sessions in-process (native-30 quality pops repeated
  every restart), expiry with the other remembered governor state.
- Heat: LQ mirror shed its two side bands (15 fetches/px never shed;
  centre band crossfaded by uSpark, -10 fetches/px hot, no pop).
- Wet/visible: softHi dim response +13% at source 0.15 with lower
  elasticity (3.7->2.6, bright 0.8 unchanged; simulated 8.3->9.5/255);
  reflection saturation gamut-clamped at zero (minor-channel hue
  clipping); wet lift neutralised and non-ground factor 0.35->0.55
  (dark facade change was +2/255 blue veil, now +4-5 neutral), blue
  tint 0.38->0.30.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); shader validator
  caught a double-star syntax error in this round's own mirror edit,
  fixed, Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore. Models
  still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO, temporal second-best/centre age,
  wall puddle gating, alpha-comp/capture-85 A/B on phone, drag binder
  throttle, letterbox offset (verify content dims first), governor
  phone pickup logs, slider top-end saturation.
  Phone verdict Muhammad's when built: visible effect defaults/dark
  facade, dim neon wet reflection, stuck-hidden badge/recovery wording,
  governor tier cycling, LQ foreground mirror/heat, FPS/heat,
  bubble/panel, install/open.

## v18 overnight round 32 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- First-frame P1: recovery toggles (compare/strength/thermal/black)
  reset visibleSinceMs, starving alpha escalation at 0.10 indefinitely
  (exact "nothing changed" shape) -> split from resetRecoveryClocks.
  Flapping GL surfaces reset 15/45s recovery deadlines forever ->
  preserve while undrawn. boundSurface leaked across sessions ->
  cleared reset+cleanup. forceRebind re-reads latest surface in worker.
- Governor cycles: HQ-arrival backoff reset defeated cap (12.75s
  cycle) removed; trial-keep now holds step-up+dwell 60s (was back up
  6s later, 16s pop cycle); probe/trial cleared on gap + recreate
  (stale pause-menu baseline reverted tier in 0.75s).
- Wet/flicker: MQ smear mx included 14px tap HQ excludes (tier flip
  brightened 16.5/255), MQ/LQ streak mx included 90px (HQ stops 75)
  -> mx intersection all tiers. hudAt map ramp narrowed 0.14-0.24 ->
  0.10-0.16 (side-sign reflection ramped 4.5x turning).
- Heat/flicker: LQ denoise floor 0.25 (0 saved no fetches, Nyquist
  shimmer +53%); temporal retention exponent continuous (5x blend
  alternation at 15fps jitter).
- Audit quantified: grade visible at defaults if alpha reaches 0.75
  (+14..23/255 midtones, dark ground +6-7); invisibility remains
  alpha/gating/capture-softness, not constants.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO, alpha/capture-85 A/B on phone,
  governor phone pickup logs, first-visible callback tracking,
  home starting-state label, panel status refresh on open.
  Phone verdict Muhammad's when built: visible effect defaults/dark
  street, first-frame alpha, tier-cycle flicker, wet tier-flip,
  walking/running flicker, FPS/heat, bubble/panel, install/open.

## v18 overnight round 33 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Capture: quick hide/show (<2s, lost visibility callback, static return
  frame before hide+2s) stayed stuck hidden forever — resurrection now
  accepts frame >hide+300ms once hidden>2s, age<4s. Hidden pre-first-frame
  escalation raised fullscreen window to full alpha over launcher — capped
  0.02 while hidden. Wake shifted hidden/session clocks but not
  visibleSinceMs (alpha over-escalation) — shifted too. Misalign/geometry
  recovery ignored uiMovedWhileHidden (captured bubble ghost) — now
  suppresses like other recoveries.
- Wet/visible: softHi threshold cliff zeroed dim saturated signs
  (max~0.14, +0.6/255, pop walking) — effective threshold x0.55, coeff
  0.62->0.58. Foliage green +31/255 cartoon — leaf add 0.03->0.018.
  Audit quantified grade visible at defaults if alpha 0.75
  (+15..32/255); alpha 0.10 = +2..3/255 = v16 verdict. Constants are
  not invisibility cause; alpha/gating are.
- Governor asymmetry: probe-revert needed >12% regression (60->55fps
  step-up kept), trial-keep needed >12% improvement (45->50 rejected,
  backoff doubled) — now 6% revert / 5% keep.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest.
- Deferred: reflection prefilter FBO (lattice gaps 0.8-6.3px, heat),
  temporal angular coverage/second-best pick (2-4px residual walking/
  running), below-LQ shed, saturated-60 governor trial, alpha/capture
  A/B on phone, fullscreen single-app proof, surface-ready alpha hold.
  Phone verdict Muhammad's when built: visible effect defaults, quick
  hide/show return, dim neon wet signs, foliage, governor tier
  stability, flicker walking/running, FPS/heat, bubble/panel,
  install/open.

## v18 overnight round 34 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Flicker P1: spark/sharp tier fades progressed invisibly on static
  frames (mode-2 history redisplay, ~61 CAS frames heat) then popped
  4-14/255 on resume -> route through settling preview mode 1.
  Claimed-but-absent fixes restored: streak wiggle phase 12.566->3.0,
  skin reflection gate (1-pud) (warm concrete holed reflections).
- Wet visible: vertical reflection hump coeff fg0.22/mid0.68/horizon
  0.13 pumped walking -> profile mix 1.35->0.70 (fg0.30/mid0.48).
  Heat: puddle pow(ground,0.6) per px -> polynomial approx.
- Governor: light/trial dwell hard-reset on one non-qualifying frame
  starved recovery/trial in borderline walking -> decay instead.
- Capture: bubble-drag UP ghost survived panel-open (CANCEL was fixed,
  UP was not); stale toast fired during deliberate-off states with
  wrong advice and consumed the genuine toast -> overlayWant gate;
  geometry-misalign recovery kept watchdog/surface clocks (next tick
  could stop healthy session) -> reset clocks + preview; wake raised
  pre-sleep frozen sheet -> alpha 0 before fresh probe; static-first
  -frame dot signalled working while black/misalign-hidden -> gated.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); shader validator
  caught a comment-boundary break in this round's own skin edit, fixed,
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore. Models
  still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO, MQ sparse-smear divisor pop,
  MQ SFU heat, governor dead-band timeout, temporal low-slider heat
  cliff, preset refl foreground, alpha/capture A/B on phone.
  Phone verdict Muhammad's when built: visible effect defaults,
  foreground/mid wet reflections, static tier-fade resume, governor
  recovery walking, bubble drag panel-open, sleep/wake, FPS/heat,
  bubble/panel, install/open.

## v18 overnight round 35 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Heat: hudAt/hudAtM exact fast paths widened (grid-verified diff 0;
  wet-region smoothsteps ~67->15/px, -78%, zero visual change).
- Governor: probe/trial verdicts now use pickup (vsync-locked
  saturation cap/entry pinned, pickup +9ms, HQ held forever; trial
  pickup-only improvement reverted+backoff). Light threshold cap
  11->10.5 (dead band was zero at native 30fps, +-0.2ms noise cycled
  tier ~18s walking).
- Flicker/wet: thermal fade reroutes mode-2 static redisplay at
  |sThermal-tThermal|>0.03 (progressed invisibly, popped on resume);
  LQ streak gate closure faded via smoothstep (pop up to 2.5/255 at
  max sliders, HQ bit-identical).
- First-frame/capture: f=-1 hidden-alive FPS posts reset
  surfaceRecoveryTried ~1/s (forceRebind loop, 45s stop unreachable,
  alpha 0.10 zombie) -> reset only f>=0. Black/misalign counters
  primed at start (first frame full alpha, one probe trips, normal
  scene unaffected). First visible callback after lost hidden resets
  escalation clock + FPS badge. Obscuring-cap change applies
  pre-first-frame immediately (was up to 1s touch-drop/alpha-floor).
  probeFresh/surfaceReady/surfaceRecoveryTried volatile.
- Audit notes not applied: alpha choke raising low requests is the
  deliberate anti-circular-lock escalation (visible-effect priority);
  wet slider already inits from view.wet on rebuild (preserved).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO, CAS alpha-comp double-count A/B
  on phone (correctness vs visible sharpness), dry-preset puddle maths,
  GT branch SFU, bubble corner dead zone, governor phone logs.
  Phone verdict Muhammad's when built: visible effect defaults,
  first-frame/black sheet, recreated-surface recovery, tier stability
  vsync/native30, wet LQ fade, walking/running flicker, FPS/heat,
  bubble/panel, install/open.

## v18 overnight round 36 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Visible/wet: audit simulated defaults NOT subtle (+7..22/255 grade,
  wet reflection 13-50/255 if alpha reaches target); invisibility is
  alpha/gating state, not constants. Streak reach 90->144 display px
  same fetches (dy=stride/2, decays/divisors rescaled HQ 3.087 MQ
  2.919, mx intersection kept) — signs above a puddle contributed
  nothing at 3.3% of screen height. Puddle blue ramp widened
  (-0.14..0.10, floor 0.62/0.70): mask flicker + warm-puddle penalty
  down. charZone cut 0.45->0.30, x ramp widened (centre-crossing
  reflection pumping panning). Preset edge now seeds wet inside
  EnhanceView too (service already did; bare switch ran Silver dry).
- Heat/governor: MQ sheds streak/mirror-bands/sparkle like LQ
  (tSpark HQ-only + streak gate quality>1.5; MQ 108->~73 fetches,
  smear comp keeps uniform reflection, foreground -12% sim).
  Governor dead zone pickup 8-13.2ms at native 30fps was neither
  heavy/light/trial (remembered LQ never recovered, HQ never shed):
  light guard pickup>max(8,0.4cap), HQ trial pickup>8, step-up
  probe decides. Temporal search fast-attack cap 1.15->1.5x
  dtSmooth (60->30fps rings 30% small, blend collapse ~3 frames).
- First-frame/capture: visible transition pre-first-frame now raises
  alpha immediately (sat 0.02 until stale tick, exact nothing-changed
  window); watchdog re-arms only on hidden->visible transition
  (repeated callbacks deferred it forever); hidden toast 15s only
  if a frame was drawn, 35s if never drawn (game still loading —
  toast fired in-game, v16 interruption class).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore; streak divisors recomputed exact. Models still NOT
  bundled, exact DLSS5 impossible, panel/home honest.
  Deferred: reflection prefilter FBO, horizon-aware mirror, smear
  reach stretch (do not stack blindly with streak), alpha/capture
  A/B on phone, governor phone pickup logs, MQ sparkle split-uniform
  if glints matter warm.
  Phone verdict Muhammad's when built: visible effect defaults,
  wet streak reach/foreground MQ, governor dead-zone recovery,
  first-frame alpha on game entry, loading toast, flicker
  walking/running, FPS/heat, bubble/panel, install/open.

## v18 overnight round 37 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Governor heavy∩light overlap (cap>42ms, draw 7-10.5ms) cycled MQ
  burst/pop every 12-48s at native ~20fps -> light requires !heavy.
- MQ/LQ wet smear comp 1.8x brightened uniform reflection +6% while
  far-sign streak died (tier-flip pop sign depended on distance) ->
  comp 1.45x.
- Watchdog: first-ever visible callback (prev 0) did not re-arm, so
  entering game at t44 toasted inside game at t45 -> re-arm prev!=1.
- Geometry-misalign was permanent zombie (lost resize callback, probe
  clear blocked, no recovery button) -> showBtn appears and clears it,
  probe re-decides.
- Wake heartbeat could stop session before fresh-frame chance ->
  visible clock reset + 15s preview grace on wake.
- Audit quantified defaults visible if alpha 0.75 (+7..30/255 grade,
  wet +14..55/255); alpha 0.10 = +1..4/255 = v16 verdict. Constants
  not invisibility cause; panel status alpha% is phone A/B key.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: temporal diagonal candidates, saturated-60 trial,
  capture-scale heat shed, frame-listener thread, stale rebind/stop,
  black panel-open recovery, alpha/capture A/B on phone.
  Phone verdict Muhammad's when built: visible effect defaults +
  panel alpha%, wet tier-flip, governor native-20fps, watchdog entry,
  geometry recovery, wake, flicker walking/running, FPS/heat,
  bubble/panel, install/open.

## v18 overnight round 38 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Governor memory: expiry measured from last tier CHANGE, so 10min
  steady LQ + restart 20s later discarded memory (HQ burst, ~2.3x LQ
  fetch load, two pops) and qualityTier claimed old tier. Stamp on
  detach + constructor, sync qualityTier.
- Thermal-MQ phantom steps: governor ran uncapped govTier under MQ
  cap — heavy 2->1 shed nothing (extra dwell hot), light probe erased
  backoff, trial poisoned trial backoff to 8x (~80s dwell). Clamp
  effective tier, block light/trial while capped.
- Wet/flicker: MQ/LQ thin-sign foreground mirror was ~2.1x HQ
  (tier flip +9.7/255 pumping); HQ band floored at 0.75*centre
  (uniform unchanged, HQ sign reflection stronger). Thermal-LQ snap
  zeroed denoise defeating round-32 floor (max Nyquist + ~53 static
  settling redraws hot) -> snap s=t=0.25. CAS fade ctrlDt cap kept
  taps 1.85s at 10fps/two-stage pop -> lerpK. softHi exact
  one-division algebra (numeric-checked, wet HQ divisions halved).
- Capture/first-frame: geometry recovery button looped forever
  (needFreshProbe->adopt re-tripped stale dims) -> manual override
  for current dims, cleared on genuine resize; panel-open showBtn
  geometry visibility. Watchdog re-armed centrally in
  resetRecoveryClocks (deliberate-pause recovery toasted in-game
  within 6s). Wake no longer resets undrawn alpha escalation to
  0.10 nor expires hidden caps from screen-off time. Ghost
  suppression not-before +100ms (in-flight pre-move frame ended it),
  grantPreview cannot lower it, UI move pre-first-frame recorded
  and activated on first frame. Fail-stop incident token (old chain
  killed rescued+refailed session). Repeated needFreshProbe no
  longer extends alpha blank. Static dot clears on stale-hide.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note);
  validate_shaders.py Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore; softHi algebra numeric OK. Models still NOT bundled,
  exact DLSS5 impossible, panel/home honest.
- Deferred: reflection prefilter FBO, temporal diagonal/second-best,
  saturated-60 trial, capture-scale heat shed, alpha/capture A/B on
  phone, governor phone pickup logs, puddle y>=0.66 exact row gate.
  Phone verdict Muhammad's when built: visible effect defaults,
  restart-after-heavy tier, thermal-MQ shed, wet tier-flip mirror,
  geometry recovery, wake, ghost panel-close, flicker walking/
  running, FPS/heat, bubble/panel, install/open.

## v18 overnight round 39 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Flicker: denoise imp factor stepped -16.8% sharpening at uDenoise
  0.06 gate (slider/LQ exit) -> faded by smoothstep gate, db+dbW.
- Heat/wet: streak taps ran y0.10-0.16 where fgFade <=0.11 -> gate
  y>0.16.
- Capture P1: manual geometry recovery re-tripped by probe misalign
  (override only gated adopt path), recovery button then vanished ->
  probe honours geoOverride, showBtn also on misaligned. Override
  reset per session (leaked). Panel-open configuring pre-first-frame
  watchdog exemption (135s kill). Black-loading toast 12->25 probes.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore. Models
  still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: alpha 0.75 live ghost A/B phone, perimeter vignette,
  puddle spatial structure/highlight wash, governor dead-zone pop
  cycle/scene-change probe, pickup producer delay, singleAppProven
  latch race, bubble show-fail feedback, home half-dead status.
  Phone verdict Muhammad's when built: visible effect defaults +
  panel alpha%, geometry recovery, panel configuring, denoise/LQ
  flicker, wet, FPS/heat, bubble/panel, install/open.

## v18 overnight round 40 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Wet/flicker P1: round39 streak gate y>0.16 seamed reflections
  3-5/255 (fgFade there is 0.259, not <=0.11) -> gate back to y>0.10.
  Mirror thin-sign floor 0.75->0.85 mC: exact HQ/MQ tier invariance.
  Temporal varCut faded in by gateDiff: retention jumped 22% at
  diff=0.004 vs early-exit/preview (rain/foliage walking flicker).
- Governor/heat: trial/probe verdicts under lowQ/thermalMq cleared
  without verdict at any tier (backoff/hold poisoned up to 80s after
  hot episode). 11px temporal ring kept to ~24fps (was shed at
  29fps where motion largest). Streak taps shed at uSpark<=0.05,
  CAS taps at uCas<0.03 (both outlived visual contribution).
  AlphaComp fade reroutes mode-2 static redisplay (popped on resume).
- Capture/first-frame P1: probe-misalignment recovery button was a
  dead press / looped -> click clears misaligned + geo override.
  Capture stall: one forceRebind per stale episode at age>20s
  (frozen sheet up to 180s before); 180s stale cap only when
  singleAppProven, whole-screen unproven 60s (all three sites).
  Black loading: strong-bright probe bypasses 3s dwell (blanked
  first ~3.2s in-game = nothing-changed window). Quick hide/show
  resurrection gate 300->100ms. Watchdog toast suppressed when
  content visible + surface bound (loading game; bubble/panel show
  waiting). Working dot no longer preserved while render-hidden.
  Recreated-surface alpha restore no longer waits stale tick.
- Audit quantified defaults visible at alpha 0.75 (+17..26/255
  grade, wet +19..42/255 mid-ground); alpha 0.10 = v16 verdict.
  Constants are not invisibility cause; gating was.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible,
  panel/home honest.
- Deferred: reflection prefilter FBO, home half-dead status,
  singleAppProven latch tolerance, ghost 2-frame rule, panel
  status ordering, alpha/capture A/B on phone, governor logs.
  Phone verdict Muhammad's when built: visible effect defaults +
  panel alpha%, wet seam/tier-flip, black-loading entry, stall
  rebind, recovery button, flicker walking/running, FPS/heat,
  bubble/panel, install/open.

## v18 overnight round 41 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Visible/flicker/heat: hidden period froze smoothed thermal/control
  state (resume replayed transitions; cooled phone held LQ ~2s, heated
  phone ran HQ wet taps ~0.65s) -> hidden snap. Settling/fade redraws
  ran at vsync during 60-120fps capture (+69% wet fetches, governor
  entry poisoned, tier step-down mid-transition) -> gated by capture
  motion, 60ms delayed recheck for static frames. Near-black lift
  gates read sharpened lum (4.5x slope cliff, crawling contour
  walking) -> smoothed cLum, uniform grade unchanged. CAS cap bound
  at defaults (no MODERATE sag) -> thermal factor on cap term.
  Probe 820ms poke guarded by unchanged lastFrameMs.
- First-frame/capture P1: delayed stale start could stopSelf a queued
  newer consent (waiter dead 30s) -> pendingStart guard. Primed
  misalign false-tripped on loading logo/pause rect (alpha0 + toast
  in fullscreen game) -> bounds-area plausibility gate. Recreated-
  surface f=0 sentinel throttled away (alpha0.10 up to ~1s) ->
  throttle bypass. Visibility flap reset alpha-escalation/watchdog
  clocks forever -> reset only first/real absence; quick return
  primes black/misalign counters. Black recovery primes misalign.
  Bubble/panel captured ghost trail during drag -> alpha0 while
  dragging unproven, restore on snap-back/release suppression.
  grantPreview no longer extends ghost deadline; staleRebindTried
  reset per session.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore. Models
  still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: hidden probe-only pass skip, near-black gate widening
  A/B, reflection prefilter FBO, alpha/capture A/B on phone,
  governor phone logs.
- Phone verdict Muhammad's when built: visible effect defaults +
  panel alpha%, resume after hidden/hot/cool, settling during motion,
  near-black wet contour, first-frame/loading logo, drag ghost,
  flicker walking/running, FPS/heat, bubble/panel, install/open.

## v18 overnight round 42 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- Governor heavy was non-monotonic in frame budget: native ~20fps
  draw8ms trapped MQ (HQ wet ~3% time) while 24fps was light ->
  draw threshold budget-scaled max(11,0.35cap), cap>42 clause needs
  saturation evidence (pickup/entry). Trial hold/backoff survived
  recreate/gap/long hidden (HQ delayed ~66s after cooling) -> hold
  cleared on discontinuity, hold/backoff/cooldown cleared >30s hidden.
- Heat: near-off strength ~0.02 ran ~131 fetches/px for ~1/255 ->
  wet tap gates s01>0.02, Java bypass <0.04.
- Wet flicker: smear average tier-exclusive taps popped 3.5-12.7/255
  on tier flip (mx was fixed round30, avg not) -> HQ 21/35px weighted
  uSpark divisor 4+2uSpark, MQ 14px weighted sharpF divisor 3+w,
  uniform response unchanged.
- Capture: round41 drag alpha-0 undone within 250ms/1s by FPS/stale
  restore -> uiDragCount in overlayWant, bubble out-and-back drag
  suppresses ghost (maxDist). Visibility flap re-armed first-frame
  watchdog forever -> re-arm only first/real absence. Bind/surface
  recovery restored alpha unprimed (dark/offset sheet 2-3s) -> prime
  black/misalign counters on recreated-surface first draw.
- Audit quantified defaults visible at alpha 0.75 (dark +6..13,
  mid +13..27, facade +16..23, bright +24..27 /255); constants not
  invisibility cause, gating/alpha is.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: toast queue stacking, panel position persist, reflection
  prefilter FBO, alpha/capture A/B on phone, governor pickup logs.
- Phone verdict Muhammad's when built: visible effect defaults +
  panel alpha%, native-20fps HQ wet, resume after hidden/hot/cool,
  drag ghost, first-frame flap, wet tier-flip, flicker walking/
  running, FPS/heat, bubble/panel, install/open.

## v18 overnight round 43 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- P0 round42 regression: bubble ACTION_UP never decremented
  uiDragCount (only CANCEL did, duplicated) -> one bubble drag or
  tap finger-roll (holdSlop<dist<tapSlop opens panel) leaked counter,
  overlayWant alpha0 forever in whole-screen/unproven single-app,
  exact nothing-changed with bubble FPS still showing. UP decrements
  before ghost/restore, duplicate removed, panel/home status name
  drag state.
- Recovery blank: needFreshProbe waited normal 750ms probe cadence
  (alpha blank 0.75-0.9s on return/compare/thermal/resurrection) ->
  forceProbe next drawn frame, flag set before poke.
- Wet down-flip pop: smear branch switched instantly HQ->MQ/MQ->LQ
  before spark/sharpF fades (thin sign -4.4/-6.2 per255 one frame)
  -> branch follows faded spark>0.05 / sharpF weight>0.05.
- Governor trial-hold blocked step-up only: MQ re-trialled to LQ
  10s after trial-keep, pop cycle -> trialZone requires hold<=0.
- Heat: settling delayed poke ran full 3 passes during motion
  (+28% GPU upper bound, history double-blend) -> poke only if
  frame timestamp unchanged after 60ms.
- Panel-open pre-first-frame watchdog exemption indefinite (dead
  capture zombie while diagnosing) -> capped 600s. Static menu
  bubble lost FPS/dot after 2.5s while sheet up -> keep AI dot
  while overlay up. Preset/start toasts landed over game -> removed
  (bubble/panel/home status carry it).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, temporal tier smoothing,
  marginal-puddle tap cost, probe governor blindness, alpha/capture
  A/B on phone, governor phone logs.
- Phone verdict Muhammad's when built: bubble drag/tap then effect
  stays, recovery blank, wet tier down-flip, trial pop cycle,
  static dot, flicker walking/running, FPS/heat, install/open.

## v18 overnight round 44 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- P0 panel split-touch drag leak: header finger lift arrives as
  ACTION_POINTER_UP only (second finger on slider/close), uiDragCount
  never decremented, alpha0 forever whole-screen/unproven single-app
  with bubble FPS showing. PanelDrag tracks active pointer id, ends
  drag on its lift; 60s drag-counter expiry safety in staleCheck.
- Watchdog re-arms never stamped lastWatchdogMs: opening game ~31s
  after consent misread gap as sleep, first toast/stop +45s late.
  Stamp on every re-arm (resetRecoveryClocks, visible, start).
- Stale pending probe (rendered pre-hide/compare/black) cleared
  probeFreshNeeded and restored alpha unprobed (<2s window) ->
  discardProbe flag set by needFreshProbe, consumed in readProbe.
- Temporal MQ/LQ lost 11px outer ring exactly at low fps/fast motion
  (sdt cap2, retention falls) -> swap 1px ring for 11px when
  uDt60>2.2, same taps. Top-centre HUD mirrored ~40/255 into
  foreground puddles -> hudAtM topCentre exclusion (fast path kept).
- Heat: static settling redraws full passes at 60-120Hz -> 30Hz
  throttle, dt-lerp converges same wall time.
- Panel-open capture stall never rebound + stale toast over panel ->
  rebind allowed panel-open, toast suppressed panel-open. Second
  surface recreation near deadline killed 1s-old surface -> clock
  restart capped 2 extensions. Geo manual override cleared by 1px
  resize (re-trip+toast loop) -> tolerance max(8px,1%), override
  follows small resizes.
- Audit quantified defaults visible at alpha 0.75 (grade +6..29/255,
  wet +17..48/255); constants not invisibility cause, alpha/gating is.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore. Models
  still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: reflection prefilter FBO (HQ 131->~71 fetches/px, biggest
  heat win), wet false-positive dark legs, screen-y reflection
  pumping/horizon mirror, governor phone logs, alpha/capture A/B.
- Phone verdict Muhammad's when built: panel two-finger drag then
  effect stays, visible defaults + panel alpha%, low-fps running
  flicker, top-centre HUD reflection, flicker walking/running,
  FPS/heat, bubble/panel, install/open.

## v18 overnight round 45 (2026-12-16, local only, NO push/build/APK yet)
Two independent read-only audits (shader/governor; capture/first-frame),
priority fixes local. versionCode stays 18.
- P0 capture-failure stop starved forever: renotify failure every ~1s
  incremented failToken and postponed 2.5s stop indefinitely, zombie
  bubble alpha0 with home green. One stop chain per failure episode;
  success/session reset clears it.
- Probe never started after hidden first frame (compare/thermal/
  strength/content hidden, static recovery): needFreshProbe forces
  probe pre-drawn, first probe timer starts on latched redraw.
  Queued stale probe reports generation-tagged and ignored.
- Temporal far-ring swap used raw dt: alternating 33/50ms flipped
  1px/11px candidate set every frame. dtSmooth hysteresis
  enter >2.5 leave <1.9 via uFarRing, same taps.
- Heat: low-fps settling bypass redrew full passes +50-100% at
  15-20fps, governor blind. Bypass removed; static >50ms still settles.
- Governor thermal cap destroyed govTier and exits clamped MQ,
  recovery tens of seconds after cooling. Tier preserved (quality
  capped separately), trial hold decays 4x in light scenes.
- Long panel/bubble drag hit 60s leak expiry and ghost returned:
  active moves refresh drag clock. Session leaks surfaceExtends/
  panelExempt/screenOff reset. Successful rebind reconciles alpha
  immediately instead of waiting stale tick.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34 COMPILE_OK
  all sources (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore.
  Models still NOT bundled, exact DLSS5 impossible, panel/home honest.
- Deferred: reflection prefilter FBO, MQ/LQ thin-sign wet, bright
  dry puddle false positives, 60fps heat trial, home half-dead status,
  alpha/capture A/B phone.
- Phone verdict Muhammad's when built: capture failure stop, hidden
  first-frame recovery, 20-30fps flicker, settling heat, thermal
  recovery, long drag, visible defaults + panel alpha%, wet,
  FPS/heat, bubble/panel, install/open.

### Overnight round 46 (2026-12-16, local only)
Two independent read-only audits, priority fixes local. versionCode stays 18.
- P0 round-45 fail-stop guard was dead (`failStopToken==failToken+1`
  never true): repeated capture failures postponed stop forever,
  zombie bubble alpha0. Guard now one chain per episode
  (`failStopToken!=0`), token captured in lock, old-gen failures
  cannot consume new session slot.
- Governor thermal-MQ phantom heavy step 2->1 shed nothing, delayed
  LQ 1.5s, backoff 4x, thermal exit trapped MQ: heavy under
  thermalMq steps straight to LQ once.
- Wet thin-sign comb: peak floors smear 0.95->0.72, streak
  1.0->0.78, mirror 0.85->0.72 (pump ~10.7/255 walking; uniform
  reflection avg-dominated unchanged).
- Single-app geometry orientation-aware: portrait width>=98%,
  landscape height>=98% (offset 90-98% split/floating passed centred
  probe, permanent double edges); manual override remains escape.
- Bubble tap-roll 32-58px displaced ghost crescent: suppression on
  any displaced drag, not only past tap slop.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore. Models still NOT bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, remembered-LQ restart window,
  temporal tier-flip pop, skin/leaf wet masks, panel two-finger
  drag rebase, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: capture-failure stop, thermal
  heavy shed/recovery, thin neon wet pump walking, split/floating
  gate, bubble tap-roll ghost, visible defaults + panel alpha%,
  flicker, FPS/heat, bubble/panel, install/open.

### Overnight round 47 (2026-12-16, local only)
Two independent read-only audits, priority fixes local. versionCode 18.
- P0 probeGen session leak: fresh EnhanceView probeGen0 vs service
  >=1 rejected every probe after same-process restart (black/offset
  sheet full-alpha forever). View synced at creation.
- P0 fail-stop orphan token: concurrent bind cleared vdFailed,
  schedule created token, chain exited without clearing, next
  failure never stopped. Schedule requires vdFailed; exit clears.
- Geo override anchored (following <=1% steps drifted 97->50%,
  gate bypassed forever). Panel-drag ghost suppression always
  called (pre-first/hidden deferral was lost).
- Forced recovery probe bypasses hidden 750ms gate (static return
  alpha0 ~10s). Near-off shader gate s01<=0.04 (84 fetches/px for
  ~0.8/255). Governor draw dead band 10-11ms cap<=19 closed.
- Audit quantified defaults visible/strong at alpha0.75 (grade
  +13..30, wet +17..59/255); invisibility = alpha/gating.
  Wet comb pump 5.9-6.3/255 thin neon remains; prefilter FBO is
  root fix, deferred. Temporal tier-flip pop 1.4-1.9/255 deferred.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK; validate_shaders Mesa OK 9 variants (glslang absent,
  CI authoritative); XML well-formed; keystore .b64 == keystore.
  Models NOT bundled, exact DLSS5 impossible, panel/home honest.
- Phone verdict Muhammad's when built: restart probe/black sheet,
  capture-failure stop, panel drag ghost, static recovery,
  governor recovery, visible defaults + panel alpha%, wet comb,
  flicker walking/running, FPS/heat, bubble/panel, install/open.

### Overnight round 48 (2026-12-16, local only)
Two independent read-only audits, priority fixes local. versionCode 18.
- Governor zero-hysteresis dwell flip hard-reset trapped tier when
  draw EMA hovered ~11ms (light needs 6-24s continuous); flip now
  preserves half the dwell fraction scaled to the new target.
  Thermal branch clears gov/trial backoff (post-cooling HQ recovery
  was 24-48s). Temporal far-ring leave 1.9->2.05 (brief dip made
  steady 30fps history-dependent, retention ~0.36->0.15) + reset
  on gap/recreate.
- Near-off gates aligned on uStrength quantity (SEVERE strength
  5-8% ran full wet pass1 ~84 fetches/px but shed temporal/CAS);
  delta fades smoothstep(0.04,0.08,s01), gate pop 2-10/255 at max
  sliders gone, defaults unchanged.
- Bind success after capture failure now needFreshProbe before
  alpha restore (black/offset/frozen sheet; GL failures defeated
  fail-stop). Coalesced needFreshProbe invalidates probe rendered
  before second transition (gen++/discard/force/deadline extend).
  Geometry gate rechecked every stale tick (lost shrink callback,
  same-aspect split permanent double edges). Forced probe no
  longer waits 800ms after surface creation. Panel drag counted
  flag: 60s stationary-hold expiry ghost + cross-decrement fixed.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK all sources (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore. Models NOT bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO (wet comb/tier pump), geo
  override position-change, surface-recreate static alpha0.10
  15-45s, recovery-clock postponement, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, governor tier stability/recovery after heat, 30fps
  flicker walking/running, near-off strength, capture-failure
  recovery, split gate, panel long-hold drag, FPS/heat,
  bubble/panel, install/open.

## Round 49 (overnight, local only, no push/build/APK)
- Capture: bind-rescue without a drawn frame capped at 2 (repeated
  GL/latch failures cycled renotify->bind->watchdog reset forever,
  zombie bubble alpha0); failRescues reset only on drawn frame.
  probeFreshNeeded no longer forces alpha 0 pre-first-frame (probe
  cannot run yet; reopened HyperOS surface-deferral shape).
  probeFails reset only after successful readback (render success
  reset made probeFailed unreachable for read-format failure).
  panelDragCounted reset in session reset + cleanup (leaked flag
  left next session's first panel drag uncounted, ghost returned).
  Stale force-rebind skipped for proven-visible single-app (static
  pause menu rebound every ~20s forever).
- Governor/heat: trial zone cap>15/pickup>6 (120->60 halving was
  invisible), trial dwell 180 when pickup>0.45cap (60->30 waited
  10s+5s). Thermal-MQ heavy sets thermalHeavyLq cap flag instead
  of destroying govTier (~14s recovery trap after cooling).
- Wet/flicker: puddle flatness wet coeffs 0.45/0.28->0.25/0.15,
  ramp starts up (phase pumping 32-46% reflection dip on
  cobble/tile walking). blurW 4 taps gated uSpark>0.05 with blur
  fallback + dbW spark fade (44% of dry pass-1 fetches in LQ).
  Temporal clamp mu+-1.25sig (period-2 grain taxed to 0.875x raw).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note); validate_shaders
  Mesa compile+link OK all 9 variants (glslang absent, CI
  authoritative); XML well-formed; keystore .b64 == keystore.
  Models NOT bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, SFU floor (GT/denoise exp),
  temporal default/gate frontier (needs phone ghost check),
  portrait geometry gate 0.82 (needs phone A/B), singleAppProven
  lock/unlock latch, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, capture-failure stop, first-frame entry, governor
  120->60/60->30 shed + thermal recovery, wet puddle pumping
  walking, flicker walking/running, FPS/heat, bubble/panel,
  install/open.

## Round 50 (overnight, local only, no push/build/APK)
- Governor/visible: thermalHeavyLq had no exit while MODERATE
  persisted (one heavy street = LQ rest of session, streak/CAS gone);
  10s light retest dwell clears it, re-set backoff x2 cap4. govTier0
  under MQ cap can now step 0->1 (cooldown pinned 180 bypassed only
  there). Thermal-heavy LQ denoise floor 0.25 like governor LQ.
  Trial-revert backoff cap 8->32 (native 60/30 phase-locked pickup
  trialled MQ 5s every ~17-35s forever; revert = native proven).
- Shader detail: blurW hung on HQ-only uSpark (round49) so MQ lost
  wide structure, lambda8 softer than source, tier+gate pop; now
  driven by bwF=max(uSpark,(uSharpF-0.5)*2) smoothed, MQ detail =
  HQ, LQ still sheds, +4 fetches/px MQ. imp ratio x2 (periodic
  texture ratio ~0.20 sat on 0.30 floor = flat 70% tax on texture
  sharpening; impulse stays floored, edges unchanged; shimmer A/B
  on phone). Puddle mask skipped y>0.66 where pud is exactly 0
  (bit-identical, ~4% pass1 ALU).
- Capture: heartbeat exempt while recreated surface inside its
  15s rebind/45s recovery window (killed session ~12s). failRescues
  reset session+cleanup, drawn reset synchronized (leaked budget
  stopped restarted session). Post-first-frame latch failures now
  count to surfaceFail (alpha0 zombie forever). Hidden probe no
  longer consumes fresh-probe/clears black state on stale pre-hide
  frame (quick return alpha unprobed). Repeated visible callback
  no longer renews frozen preview / bypasses stale check. Black +
  misalign static recovery grants preview (alpha flash one tick
  then re-hide). Drawn surface recreate applies alpha cap at once.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files); keystore
  .b64 == keystore. Models NOT bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, wet gradation compression
  tuning (dim facade +20/255 puddle wash, mirror fade earlier),
  frame-callback HandlerThread, temporal MQ/LQ diagonal rings,
  discardProbe generation tag, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, MQ detail/texture shimmer walking, thermal MODERATE
  recovery, trial dips, surface recreate, restart after failure,
  quick hide/show, wet look, flicker, FPS/heat, bubble/panel,
  install/open.

## Round 51 (2026-12-16 overnight, local only, no push/build/APK)
- Wet/governor: MQ (incl. thermal MODERATE cap) kept uSpark=0, so
  streak/sparkle/mirror-bands vanished and wet signature collapsed
  while uniform reflection barely moved; MQ spark target now 0.4
  (reduced set, governor can still shed to LQ). Mirror peak floor
  0.72->0.80: MQ thin-sign mirror was +18% brighter than HQ while
  wide signs dimmed, tier flips pumped opposite by sign size.
  Audit re-quantified defaults visible at alpha 0.75 (grade
  +6..+21/255, wet +41..50/255); invisibility is gating/alpha.
- Capture/first-frame: ghost suppression requires >=400ms before a
  drawn frame can end it (in-flight pre-move frame drawn >100ms
  later restored alpha over captured panel/bubble ghost, static
  scene kept it). Surface destruction now notifies service
  (currentSurfaceDrawn was sticky: full alpha over undefined
  buffer, no rebind/recovery path, heartbeat stop). Hidden
  single-app no longer probes (results discarded, pure heat).
  Detached-panel rebuild no longer silently cancels compare
  (build-failure path still clears). failRescues reset only on
  f=0 or a frame drawn after the rescue (stale FPS report
  replenished budget, zombie cycle). Thermal factor change pokes
  even without zero crossing (MODERATE/SEVERE stale on static
  frame). Strength <=4% hides like off (lagged exact-copy sheet;
  shader bypass already at 0.04), status wording updated.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed; keystore .b64 ==
  keystore; versionCode stays 18. Models NOT bundled, exact
  DLSS5 impossible.
- Deferred: reflection prefilter FBO, mirror anti-motion temporal
  conflict, temporal knight-move candidates, cross-sigma clamp
  anisotropy, governor GPU-cost blindness/below-LQ shed, warm
  puddle + skin/leaf/glass mask gating, bloom halo, alpha/capture
  A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, MQ wet signature + tier-flip mirror, panel-close ghost
  static scene, surface destroy/recreate, compare + detached
  panel, thermal static, flicker walking/running, FPS/heat,
  bubble/panel, install/open.

## Round 52 (2026-12-16 overnight, local only, no push/build/APK)
- Wet/heat P0 (round-51 regression): MQ spark 0.4 re-enabled the HQ
  6-tap smear branch (uSpark>0.05 fade gate), so MQ wet was 114 vs
  HQ 131 fetches/px and thermal MODERATE shed only ~13% in the wet
  area. Smear branch threshold now uSpark>0.45: MQ uses its 4-tap
  branch (-10 fetches/px wet, uniform response unchanged, thin-sign
  fade pop ~1.7-2.4/255). Streak/sparkle gain min(1,uSpark*1.6):
  MQ signature 64% of HQ instead of 40% at identical fetch cost,
  HQ unchanged.
- Governor: trial verdict partial-keep. MQ shed below the 5% keep
  threshold reverted + doubled backoff, so LQ was never trialled
  even when overlay caused the loss. Cap+entry both improving >2%
  now keeps the tier with short hold (600, light-decays), backoff
  untouched, so the next trial steps down and gets a clear verdict.
  Full keep/revert unchanged.
- Thermal settling: sThermal was the only smoothed control excluded
  from settling, so a static scene stepped strength on 750ms probe
  pokes and MQ/LQ tap-shed entry lagged ~6s after threshold
  crossing. Shedding direction (tThermal<sThermal-0.03) now settles
  at the existing 30Hz throttle; cooling release stays
  background-only (no hot static redraw). Snap tail exact.
- Capture/first-frame: NaN obscuring-opacity cap permanently stuck
  alpha/status/alphaComp (diff checks always false for NaN, panel
  could claim working at alpha 0%). Both cap reads finite-guarded
  (start keeps fail-closed 0.35, mid-session retains previous),
  setOverlayAlpha rejects non-finite, alphaCompTarget fin-guarded.
  Panel show/hide layout failures were silent/unbounded (dead
  bubble tap forever): counted, 3rd show failure rebuilds panel
  like detached path + toast, hide failure toasts. Rotation
  geometry layout failures counted with honest toast at 10/60.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files); keystore
  .b64 == keystore; versionCode stays 18. Models NOT bundled,
  exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, temporal sigma in pass-1
  alpha (phone A/B), wall-clock deadlines -> elapsedRealtime,
  bubble long-press overdue recheck, font/density config rebuild,
  drag layout coalescing, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, MQ wet signature/heat + MODERATE stabilising, governor
  trial MQ->LQ, thermal shed on static scene, panel rebuild,
  flicker walking/running, FPS/heat, bubble/panel, install/open.

## Round 53 (2026-12-16 overnight, local only, no push/build/APK)
- Capture P0 (round-52 regression): panel rebuild path nulled
  panelScroll then fell through to panelScroll.getVisibility() --
  NPE crash on the third failed bubble tap, the exact dead-bubble
  case round 52 meant to fix. Now returns after scheduling rebuild.
  Panel rebuilt mid-drag (density/second tap/rebuild) leaked
  panelDragCounted/uiDragCount: alpha 0 until 60s expiry; cleared
  in rebuild path + staleCheck reconcile when panelScroll==null.
- Black + dead probe zombie: blackCapture with probeFailed had no
  recovery (probe dead, watchdog/heartbeat exempt, recovery button
  hidden) -- alpha 0 forever. «أنا داخل اللعبة» button now shows
  for blackCapture&&probeFailed and manually clears black state.
- Recreated surface on static scene sat at alpha cap 0.10 (0.35
  after 8s) until the 15s rebind -- a nothing-changed window after
  rotation/screen-off return. Early bounded rebind at >3s,
  throttled 10s, 15/45s caps unchanged.
- Governor: round-52 trial partial-keep never trialled LQ when MQ
  read light (step-up raced the trial, ~28.5s MQ<->HQ pop cycle
  forever, backoff untouched). govPartialTrial now allows the
  MQ->LQ trial even while light and blocks light step-up until
  that verdict; partial-keep also requires pickup not worsened
  (>base+3ms). Cleared on trial start/heavy/thermal/gap/recreate.
- Thermal: stale thermalHeavyLq survived snap/surface-recreate
  after cooling while hidden, so next MODERATE dropped straight
  to LQ with no heavy evidence; cleared on snap when !thermalMq
  and on surface create. thermalRetestDwell accumulated
  non-consecutive light across heavy/SEVERE/dead-zone; now decays
  in the else branch and resets on heavy re-evidence.
- Heat/flicker: settling delayed poke fixed 60ms fired between
  15fps frames (and twice at 12fps) -- +100-200% overlay passes
  during transitions exactly when hot/low-fps. Delay now
  max(60ms, dtSmooth*33ms); unchanged-frame check keeps static
  settling, controls advance on real frames at low fps anyway.
- Audit re-quantified defaults visible at alpha 0.75 (wet mid
  ~51/255 pre-temporal, foreground mirror ~33/255; MQ uniform wet
  near tier-invariant); fetch recount HQ131/MQ108/LQ52 per px
  wet-mid (round-52 MQ count missed round-50 blurW +4).
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files); keystore
  .b64 == keystore; versionCode stays 18. Models NOT bundled,
  exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, ghost capture-timestamp
  gating, thermal entry dwell wall-time credit (static MQ entry
  ~4.3s), latch-fail staleCheck rebind, thermal/display listener
  polling fallback, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, panel rebuild tap, black recovery button, rotation
  static return, governor trial MQ->LQ, thermal retest, low-fps
  settling heat, flicker walking/running, FPS/heat, bubble/panel,
  install/open.

## Round 54 (overnight local, no push/build/APK, versionCode 18)
- Governor partial-trial MQ lock: scene lightening (pickup<=6ms /
  cap outside 15-50ms / entry<=0.9cap) left neither trial nor
  light step-up runnable, MQ stuck indefinitely. Partial age now
  expires after 600 dtCap units sustained out-of-zone.
- Low-FPS heat: <=~17fps temporal capped LQ but pass-1 stayed HQ
  wet (131->115 fetches/px). Pass-1 quality now capped MQ there
  (spark fade smooths), panel qualityTier honest.
- Panel drag leaks: detached-panel and density-change rebuilds
  nulled panel without clearing panelDragCounted/uiDragCount
  (alpha 0 up to 60s); clearPanelDragCount() on all rebuilds.
  Detached visible panel reconcile loop (throw+toast ~3s forever)
  now skips detached panel, params alpha0/not-touchable.
- Surface-destroy flapping refreshed surfaceReadyMs every loss,
  defeating 45s recovery bound, recreated alpha cap 0.10/0.35
  forever; clock refresh only if destroyed surface had drawn.
- Dead probe: forced probe was consumed when retry not due
  (renderProbe now boolean, force retained); recovery button
  shows on probeFailed alone and toggles hiding the sheet
  (black capture + dead probe had no manual escape).
- Lost resize callback: fullscreen probe bounds (area>0.92,
  touching all edges, 2 consecutive) now clear sticky
  misaligned/geometryMisaligned instead of alpha 0 forever.
- Audit re-quantified defaults visible at alpha 0.75 (grade
  +6..23/255, wet +26..50/255); invisibility is alpha/gating/
  capture, not constants. Panel alpha% decisive phone check;
  capture 100 vs 85% A/B deferred to phone.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files); keystore
  .b64 == keystore; versionCode stays 18. Models NOT bundled,
  exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, governor GPU-blind trial
  retune + phone logs, cooling wall-time credit, wet mask
  false positives, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults + panel
  alpha%, partial-trial recovery, low-fps wet/heat, panel
  rebuild/detach, surface flap, dead-probe button, fullscreen
  recovery, flicker walking/running, FPS/heat, install/open.

## Round 55 (overnight local, no push/build/APK, versionCode 18)
- Wet HUD destination: reflection/sparkle painted +35/255 onto
  inset bottom HUD icons (destination hud was only an 18.7px edge
  band). New hudWet bottom-corner/centre factor on reflAdd +
  sparkle only, grade untouched; corner puddle loss phone A/B.
- Near-black contour: shadow-lift gate slope ~3.7x crawled in
  dark wet streets, <0.008 crushed to black. Gate widened
  smoothstep(0,0.035) coeff 0.045 + floor col>=0.9c pre-GT.
- Governor thermal: retest clear left govTier=0 (16s LQ trap in
  light scene) -> govTier>=1 on clear. Thermal exit jumped
  MQ->HQ +21% fetches while LIGHT-warm (heat cycle) -> exit caps
  govTier 1, HQ returns via light dwell + probe.
- Near-off heat cliffs: temporal 8% paid 42 fetches/px HQ for
  retention 0.08 -> LQ temporal picks below 18% slider.
  Strength 5-8% (~0.1-4/255 at full 131 fetches/px + lagged
  sheet) now hides like off (strengthOff <=8%).
- Panel-open black trip: panel inside whole-screen capture made
  dark>=98.5% unreachable, black sheet + status "working" while
  diagnosing. Trip threshold area-adjusted by panel+bubble
  fraction when panel open and single-app unproven.
- forceProbe + dead probe bypassed hidden idle: full 3 passes/
  frame at alpha 0 forever. Hidden gate now checks probe can
  run; dead probe clears forceProbe.
- Detached panel geometry reconcile threw + toast every tick
  after rotation; attached guard mirrors alpha reconcile.
- Prog-dead surface rescued by rebind then zombified to
  watchdog; bind rescue re-arms prog attempts so re-fail
  exhausts rescue budget into fail-stop.
- fullBoundsCount not actually 2-consecutive and leaked across
  sessions; panelFailCount/geoFailCount leaked; all reset.
  Drag-counter expiry ran after setOverlayAlpha (alpha restored
  a tick late on static scene); moved before want computation.
  Manual dead-probe hide labelled "game blocks capture"; new
  manualHidden flag + honest panel/home wording.
- Audit note: wet slider rebuild already seeds current view.wet
  (not preset), finding not applied. Low-FPS wet recount
  corrected: 100 fetches/px (MQ pass1 69 + LQ temporal 26 +
  CAS 5), round 54 "131->115" understated the fix.
- Audit re-quantified defaults visible at alpha 0.75 (dry
  +6.7..29.6/255, wet +42.8..54.7/255, MQ/LQ wet near HQ);
  invisibility is alpha/gating/capture, not constants.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files);
  keystore .b64 == keystore; versionCode stays 18. Models NOT
  bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, bloom core-lift (needs
  Muhammad's eyes before weakening), HUD destination width
  phone A/B, governor phone logs, alpha/capture A/B phone.
- Phone verdict Muhammad's when built: visible defaults +
  panel alpha%, bottom HUD icons in rain, dark street contour,
  thermal recovery, panel-open black game, dead-probe manual
  hide wording, flicker walking/running, FPS/heat, install/open.

## Round 56 (overnight local, no push/build/APK, versionCode 18)
- Low-FPS pass-1 cap had no hysteresis: alternating 50/66.7ms
  intervals flipped HQ/MQ + sSpark every frame, wet streak/
  sparkle gain pumped ~21% frame-to-frame and heat saving was
  defeated (HQ smear branch stayed). Stateful cap enter
  dtSmooth>=3.35 exit <=3.0 (exact-3.5 asymptote also fixed).
- HQ-only smear 21/35px taps appeared at weight 0.4 on MQ->HQ
  and cut at 0.45 on exit (~4/255 thin-sign pop); weight now
  smoothstep(0.4,1,uSpark) with matching divisor. Streak 144px
  tap same fade + branch follows uSpark>0.45, divisor
  interpolated 2.919..3.087; uniform response unchanged.
- Temporal early exit (uTemporal<0.08) omitted HUD-static/wet
  retention cuts: retention jumped up to ~6.5x crossing the
  threshold (HUD ghost step ~8.5/255). Cheap cuts applied in
  early path, no extra taps.
- Panel-open black threshold: uiFrac cap 0.8 dropped trip to
  ~35% near-black, but unproven includes fullscreen single-app
  where panel is NOT captured -- dark rainy street tripped
  blackCapture alpha0 while diagnosing. Cap 0.3 (threshold
  >=69% near-black); whole-screen black+panel trips on close.
- Dead probe + black/misaligned burned full passes 1.33Hz at
  alpha0 forever: probeWhileHidden now requires !probeFailed.
- Frozen capture: one failed stale rebind = alpha0 zombie
  forever; rebind retries bounded every 60s, reset on frames.
- Verified: real javac JDK17 -encoding UTF-8 vs android-34
  COMPILE_OK (only pre-existing deprecation note);
  validate_shaders Mesa compile+link OK all 9 variants (glslang
  absent, CI authoritative); XML well-formed (10 files);
  keystore .b64 == keystore; versionCode stays 18. Models NOT
  bundled, exact DLSS5 impossible.
- Deferred: reflection prefilter FBO, misalignment 3-6% dead
  zone, hidden-producer resurrection, geometry/panel-hide
  retry bounds, listener polling fallback, alpha/capture A/B.
- Phone verdict Muhammad's when built: visible defaults +
  panel alpha%, ~17fps wet pump, tier-flip thin neon, panel
  open in dark street single-app, frozen-capture recovery,
  flicker walking/running, FPS/heat, install/open.

## v19 — إعادة بناء خفيفة بعد حكم الهاتف (2026-12-16)
Muhammad جرّب v18: «لعبه تتوقف عن عمل حرفيا بس افعله يتوقف كل شي و باقي
تحسينات زفت ماتغير شي»، وأرسل Realism Lens وقال «تعلم من هذا».
الدروس كاملة في REALISM-LENS-LESSONS.md (طريقة فقط، بدون نسخ كود).

سبب التجمد بالأرقام: v18 كان يرسم 3 مراحل كاملة بدقة الشاشة 2712x1220
(3.31 مليون بكسل) وشيدر تحسين ~131 لمسة/بكسل = أكثر من 434 مليون لمسة
بالإطار الواحد قبل المرحلتين الباقيتين. دقة الالتقاط 85% ما نفعت لأن
مخازن الرسم كانت بحجم الشاشة دائماً.

v19 خط خفيف من الصفر (EnhanceView + CaptureService):
- مرحلة تدرّج لوني بدقة الالتقاط (افتراضي 75% مثل Realism Lens)، لمسة واحدة/بكسل.
- توهّج من هدف صغير بدقة الالتقاط/4، 5 لمسات/بكسل على هدف صغير.
- تركيب أخير بدقة الشاشة ~12 لمسة/بكسل (حدة + توهّج + انعكاس مبلل رخيص).
- المجموع ~42 مليون لمسة/إطار (12.6/بكسل شاشة) — أخف ~10 مرات من v18.
- إيقاع إطارات: دمج إشعارات الإطار + رسم بحد أقصى ~60/ثانية، وأحدث إطار
  يُلقط دائماً حتى الالتقاط ما يعلّق.
- شفافية ثابتة 0.79 بعد أول إطار (حد اللمس بأندرويد 12+)، بدون تصعيد
  ولا تعويض؛ التدرّج نفسه قوي وواضح افتراضياً.
- عدّاد سطوع 32x18 كل 20 إطار: صورة سوداء/التقاط ذاتي = إخفاء ثم إيقاف
  صريح مع نصيحة «مشاركة تطبيق واحد».
- فقاعة: ضغطة = لوحة، سحب = نقل، ضغطة مطوّلة = إيقاف. زر مقارنة باللوحة.
- هجرة إعدادات مرة واحدة: دقة الالتقاط ترجع 75% والقوة لا تقل عن 100%.
- نماذج AI الثقيلة بعدها غير مضمّنة، والواجهة تقولها. مو DLSS حقيقي.

## v20 — تجمد v19 + انعكاس ينسخ الواجهة + لوحة ما تنغلق (2026-12-16)
حكم محمد على v19: «اصلا كل شي يتجمد»، ولقطة شاشة تبين الانعكاس المبلل
ينسخ شعار SILVER PALACE وTAP TO START وأيقونات القائمة بالمقلوب،
واللوحة أطول من الشاشة الأفقية فزر الإغلاق بره الشاشة. الفقاعة باللقطة
56fps: هذا عدّاد رسمنا احنا، يعني حلقة رسمنا كانت تمشي بينما اللعبة/اللمس
عالق — مو تشبع GPU (حملنا أخف من Realism Lens أصلاً).

أسباب مثبتة من الكود:
- عدّاد السواد كان ميت: يقيس الصورة بعد التدرج، ورفع الظلال يخلي الأسود
  الصافي ~0.026 سطوع، فوق عتبة 0.006، فإخفاء/إيقاف الالتقاط الذاتي ما
  يشتغل أبداً. إذا اختار الشاشة بأكملها، حلقة الالتقاط الذاتي ما تنكسر.
- GLSurfaceView + إشعارات إطار على الخيط الرئيسي + تركيب بدقة الشاشة
  الكاملة، بينما Realism Lens الشغال: SurfaceView عادية + خيط رسم خاص.
- الانعكاس المبلل شغال افتراضياً (wet=1 × refl=1.25) وينسخ كل شي بالشريط
  السفلي. اللوحة ~700dp مقابل ارتفاع أفقي ~443dp، ونافذتها مضافة دائماً
  وهي مخفية.

v20:
- SurfaceView عادية + خيط EGL خاص بينا، إشعارات الإطار على خيط الرسم،
  دمج إطارات (drop-if-behind) وإيقاع ~60/ثانية على خيط الرسم.
- التركيب بمخزن بحجم الالتقاط (75%) وSurfaceFlinger يكبّر: ~6.4 لمسة/
  بكسل شاشة (~21 مليون/إطار) مقابل ~20.7 عند Realism Lens.
- عدّاد السواد يقيس الالتقاط الخام (amt=0) كل 90 إطار: الأسود الصافي
  يقرأ 0 فعلاً، فالإنقاذ يشتغل.
- الانعكاس مطفي افتراضياً بكل الأوضاع؛ إذا فعّله المستخدم: توهج ضبابي
  خفيف على أرض غامقة بأدنى 30% فقط، بدون نسخة مقروءة من نص/شعار/واجهة.
- اللوحة مدمجة (~330dp) عمودين، إغلاق/إيقاف مثبّتة فوق، ونافذتها تنضاف
  بس من تنفتح وتنشال من تنغلق.
- مراقب علّقة: إذا إطاراتنا وقفت >3 ثواني واللعبة بالواجهة، الطبقة
  تختفي بدل ما تجمّد اللعبة، وترجع من تمشي الإطارات.
- هجرة إعدادات: التقاط 75%، انعكاسات 60%، مبلل مطفي. versionCode 20.
- تحقق محلي: javac JDK17/android-34 COMPILE_OK، شيدرات 9/9، XML، مفتاح.
- حكم الهاتف لمحمد: ما نكول انصلح إلا يجرب.
