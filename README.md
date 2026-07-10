# SafePath

SafePath is an offline-first disaster response and evacuation Android application. Designed for emergency situations where network connectivity is unavailable or unreliable, SafePath provides critical survival guidance, emergency pack checklists, offline routing to shelters, and online safety features when connectivity is available.

## Screenshots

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

## Features

### Core (offline-first)

| Feature | Description |
|--------|-------------|
| **Offline maps & routing** | OSMDroid-based evacuation maps with Dijkstra routing to the nearest shelters — works without mobile data. |
| **Disaster selection** | Choose emergency type (flood, landslide, tsunami, etc.) to tailor guidance and routing. |
| **Emergency pack checklist** | Pre-built offline checklists for essential supplies, with progress saved locally. |
| **Survival library** | Step-by-step offline survival guides stored in Room and bundled assets. |
| **Community chat** | Real-time chat when online (Supabase); degrades gracefully when offline. |
| **Alert reporting** | Report hazards on the map when connectivity is available. |
| **Settings & preferences** | User settings persisted locally. |

### Feature 1 — Phone & email OTP verification

Verify your account via **phone (SMS)** or **email** using Supabase Auth OTP to unlock online safety features.

- **Flow:** Verify screen → choose **Phone** or **Email** → receive 6-digit code → verify → success screen
- **Phone:** SMS via Twilio (configured in Supabase)
- **Email fallback:** If SMS fails, tap **"Verify with email instead"** or switch to the **Email** tab — no Twilio required
- **Gating:** Family Circle requires `users.verified = true` on the server (phone or email)
- **Offline behavior:** Fails closed — verification status is checked against Supabase when online; cached session is stored in encrypted preferences
- **Security:** Phone numbers normalized to E.164; emails validated; session tokens stored with `EncryptedSharedPreferences`

**Key files:** `auth/`, `ui/verification/`, `di/VerificationModule.kt`, `supabase/PHONE_AUTH_SETUP.md`

### Feature 2 — Family Circle + I'm Safe

Let verified users add trusted contacts and broadcast safety status to their circle.

- **Family Circle:** Add/remove trusted contacts (tier limits: free = 1 contact, pro = 5)
- **I'm Safe button:** One-tap broadcast with optional GPS coordinates from the home screen
- **Offline queue:** If offline, broadcasts are saved to Room and sent automatically via WorkManager when back online
- **Contact management:** Requires internet; viewing cached verification state works offline

**Key files:** `family/`, `ui/family/`, `worker/SafeBroadcastWorker.kt`, `util/NetworkMonitor.kt`

### Feature 3 — Gemini AI prep assistant

Generate a personalized emergency pack checklist and survival tips using Google Gemini (`gemini-2.5-flash`).

- **Entry point:** Emergency Pack screen → **✨ Personalize with AI (online)**
- **Input:** Household size, children, elderly, pets, medical conditions
- **One-time generation:** Results saved to Room — checklist and tips work offline forever after first run
- **Fallback:** If the API is unavailable, the app falls back to the default general emergency pack
- **Storage:** Checklist → `pack_items` (`disasterType = PERSONALIZED`); tips → `guidance_steps` (`severityLevel = TIPS`)

**Key files:** `ai/`, `ui/personalize/`, `di/GeminiModule.kt`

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

- **DI:** Dagger Hilt (`SingletonComponent`)
- **Local DB:** Room (`SafePathDatabase`) — shelters, guides, pack items, family contacts, pending broadcasts, user profile, personalized pack meta
- **Backend:** Supabase (auth, users, family contacts, safe broadcasts)
- **AI:** Retrofit + Gson → Google Generative Language API
- **Background:** WorkManager with Hilt for offline broadcast sync

## How it was made

SafePath was built as a native Android application using Kotlin and modern Android SDKs. The interface uses Material Design components for an intuitive experience under stress. Core functionality — maps, guides, and checklists — works without internet. OSMDroid powers offline map routing; Room provides local persistence. Supabase adds phone/email verification, family safety broadcasts, and chat when online. Gemini AI personalizes emergency packs on first use.

## Skills used

- **Mobile:** Android, Kotlin, XML layouts, Navigation Component
- **Architecture:** MVVM, Repository pattern, Hilt dependency injection
- **Database:** Room (SQLite), EncryptedSharedPreferences
- **Backend:** Supabase (Auth, PostgREST, RLS)
- **AI:** Google Gemini API via Retrofit
- **Background work:** WorkManager, Kotlin Coroutines & Flow
- **Mapping:** OSMDroid, offline tile rendering
- **Networking:** OkHttp, Retrofit, Gson

## Algorithms used

- **Dijkstra / A* routing:** Shortest path to the nearest emergency shelter on offline maps
- **Haversine distance:** Proximity calculations for shelters and safe zones
- **JSON parsing:** Gson for survival data, Gemini responses, and API payloads

## How it stores data

