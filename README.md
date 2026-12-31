# Priyam — Android AI Assistant (Starter Project)

Redmi Note 14 Pro (Android 16, HyperOS) ke liye banaya gaya.

## Ye kya karta hai (abhi)
- **Ears**: "Priyam" bolte hi "Ji sir" bolta hai, phir agla jo bolo wo command ban jaata hai
- **Brain**: command ko steps (`TaskPlan`) me todta hai — abhi `GeminiBrain` diya hai, isi
  jagah aapka custom AI jud

ega
- **Hands**: `PriyamAccessibilityService` — koi bhi app khole, uske andar koi bhi
  text/button dhoond kar click kare, kisi field me type kare — ye app-specific nahi
  hai, isliye WhatsApp, Instagram, Settings, kuch bhi — sab me chalta hai
- **Mouth**: Text-to-Speech se bolta hai

## Android Studio me kholna
1. Android Studio khol kar "Open" se ye `Priyam` folder select karo
2. Gradle sync hone do (internet chahiye, pehli baar time lagega)
3. Phone ko USB se connect karo, Developer Options + USB Debugging ON karo
4. Run ▶ dabao

## Phone par setup (app khulne ke baad)
1. "Open Accessibility Settings" → Priyam ko ON karo
2. "Open Notification Access" → Priyam ko ON karo
3. **Xiaomi/HyperOS extra step** (warna background me service band ho jaayegi):
   - Settings → Apps → Priyam → Autostart → ON
   - Settings → Apps → Priyam → Battery saver → "No restrictions"
   - Settings → Apps → Priyam → "Display pop-up windows while running in background" → ON
4. "Start Priyam" dabao, mic permission allow karo

## Apna AI jodne ke liye (MAIN STEP)
`AIBrain.kt` me ek interface hai:

```kotlin
interface AIBrain {
    fun think(userCommand: String, callback: (TaskPlan?) -> Unit)
}
```

Aapka AI jo bhi ho, bas is interface ko implement karo — user ka command lo,
apna AI call karo, aur jawab ko `TaskPlan` (steps ki list) me convert karke
`callback` me do. Baaki poora system (voice, hands, executor) bina kisi
badlaav ke chalega. `PriyamVoiceService.kt` me ye line hai:

```kotlin
// brain = GeminiBrain(apiKey = "YOUR_GEMINI_API_KEY")
```

Isko apne brain se replace karo:
```kotlin
brain = MyCustomAIBrain()
```

## Abhi kya baaki hai (aage ke steps)
- [ ] Gemini API key lagao (free hai, ek baar AI Studio se milegi) ya apna AI jodo
- [ ] Wake-word ko offline/zyada reliable banane ke liye Porcupine library
- [ ] WhatsApp auto-reply: `PriyamNotificationListener.kt` me hook already hai,
      bas brain se jodo aur reply ko Hands se type+send karwao
- [ ] Image/video wala part — ye Accessibility se nahi, alag se AI image/video
      API (jaise Gemini image gen) se hoga — jab is base ka demo chal jaye
      tab ye jodenge

## Important
- Ye sab OFFICIAL Android permissions hain (Accessibility Service, Notification
  Listener) — same technology jo Tasker, Google Assistant jaisi apps use karti
  hain. Koi security bypass nahi hai, user khud har permission allow karta hai.
- WhatsApp ka koi official "send message automatically" API nahi hai — isliye
  Hands wahi karte hain jo ek insaan karta: screen par dikh raha "Send" button
  dhoond kar click. Isliye testing apne hi number se karo pehle.
