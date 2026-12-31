# Priyam Ultra — 100% On-Device Jarvis (College Project, Part 1)

**Headline: 100% on-device brain, no cloud, no API key, no credits.**
Internet sirf do cheezon ke liye: (1) ek baar AI model phone storage me download,
(2) tumhare bole hue web tasks (search, YouTube, Maps). Data phone se bahar nahi jaata.

Redmi Note 14 Pro (HyperOS) ke liye banaya gaya. Koi security bypass nahi —
sab official Android permissions hain jo user khud allow karta hai.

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
  Part 1 me rule-based replies; Part 2 me on-device model tumhare style me likhega.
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

## Honest limits (Part 1)
- **Model inference engine (llama.cpp JNI) Part 2 me judega.** Part 1 me model
  download/import/storage ready hai; chat/planning ke liye app sach bolta hai ki
  engine Part 2 me aayega — fake AI reply nahi deta. Phone tasks local engine se
  abhi bhi poori tarah chalte hain.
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
- **Part 2**: llama.cpp JNI inference (downloaded model se chat, planning,
  style auto-reply), Porcupine offline wake word, advanced video edit
  (effects/captions), on-device image enhance models.
- **Part 3**: face-preserving on-device image edit research, report/PPT/viva
  (college, branch, guide, submission date chahiye).

## Build
GitHub Actions workflow (`.github/workflows/apk.yml`) push par debug APK banata hai.
Local build: Android Studio me folder kholo, Gradle sync, Run.