| Layer | What it stores |
|-------|----------------|
| **Room (`SafePathDatabase`)** | Shelters, survival steps, pack items, family contacts, pending I'm Safe broadcasts, user profile, personalized pack metadata |
| **EncryptedSharedPreferences** | Auth session tokens |
| **SharedPreferences** | Checklist progress, app settings |
| **APK assets** | Map tiles, seeded JSON data |
| **Supabase** | User accounts, phone/email verification, family contacts, safe broadcasts |

## How this helps Sri Lanka

Sri Lanka faces sudden disasters — monsoon floods, highland landslides, coastal tsunamis — often accompanied by power and network outages. SafePath works when cloud services and mobile networks fail: offline maps, guides, and checklists remain available. When connectivity returns, verified users can alert their family circle and personalize packs with AI. It bridges government emergency protocols and citizens on the ground when communication is severed.

## How to use

1. **Prepare:** Install the app; verify your phone or email when online to unlock Family Circle.
2. **Personalize (optional):** Open Emergency Pack → **Personalize with AI** while online.
3. **Emergency:** Select disaster type → use offline map to navigate to the nearest shelter.
4. **Survive:** Follow survival guides and your emergency pack checklist offline.
5. **Stay connected:** Tap **I'm Safe** on the home screen to notify your Family Circle (queues offline if needed).

## How to run

### Prerequisites

- Android Studio (latest stable)
- JDK 17+
- Android SDK (API 26+ target device/emulator)
- A Supabase project with migrations applied
- **Phone auth + Twilio SMS** and/or **Email auth** in Supabase (see [supabase/PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md))
- A Google Gemini API key (for AI personalization)

### 1. Clone and open

```bash
git clone https://github.com/godragun/SafePath.git
cd SafePath
```

Open the project in Android Studio and sync Gradle.

### 2. Configure secrets

Copy the example file and fill in your keys (never commit `local.properties`):

```bash
cp local.properties.example local.properties
```

```properties
sdk.dir=C\:\\Users\\YOUR_USER\\AppData\\Local\\Android\\Sdk
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_ANON_KEY=your_supabase_anon_key
GEMINI_API_KEY=your_gemini_api_key
```

Alternatively, place the same keys in a `.env` file at the project root.

### 3. Apply Supabase migrations

Run the SQL migrations in your Supabase project (SQL Editor or CLI):

```
supabase/migrations/20260709120000_add_phone_verification.sql
supabase/migrations/20260709130000_family_circle.sql
```

Or apply the combined schema in `schema.sql`.

Enable **Phone Auth** and/or **Email Auth** in Supabase Dashboard → Authentication → Providers.

**Phone OTP** requires Twilio (Account SID, Auth Token, Message Service SID). See [supabase/PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md).

**Email OTP** requires Email provider enabled and an email template that includes `{{ .Token }}` (6-digit code), not only a magic link URL.

### 4. Build and run

1. (Optional) Place OSMDroid tile archives in `app/src/main/assets/tiles/` for extended offline map coverage.
2. Connect a device or start an emulator (API 26+).
3. Click **Run** in Android Studio, or:

```bash
./gradlew :app:assembleDebug
```

## Project structure (new modules)

```
app/src/main/java/com/hades/safepath/
├── auth/              # Phone + email OTP verification
├── family/            # Family Circle + I'm Safe repositories
├── ai/                # Gemini prep assistant
├── worker/            # SafeBroadcastWorker (offline sync)
├── ui/
│   ├── verification/  # Phone/email + OTP screens
│   ├── family/        # Family Circle management
│   └── personalize/   # AI pack generation UI
├── di/                # Hilt modules (App, Supabase, Verification, Gemini, Location)
└── ...
supabase/migrations/   # Database migrations for Supabase
```

## Troubleshooting

### OTP / "Could not send verification code"

The app calls Supabase `POST /auth/v1/otp` for phone or email.

**Phone (SMS):**
1. Enable **Phone** under Supabase → Authentication → Providers
2. Add **Twilio** credentials (Account SID, Auth Token, Message Service SID)
3. On a Twilio trial, verify your test phone number in Twilio Console first

**Email (fallback):**
1. Enable **Email** under Supabase → Authentication → Providers
2. Edit email templates to send `{{ .Token }}` instead of only a magic link
3. In the app, use the **Email** tab or tap **"Verify with email instead"** after an SMS failure

Test with curl (see [supabase/PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md)). After enabling, rebuild the app.

## Recent updates

- Added **email OTP fallback** when SMS fails (Phone | Email toggle on verify screen)
- Added **Phone OTP verification** (Supabase) with encrypted session storage
- Added **Family Circle** with tier-based contact limits and **I'm Safe** broadcasts
- Added offline **broadcast queue** via WorkManager
- Added **Gemini AI** personalized emergency pack generation (one-time, offline after save)
- Improved OTP error messages and [phone auth setup guide](supabase/PHONE_AUTH_SETUP.md)
- Fixed Hilt `Gson` binding for AI module

## License

See repository license file for details.
