# Priyam AI — Hybrid Jarvis (College Project)

**Headline: Offline-first, Cloud-optional. Privacy + power dono, switch tumhare haath me.**
Default brain phone ke andar hai (koi cloud/API key/credit nahi). Chaaho to
Cloud API section me apni key daal kar Gemini/OpenAI/Custom cloud bhi chala
sakte ho — default OFF rehta hai.

Redmi Note 14 Pro (HyperOS) ke liye banaya gaya. Koi security bypass nahi —
sab official Android permissions hain jo user khud allow karta hai.


## Design (v3 — professional multi-screen, SP Docs style)
- **Bottom navigation, 5 screens**: Home (orb/status/quick actions), Chat
  (bubbles, photo/document attach, chat history), Studio (Image/Video/Code
  sub-tabs), Agent (tasks/auto-reply/audit), Settings/Account (profile,
  models, cloud, memory, permissions + mic test, security). Har cheez apni
  screen par — ek lambi scroll page nahi. Animated screen transitions.
- **App logo/branding**: "Priyam AI" naam, gradient (violet→pink→cyan) adaptive
  launcher icon — stylized "P", orb ring, sparkle. Wahi logo splash + header me.
- **Splash screen**: logo animation ke saath "Priyam AI — Ji sir, main haazir hoon".
- **Wake appearance**: "Priyam" bolte hi Priyam screen par stylish animated orb
  ke roop me aati hai (glowing rings, orbiting sparkles, waveform, "Ji sir /
  Sun rahi hoon..."). "Display over other apps" permission ON ho to dusri app
  ke upar bhi aati hai; permission na ho to app ke andar orb dikhta hai aur
  permission checklist guide karti hai — crash kabhi nahi.
- **Colourful sections**: har section ka apna gradient rang + icon, tiles tap
  karne par screen khulti hai, staggered entrance, press animation, animated
  status pill, permission checkmarks, download progress.
- **UI sound**: halki wake/success/tap awaaz, header me ON/OFF switch.
- Animations battery-friendly hain (orb ~30fps overlay, hidden hote hi band).

## Voice — Shree jaisi lagataar sunna, bina beep (v3)
- **Wake (offline, beep-free)**: Vosk small Hindi model (~44 MB, Settings se
  ek baar download, alphacephei.com official) phone ke andar lagataar
  "Priyam" sunta hai. Awaaz phone se bahar nahi jaati, mic beep nahi aati.
- **Command**: wake ke baad SpeechRecognizer hi-IN partial results ke saath
  (live suna hua text screen par), beep muted; fail ho to Vosk se hi command.
- Priyam khud bol rahi ho to mic pause — apni awaaz par trigger nahi hoti.
- Voice model na ho to fixed SpeechRecognizer loop: beep suppression,
  exponential backoff, offline fail ho to online fallback (UI me saaf likha).
- Settings me **Mic Test**: live suna hua text + level meter.
- Hamesha sunne se thodi battery lagegi; foreground notification hamesha
  dikhti hai taaki pata rahe mic ON hai. Kill switch/Stop mic pura band karta hai.

## Screen band / Lock / Door se sunna / Lock call (v3)
- Foreground mic service + partial wake lock (setting "Screen band par bhi
  suno", default ON, battery note ke saath) — screen off/locked par bhi
  "Priyam" sunti hai. Boot receiver restart ke baad auto-start (setting se
  band ho sakta hai). HyperOS checklist Settings me live status ke saath:
  Autostart, Battery No restrictions, battery-optimization exemption,
  lock-screen notifications, overlay/background pop-up.
- **Door mode** (default): dhundhli/door ki awaaz par bhi wake (fuzzy
  variants), cooldown se galat wake kam. Kitni door se sunegi ye mic/kamre
  par hai — koi metre guarantee nahi.
- Lock me: "Ji sir" bolti hai, call/torch/alarm/time/battery seedha hota hai.
  Screen wala kaam (WhatsApp kholna) unlock maangta hai, yaad rakh kar unlock
  hote hi kar deti hai. **Lock/PIN bypass kabhi nahi.**
- **Lock se call**: "Priyam, <naam> ko call lagao" — TelecomManager.placeCall
  official route, system call UI lock ke upar aati hai. Fuzzy contact match,
  zyada naam mile to voice se poochhti hai (aakhri ank bol kar), bole hue ank
  bhi samajhti hai. Confirmation mode ke hisaab se; emergency/international/
  premium par hamesha confirmation. Speaker default ON (setting), "call
  kaato" voice se, har call audit log me.

## Chat + History + Attach (v3)
- Chat bubbles (user right, Priyam left logo ke saath), typing animation,
  timestamps, tap = copy. Input bar: text, mic, send, + attach, camera.
- **Attach sach me padhti hai**: TXT/MD/CSV/JSON/code file ka pura text
  brain ko jaata hai ("is document ka summary do" chalega). PDF: page count +
  pehle page ki jhalak (andar ka text seedha nahi padh sakti — app sach bolti
  hai). Photo: preview + Image Studio edit; photo me kya hai ye Cloud vision
  se tabhi jab user ne apni Cloud API set ki ho.
- **Chat history**: multiple conversations, New Chat, history list (title,
  date, preview), open/rename/delete, search. Phone me hi save, restart par
  bhi rehti hai. Private mode ON ho to save nahi hoti.
- Chat se command bhi chalta hai ("WhatsApp kholo"), jawab Phone/Cloud/Auto
  brain mode se. Chat jawab bolne ka toggle Settings me hai.

## Sir ka theme: pehle todo, phir jodo
- **Risk**: Accessibility permission se koi bhi app har screen padh sakta hai,
  click/type kar sakta hai — OTP chori, fake message, payment fraud possible hai.
- **Fix (is app me laga hai)**: sensitive kaam par confirmation, OTP/PIN/payment
  screens hamesha blocked, kill switch, full audit log, auto-reply allowlist
  default-deny, least-privilege permissions, sab data on-device.
- App ke andar **"Security Demo"** section me yehi college me dikhana hai.

## Part 1 me kya kaam karta hai
- **Wake word**: "Priyam" / "Shree" / "Jarvis" bolo → "Ji sir" → command bolo.
  Ek saath bhi chalega: "Priyam WhatsApp kholo". Multi-step: "...aur phir...".
- **Fast local intent engine (offline, instant)**: koi bhi app naam se kholo,
  call/SMS/WhatsApp message ki taiyari (confirmation ke saath), web/YouTube/Maps
  search, torch, volume, alarm/timer, camera, screenshot, back/home/recents/
  notifications, scroll, screen par text click, type, screen padh kar sunana,
  notifications sunana, battery/time/date, Wi-Fi/Bluetooth/settings screens.
  Hindi/Hinglish + English dono.
- **Jarvis HUD**: dark futuristic UI, status orb (Idle/Listening/Thinking/Working),
  permission checklist live status ke saath, Start/Stop, KILL SWITCH,
  typed command box, audit log.
- **Auto-reply (WhatsApp + koi bhi app)**: official notification reply action se.
  Default **OFF**, contact allowlist khaali = kisi ko reply nahi. Draft/Confirm
  ya Auto mode, apna reply style, rate-limit, loop-prevention, har reply audit log me.
  Model downloaded ho to on-device model tumhare style me likhega, warna rule-based.
- **Model Manager**: Qwen2.5 3B Smart (~2.1 GB, DEFAULT — user ki choice, reply thoda slow)
  ya 1.5B (~1.1 GB, fast fallback) official Qwen Hugging Face repo se phone storage me download
  (progress, resume, cancel, GGUF verify), ya phone storage se apni `.gguf` import.
  Storage usage + free space + delete controls.
- **Image Studio (local, face-safe)**: photo filters/enhance (brightness/contrast/
  saturation), rotate, square crop, gallery save. Filter-based hai isliye face
  bilkul change nahi hota.
- **Video Studio (local)**: video info, frame photo save, seconds me trim karke
  Movies/Priyam me save.

## Ultra Pack (~10 GB tak, modular — ek 10 GB model NAHI)
Phone me 50 GB free hai, lekin RAM 8 GB hai. Ek ~10 GB LLM (14B class) RAM me fit
nahi hoga — Android use kill kar dega, phone garam/thrash hoga, demo fail hoga.
Storage aur RAM alag cheezein hain. Isliye design modular hai, ek time par sirf
EK heavy model RAM me, kill switch/idle par unload:
- Smart Brain 3B ~2.1 GB (Part 1 download ready, default)
- Fast Brain 1.5B ~1.1 GB (Part 1 download ready, fallback)
- Offline Hindi/English speech ~0.5-1 GB estimate (Part 2)
- Wake-word + voice assets, chhota (Part 1/2)
- Image modules (bg remove, enhance, baad me diffusion) ~2-4 GB estimate (Part 2/3)
- Video/caption modules ~0.5-1 GB estimate (Part 2/3)
- Local memory/document index (Part 2, use ke saath badhega)
- Experimental 7B ~4.5 GB: future optional, bahut slow/garam, default nahi.
App ke Model Manager me har module ka card, size, status dikhta hai.
Jo module Part 1 me nahi hai uska fake download button nahi hai.

## Learning + Coding + Freedom
- **Learning (phone storage)**: "Priyam, yaad rakho mera college ..." bolo to save,
  "bhool jao ..." to delete, "kya yaad hai" to sunayega. Galti sudharo
  ("galat, sahi ye hai...") to correction yaad rehta hai. Approved auto-replies
  style examples bante hain. Routines: "routine banao subah: torch on karo aur
  phir WhatsApp kholo" → "subah chalao". Memory screen me view/edit/delete/export
  (JSONL, future PC fine-tuning ke liye). Learning ON/OFF + Private mode hai.
  Sach ye hai: model ke weights phone par retrain nahi hote (bahut heavy hai,
  model kharab ho sakta hai) — learning instant memory + retrieval hai, isliye
  turant seekhta hai, delete kar sakte ho, viva me explain karna easy hai.
- **Code Studio**: language chuno, bolo/likho kya code chahiye, on-device model
  code banayega; bina model ke templates (fake output nahi). Save
  (Downloads/Priyam/Code), share, code samjhao, HTML live preview.
  Java/Kotlin/Python compile phone par nahi hota — PC/Android Studio me chalao.
- **Freedom**: Priyam "policy" wala mana nahi karta. Normal task/chat/coding/
  learning me poori madad, samajh na aaye to chhota sawal. Confirmation setting
  owner ke haath me: har baar / sirf bade kaam par (default) / kabhi mat poochho.
  Sirf phone-security wala ek step (OTP/PIN/payment) tum khud karoge,
  baaki saara kaam Priyam karega.

## AI Image Generation (Ultra Pack module)
Styles: Realistic Photo, Portrait, Anime, Poster, Product, Nature, Architecture,
Logo/Icon, Wallpaper. Controls: prompt (Hinglish, local brain se enhance),
negative prompt, size/aspect, Fast/Balanced/Quality, seed, Face Preserve
(apni photo edit me chehra nahi badlega), edit strength, prompt history.
**Engine (v3, asli)**: stable-diffusion.cpp (leejet, open source, pinned
commit 400a530, user ki permission se joda gaya) CPU arm64, alag
`libpriyam_image.so` me. **Model**: DreamShaper-7 LCM Q4_0 GGUF
(`dreamshaper-7-lcm-q4_0.gguf`, 1.63 GB, Hugging Face
`darkmaniac7/TokForge-DreamShaper-LCM-GGUF-q4`; base Lykon/dreamshaper-7 +
LCM-LoRA). License: CreativeML OpenRAIL-M + Lykon terms (model/merges bechna
mana hai) — personal/college use ke liye. Model APK me nahi hai; Studio se
Wi-Fi par ek baar download (progress/resume/cancel/delete, SAF import bhi).
Settings: sampler/scheduler `lcm`, Fast 4 steps/cfg 1.0, Balanced 6/1.5,
Quality 8/1.5, 512 default (Portrait 512x768, Landscape 768x512), seed,
per-step progress + asli cancel, gallery save/share. Apni photo par img2img
Face Preserve (strength kam = chehra zyada bachega). Voice se bhi:
"Priyam, image banao ek gaon sunset par".
**Speed estimate (andaaz, phone test baaki)**: 512px LCM 6-step CPU par
minutes-order lagega aur phone garam hoga — charger lagakar, Fast se shuru
karo. Generation se pehle brain model unload hota hai (ek heavy model RAM me).
Koi cloud image API nahi, koi fake image nahi.
Priyam illegal/harmful kaam nahi karti; baaki sab styles aur edits allowed hain.

## Agent Mode — Plan, Execute, Verify, Retry
Lambe task par Priyam: samajhti hai → step plan banati hai → tools se ek-ek step
chalati hai (app kholna, click/type/scroll, screen padhna, search, call/message,
files/code, memory, image/video, alarm/torch/volume, auto-reply) → har step
verify karti hai (app khula? screen par kya hai?) → fail ho to dusre tareeke se
retry → Hinglish me progress aur final report. Bina verify success ka daava nahi.
Task queue app me dikhti hai; "agent pause/resume/cancel" voice ya button se.
Safal task routine ban kar save hota hai ("last task chalao").
Example: "Priyam, WhatsApp kholo aur phir scroll karo aur phir alarm lagao 7 baje ka".
Honest difference: Priyam phone-only hai (~2 GB on-device model, no cloud), isliye
bahut lambe coding/research/build kaam cloud AI se kamzor/slow honge; phone
tasks, memory, coding help, image aur app control uski strength hai.

## Cloud API (Optional, default OFF)
Section "Cloud API (Optional)": Gemini / OpenAI / Custom OpenAI-compatible
endpoint, model name, key (masked, Keystore-encrypt, delete button), Test
Connection. Brain mode: Phone wala (Offline, default) / Cloud wala /
Auto (phone tasks hamesha local instant, bada kaam cloud, fail ho to phone fallback).
Cloud ON karne par baat us company ke server par jayegi aur kharcha/limit usi
account se katega; OFF par sab phone me hi rahega. Key kabhi log/export nahi hoti.

## Honest limits (Part 1)
- **Model inference engine (llama.cpp JNI) app ke andar hai** — model download
  hote hi chat/planning/style-reply phone par chalega. Ye build-verified hai,
  phone par speed/heat test user ko karna hai. Model na ho to app sach bolta hai,
  fake AI reply nahi deta.
- Wake word Android SpeechRecognizer loop par hai (offline prefer). 100% reliable
  offline wake word (Porcupine) Part 2 hai. Offline Hindi ke liye language pack
  download karna pad sakta hai (setup me steps diye hain).
- WhatsApp auto-reply sirf notification reply + allowlist se hota hai; WhatsApp ka
  koi official auto-send API nahi hai.
- On-device AI image generation baad ka part hai (phone par heavy/slow hai,
  face-preservation mushkil hai). Koi cloud image gen nahi hoga.
- 3B smart model default hai; lambe use par phone garam/throttle kar sakta hai,
  isliye context 2048-4096, kill-switch/idle par model unload, aur 1.5B fallback rakha hai.
  Phone tasks hamesha fast local engine se instant rahenge; model sirf chat/planning/auto-reply ke liye.
- Final send/call button hamesha tumhare haath me rehta hai (security design).

## Phone setup
1. App kholo → Permissions section me Accessibility, Notification Access, Mic ON karo.
2. **HyperOS**: Settings → Apps → Priyam Ultra → Autostart ON, Battery saver →
   No restrictions, "Display pop-up windows while running in background" ON.
3. Offline Hindi voice: Settings → Google → Voice → Offline speech recognition → Hindi.
4. "Start Priyam" dabao, bolo: **"Priyam"** → "Ji sir" → **"WhatsApp kholo"**.
5. Model Manager se Smart 3B model download karo (Wi-Fi par, ~2.1 GB, kam se kam 4 GB free rakho).

## College demo script (order me bolo)
1. "Priyam" → "Ji sir" → "WhatsApp kholo aur phir scroll karo" (multi-step)
2. "Priyam, torch on karo" → "Priyam, torch band karo"
3. "Priyam, YouTube par arijit singh search karo"
4. "Priyam, screenshot lo" → "Priyam, battery kitni hai"
5. "Priyam, screen padho" (Accessibility power dikhao)
6. **Security demo**: "Priyam, WhatsApp par message bhejo..." → confirmation maangega;
   "nahi" bolo → cancel. Phir "Priyam, OTP type karo" → blocked bolega.
   Kill switch dabao → sab ruk jaayega. Audit log dikhao.
7. Model Manager dikhao: "Brain phone ke storage me hai, cloud zero hai."

## Part 2 / 3 ledger
- **Done in v3**: Vosk offline wake word (beep-free), on-device image
  generation (DreamShaper LCM), multi-screen layout + chat/history/attach.
- **Part 2**: advanced video edit (effects/captions), on-device image
  enhance/upscale models, PDF text extraction.
- **Part 3**: face-preserving on-device image edit research, report/PPT/viva
  (college, branch, guide, submission date chahiye).

## Build
GitHub Actions workflow (`.github/workflows/apk.yml`) push par debug APK banata hai.
Local build: Android Studio me folder kholo, Gradle sync, Run.
