# SafePath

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
  <img src="./output images/veryfi login.jpeg" alt="Phone / Email verification" width="200" />
  <img src="./output images/AI.jpeg" alt="AI personalized emergency pack" width="200" />
  <img src="./output images/AI constome fication in pro version.jpeg" alt="AI customization / pro personalization" width="200" />
</div>

Offline-first disaster response and evacuation Android app for **Sri Lanka**.  
Core survival tools work without mobile data. When online, SafePath adds verification, Family Circle, community chat, AI help, and cloud sync.

**Repo:** https://github.com/godragun/SafePath

---

## Status — what is built and working

| Area | Status | Notes |
|------|--------|--------|
| Auth (email / anonymous) | Working | Sign Up, Sign In, continue as guest |
| Phone + email OTP verification | Working | Unlocks Family Circle; needs Supabase + Twilio for SMS |
| Family Circle + I'm Safe | Working | Contacts + GPS broadcast; offline queue via WorkManager |
| Emergency pack checklists | Working | Tap to check; progress updates; Room persistence |
| AI pack personalization (Gemini) | Working | Online once → saved offline forever |
| Ask SafePath AI (Q&A) | Working | Gemini answers cached in Room for offline reuse |
| Survival library | Working | Fully offline guides from Room / assets |
| Home dashboard | Working | Status, alerts, Family Circle, AI entry, map CTA |
| Evacuation map | Working | OsmDroid offline map + GeoJSON hazards + Dijkstra route |
| Offline tile archives | Optional | Bundle `.mbtiles`/OsmDroid `.zip` under `assets/tiles/` — see [docs/OFFLINE_MAP.md](docs/OFFLINE_MAP.md) |
| Community online chat | Working | Supabase realtime when online |
| Mesh Notes (P2P) | Working | Nearby Connections + Room + cloud sync when back online |
| Report emergency alert | Working | Polished sheet with vector icons (no emojis) |
| Settings | Working | Dark mode and preferences |
| UI refresh | Working | Material 3, Manrope/Outfit fonts, new nav icons |

---

## What's included (feature map)

### Auth & verification
- Email/password Sign Up & Sign In  
- Anonymous continue  
- Check-email flow after signup (confirm link / OTP)  
- Phone SMS OTP **or** email OTP to verify account  
- Encrypted session storage  
- Family Circle gated on `users.verified`

### Family Circle
- Trusted contacts (free = 1, pro = 5)  
- **I'm Safe** with GPS (or last-known / fallback)  
- Offline: queue in Room → WorkManager flush when online  

### Emergency prep
- Disaster checklists with working checkboxes + critical progress  
- **Personalize with AI** (household size, kids, elderly, pets, medical needs)  
- **Ask SafePath AI** from Home — flood / landslide / pack / first-aid Q&A with offline cache  

### Maps & routing (dual-mode)

SafePath keeps **all** map + route visualization inside the app (no Google Maps /
Organic Maps / browser redirect for primary navigation).

| Mode | Basemap | Routing |
|------|---------|---------|
| **Online** | OpenStreetMap.de rasters (no API key) | OSRM road geometry |
| **Offline** | Bundled `srilanka_map.mbtiles` (Sri Lanka z6–12) | Hazard-aware Dijkstra on local road GeoJSON |
| **Auto** | Switches with network (Offline preference is sticky) | Same |

- Tap **● AUTO / ONLINE / OFFLINE** on the map top bar to cycle modes (demo-friendly).
- **Draw evacuation route** → red road-following polyline + distance / ETA panel.
- Attribution: tap the footer or see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
- Guide: [docs/OFFLINE_MAP.md](docs/OFFLINE_MAP.md)
- Rebuild offline tiles: `python tools/build_offline_tiles.py` (uses OSM.de, not Carto).

Optional: `OSRM_BASE_URL` in `local.properties` to point at a self-hosted OSRM.

### Survival
- Offline survival library and step-by-step guides  

### Community
- **Online Chat** — Supabase room when connected  
- **Mesh Notes** — short hazard / need / safe / info notes  
  - Always save to Room first  
  - Online → also sync to Supabase (`safepath_mesh`)  
  - Offline → Nearby Connections hop (max 5 hops, 48h TTL, UUID dedupe)  
  - WorkManager syncs when connectivity returns  

