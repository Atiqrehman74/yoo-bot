# yoo.bot

**Your phone, now on voice.** yoo.bot is a voice AI assistant for Android: it chats with you, reads your WhatsApp messages out loud, lets you reply by voice, and handles daily phone tasks like alarms, calls, apps, maps, and flight or hotel searches.

A project by [io-bm.com](https://io-bm.com).

## What's in this repo

| Folder | What it is |
| --- | --- |
| `android/` | The Android app (Kotlin + Jetpack Compose). Login, voice chat, WhatsApp voice replies, phone actions. |
| `web/` | The yoo.bot website (static HTML/CSS/JS) and the AI backend (`web/api/chat.js`) on Vercel. |
| `brand/` | The 3D dot-sphere logo (`gen-logo.mjs` generates every logo file). |
| `firestore.rules` | Security rules for Firestore (website waitlist + user data). |

## How it works

```
You speak ──► Android speech-to-text ──► yoo.bot app
                                            │  (Firebase login token)
                                            ▼
                               Vercel /api/chat  ──► OpenRouter (AI model)
                                            │
                                            ▼
               reply text + optional action (alarm, call, open app, flights…)
                                            │
                   Android text-to-speech ◄─┘  + action opens the right app
```

WhatsApp: the app reads WhatsApp **notifications** (Notification access), reads the message aloud, listens to your reply, reads it back, and only sends after you say "send". It uses WhatsApp's own notification Reply button, so it sends from your account.

## Setup checklist

1. **Firebase** (console.firebase.google.com)
   - Authentication → Sign-in method → enable **Email/Password** (and Google for the website).
   - Add an **Android app** with package name `bot.yoo.app`. Copy its API key, App ID and Project ID into `android/yoo.properties` (or set them as GitHub secrets `FIREBASE_API_KEY`, `FIREBASE_APP_ID`, `FIREBASE_PROJECT_ID`).
   - Add a **Web app** and paste its config into `web/firebase-config.js`.
   - Firestore → create database → paste `firestore.rules` into Rules.
   - Authentication → Settings → Authorized domains → add your website domain.
2. **Vercel** project with root directory `web/`. Environment variables:
   - `OPENROUTER_API_KEY` = your OpenRouter key (never put it in the app)
   - `FIREBASE_PROJECT_ID` = your Firebase project id
   - `OPENROUTER_MODEL` (optional) = any OpenRouter model id, default `openrouter/auto`
3. Set `YOO_API_BASE` in `android/yoo.properties` to your website URL.

## Getting the APK

Every push to `main` builds the app with GitHub Actions. Download `yoo-bot.apk` from the **Releases → latest** page (or the workflow run's artifacts), open it on your Android phone and allow "install unknown apps".

First launch: sign in, allow the microphone, then Settings → **Notification access** → turn on yoo.bot to enable WhatsApp read-aloud.

## Always on, "hey yoo" and screen control

- **Always on** (Home pill or Settings): yoo.bot keeps listening in the background through a foreground
  service. Say **"terminate"** and it rests; say **"hey yoo"** to wake it. The wake word runs fully offline with
  [Vosk](https://alphacephei.com/vosk/) (`vosk-model-small-en-us-0.15`). The GitHub build downloads the model
  into `android/app/src/main/assets/model-en-us/`; for a local build, unzip the model there and add a `uuid` file.
- **Floating orb**: needs "Display over other apps". Tap = wake / rest / stop talking, long press = open yoo.bot, drag to move.
- **Screen control**: an Accessibility service (`YooAccessibility`). The chat brain returns a `screen_task`, then the app
  loops with `/api/agent`: it sends the visible screen as a numbered list, the AI picks one step (tap, type, scroll,
  back, open app...), the app does it, and repeats. It never types into password fields and asks before sending,
  paying, booking or deleting. On Android 13+ sideloaded apps may need "Allow restricted settings" in App info first.
- **Sir / Madam**: chosen at sign-up, on the Home screen, or in Settings; sent to the brain as `context.address`.

## Roadmap

- [x] Login (Firebase), voice chat, phone actions, WhatsApp voice reply
- [ ] "Hey Yoo" wake word
- [ ] Reply in your cloned voice (ElevenLabs)
- [ ] Real flight and hotel booking (Duffel) with confirmation
- [ ] AI screen-control agent for any app (Accessibility Service)
