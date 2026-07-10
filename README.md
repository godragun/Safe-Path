# SafePath

SafePath is an offline-first disaster response and evacuation Android app for Sri Lanka. It works when mobile networks fail — offline maps, survival guides, and emergency checklists stay available. When online, it adds phone/email verification, Family Circle safety broadcasts, and Gemini AI pack personalization.

## What's included now

| Area | What you get |
|------|----------------|
| **Auth** | Email/password Sign Up & Sign In, anonymous continue, phone OTP + email OTP verification |
| **Family Circle** | Trusted contacts (tier limits), **I'm Safe** broadcasts with GPS, offline queue via WorkManager |
| **Emergency Pack** | Disaster-specific checklists with working checkboxes + progress; **Personalize with AI** (Gemini) |
| **Maps** | Offline OSMDroid evacuation map + Dijkstra routing to shelters |
| **Survival** | Offline survival library and step-by-step guides |
| **Community** | Chat when online (Supabase) |
| **Alerts** | Report hazards from the map; home advisory banner |
| **Settings** | Dark mode, notifications, preferences |

## Screenshots

### Core app

<div style="display: flex; flex-wrap: wrap; gap: 10px;">
  <img src="./output images/front page.png" alt="Front Page" width="200" />
  <img src="./output images/sighup.png" alt="Sign Up" width="200" />
  <img src="./output images/sign in page.png" alt="Sign In Page" width="200" />
  <img src="./output images/sealect emegncy.png" alt="Select Emergency" width="200" />
  <img src="./output images/map.png" alt="Offline Map & Routing" width="200" />
  <img src="./output images/emegency pack .png" alt="Emergency Pack" width="200" />
  <img src="./output images/survial guide 1.png" alt="Survival Guide 1" width="200" />
  <img src="./output images/survial guide 2.png" alt="Survival Guide 2" width="200" />
  <img src="./output images/survial list.png" alt="Survival List" width="200" />
  <img src="./output images/chat.png" alt="Chat" width="200" />
  <img src="./output images/settings.png" alt="Settings" width="200" />
</div>

### New features

<div style="display: flex; flex-wrap: wrap; gap: 10px;">
  <img src="./output images/veryfi login.jpeg" alt="Phone / Email verification" width="200" />
  <img src="./output images/AI.jpeg" alt="AI personalized emergency pack" width="200" />
  <img src="./output images/AI constome fication in pro version.jpeg" alt="AI customization / pro personalization" width="200" />
</div>

- **Verify login** — phone SMS or email OTP to unlock Family Circle  
- **AI pack** — Gemini generates a household-specific checklist and tips  
- **AI customization** — personalize by household size, kids, elderly, pets, medical needs  

## Features

### Core (offline-first)

| Feature | Description |
|--------|-------------|
| **Offline maps & routing** | OSMDroid evacuation maps with Dijkstra routing to the nearest shelters — works without mobile data. |
| **Disaster selection** | Choose emergency type (flood, landslide, tsunami, etc.) to tailor guidance and routing. |
| **Emergency pack checklist** | Pre-built offline checklists; tap items to check them off; critical progress updates live. |
| **Survival library** | Step-by-step offline survival guides stored in Room and bundled assets. |
| **Community chat** | Real-time chat when online (Supabase); degrades gracefully when offline. |
| **Alert reporting** | Report hazards on the map when connectivity is available. |
| **Settings & preferences** | Dark mode and user settings persisted locally. |

### Feature 1 — Phone & email OTP verification

Verify your account via **phone (SMS)** or **email** using Supabase Auth to unlock online safety features.

- **Flow:** Verify screen → **Phone** or **Email** → 6-digit code → success  
- **Phone:** SMS via Twilio (configured in Supabase)  
- **Email fallback:** If SMS fails, use **Email** tab or **"Verify with email instead"**  
- **Sign Up:** Creates account → check-email screen (confirm link and/or code) → continue  
- **Gating:** Family Circle needs `users.verified = true`  
- **Security:** E.164 phones, validated emails, `EncryptedSharedPreferences` for sessions  

**Docs:** [supabase/PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md)

### Feature 2 — Family Circle + I'm Safe

- Add/remove trusted contacts (free = 1, pro = 5)  
- **I'm Safe** from Home with optional GPS  
- Offline: broadcasts queue in Room and flush via WorkManager when back online  

### Feature 3 — Gemini AI prep assistant

- Emergency Pack → **✨ Personalize with AI (online)**  
- Inputs: household size, children, elderly, pets, medical conditions  
- One-time generation → saved to Room → works offline forever after  
- Fallback to default pack if the API fails  

## Architecture

```
┌─────────────────────────────────────────────────────────────┐
│                        UI (Fragments)                      │
│  Home · Map · Pack · Survival · Family · Verification · AI │
└──────────────────────────┬──────────────────────────────────┘
                           │
┌──────────────────────────▼──────────────────────────────────┐
│              ViewModels + Repositories (Hilt DI)            │
└──────┬───────────────────────────────┬──────────────────────┘
       │                               │
┌──────▼──────┐                 ┌──────▼──────┐
│ Room (local)│                 │  Supabase   │
│ SafePath DB │                 │  + Gemini   │
│ WorkManager │                 │    API      │
└─────────────┘                 └─────────────┘
```

## How to run

### Prerequisites

- Android Studio, JDK 17+, device/emulator API 26+  
- Supabase project + migrations  
- Optional: Twilio (phone SMS), Gemini API key (AI pack)  

### Configure secrets (never commit real keys)

```bash
cp local.properties.example local.properties
```

```properties
sdk.dir=C\:\\Users\\YOUR_USER\\AppData\\Local\\Android\\Sdk
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_ANON_KEY=your_supabase_anon_key
GEMINI_API_KEY=your_gemini_api_key
```

Or use a root `.env` with the same keys (gitignored).

### Build

```bash
./gradlew :app:assembleDebug
```

## Project structure

```
app/src/main/java/com/hades/safepath/
├── auth/              # Phone + email OTP / signup session
├── family/            # Family Circle + I'm Safe
├── ai/                # Gemini prep assistant
├── worker/            # Offline broadcast sync
├── ui/
│   ├── verification/  # Phone/email OTP screens
│   ├── family/        # Family Circle UI
│   └── personalize/   # AI pack UI
└── di/                # Hilt modules
supabase/              # Migrations + phone/email setup guide
```

## Environment variables required

| Variable | Purpose |
|----------|---------|
| `SUPABASE_URL` | Your Supabase project URL |
| `SUPABASE_ANON_KEY` | Supabase anon/public key |
| `GEMINI_API_KEY` | Google Gemini API key for AI packs |
| `sdk.dir` | Local Android SDK path (`local.properties` only) |

## Troubleshooting

- **Email rate limit on Sign Up:** Wait ~1 hour, or turn **Confirm email** OFF under Supabase → Authentication → Providers → Email for testing.  
- **Phone OTP fails:** Enable Phone provider + Twilio; see [PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md).  
- **Checklist not updating:** Rebuild after latest pack checkbox fix; tap the row or checkbox.  

## License

See repository license file for details.