### Alerts
- FAB → **Report an emergency alert** (types, district, severity, description, GPS)  
- Home advisory / last-alert cards  
- Imminent alert flow  

### UI / polish
- Material 3 dark theme, softer surfaces  
- Manrope (body) + Outfit (headlines)  
- Refreshed bottom nav icons + red selected state  
- Report sheet uses professional vector icons (no emojis)  
- Smoother tab navigation (`launchSingleTop` + fade)  
- Hardware-accelerated UI; pulse animation pauses off-screen  

---



## Architecture

```
┌──────────────────────────────────────────────────────────────┐
│ UI: Home · Map · Pack · Survival · Community · Family · AI  │
└────────────────────────────┬─────────────────────────────────┘
                             │
┌────────────────────────────▼─────────────────────────────────┐
│ ViewModels + Repositories (Hilt)                             │
└──────┬───────────────────────────────┬───────────────────────┘
       │                               │
┌──────▼──────┐                 ┌──────▼──────┐
│ Room DB     │                 │ Supabase    │
│ WorkManager │                 │ Gemini API  │
│ Nearby P2P  │                 │ Realtime    │
└─────────────┘                 └─────────────┘
```

### Project layout (main packages)

```
app/src/main/java/com/hades/safepath/
├── auth/           # OTP, sessions, signup
├── family/         # Family Circle + I'm Safe
├── ai/             # Gemini pack + Q&A
├── mesh/           # Mesh notes repository
├── p2p/            # Nearby Connections manager
├── worker/         # Safe broadcast + mesh sync workers
├── ui/
│   ├── home/ verification/ family/ personalize/
│   ├── qa/         # Ask SafePath AI
│   ├── mesh/       # Mesh Notes UI
│   ├── chat/       # Community hub + chat
│   └── map/        # Evacuation map + report alert
└── di/             # Hilt modules
supabase/           # Migrations + PHONE_AUTH_SETUP.md
```

---

## How to run

### Prerequisites
- Android Studio, JDK 17+, device/emulator **API 26+**  
- Supabase project (+ migrations)  
- Optional: Twilio (SMS), Gemini API key (AI pack + Q&A)  
- Mesh Notes: two **physical** phones with Bluetooth / Nearby permissions (emulators usually cannot test P2P)

### Secrets (never commit real keys)

```bash
cp local.properties.example local.properties
```

```properties
sdk.dir=C\:\\Users\\YOUR_USER\\AppData\\Local\\Android\\Sdk
SUPABASE_URL=https://your-project.supabase.co
SUPABASE_ANON_KEY=your_supabase_anon_key
GEMINI_API_KEY=your_gemini_api_key
```

Or a root `.env` with the same keys (gitignored).

### Build

```bash
./gradlew :app:assembleDebug
```

---

## Environment variables

| Variable | Purpose |
|----------|---------|
| `SUPABASE_URL` | Supabase project URL |
| `SUPABASE_ANON_KEY` | Supabase anon/public key |
| `GEMINI_API_KEY` | Google Gemini for AI pack + Q&A |
| `sdk.dir` | Android SDK path (`local.properties` only) |

---

## Troubleshooting

- **Email rate limit on Sign Up:** Wait ~1 hour, or turn **Confirm email** OFF in Supabase → Authentication → Providers → Email for testing.  
- **Phone OTP fails:** Enable Phone provider + Twilio; see [supabase/PHONE_AUTH_SETUP.md](supabase/PHONE_AUTH_SETUP.md).  
- **AI Q&A / pack fails:** Set a valid `GEMINI_API_KEY`; answers/packs still fall back or use cache when offline.  
- **Report alert crashed (old builds):** Fixed — invalid vector path in disaster icons; update to latest.  
- **Map blank offline:** Bundle OsmDroid `.mbtiles` / `.zip` under `assets/tiles/` (see README there). Without archives, roads + hazard polygons still render offline.  
- **Mesh Notes no peers:** Use two real devices, grant Nearby/Bluetooth/location permissions, keep Bluetooth on.  

---

## License

See repository license file for details.
