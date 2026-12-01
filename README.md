# Android-spy (Parental Control Monitoring Suite)

A local-first parental monitoring system with three parts:

- **Android app** (Kotlin): device-side foreground service for heartbeats, screenshots, live frames, and notification capture.
- **Backend API** (FastAPI + SQLite): device registry, command queue, screenshot storage, live stream relay, notifications.
- **Desktop dashboard** (PySide6): operator UI for device status, screenshot requests, live monitoring, and notification review.

> ⚠️ **Authorized-use only**
>
> Use this project only on devices you own/manage and where users are informed and legally authorized.

---

## Features

### Android app

- Foreground monitoring service with boot persistence
- Device heartbeat loop (`15s`) for online/offline tracking
- Lightweight domain heartbeat loop (`3 min`) for availability checks
- On-demand screenshot capture (MediaProjection)
- Live stream push over WebSocket + HTTP fallback
- Notification listener upload pipeline

### Backend (FastAPI)

- REST API with API-key auth (`Authorization: Bearer <API_KEY>`)
- Health endpoint (`GET /api/health`) without auth
- Device registration + heartbeat + command dispatch
- Screenshot request/upload/list/status flow
- Live monitoring endpoints (start/stop/status/latest/mjpeg/ws)
- Notification ingestion, listing, and clearing
- Embedded web dashboard at `/`

### Desktop dashboard (PySide6)

- Server online/offline indicator
- Device list with details and status
- Request screenshot and preview/save
- Start/stop live monitoring
- View and clear captured notifications
- Start/stop backend process from UI

---

## Architecture (high level)

```text
Desktop Dashboard / Web Dashboard
            │
            ▼
   FastAPI Backend (port 8080)
   ├─ SQLite (devices, commands, screenshots, notifications)
   └─ Screenshot files (./screenshots)
            ▲
            │ HTTPS / WSS (LAN or ngrok)
            │
      Android Monitoring App
```

---

## Repository layout

```text
android/                 Android app (Kotlin/Gradle)
backend/                 FastAPI backend
  ├─ routes/             API routers (devices/screenshots/live/notifications)
  ├─ main.py             App entrypoint
  ├─ config.py           Config loading (.env + env vars + config.json)
  └─ database.py         SQLite init + connection helpers
desktop/                 Desktop dashboard (PySide6)
docs/                    Setup/API/security/troubleshooting docs
screenshots/             Stored screenshot files
config.json              Runtime backend config (auto-created)
.env / .env.example      Environment configuration
API_CONTRACT.md          Endpoint contract summary
```

---

## Requirements

- **Python** 3.9+
- **Android Studio** + Android SDK
- **JDK 17+** for Android build
- Optional: **ngrok** (for internet-accessible tunnel)

---

## Quick start

### 1) Backend setup

Install backend dependencies:

```bash
pip install -r backend/requirements.txt
```

Create `.env` from example (or edit existing one):

```bash
cp .env.example .env
```

PowerShell equivalent:

```powershell
Copy-Item .env.example .env
```

Run backend:

```bash
python -m uvicorn backend.main:app --host 0.0.0.0 --port 8080 --reload
```

Open web dashboard:

```text
http://localhost:8080/
```

---

### 2) Desktop dashboard

Install desktop dependencies:

```bash
pip install -r desktop/requirements.txt
```

Run desktop app:

```bash
python desktop/main.py
```

---

### 3) Android app

1. Open `android/` in Android Studio.
2. Build/install debug app on a test device.
3. Grant required permissions:
   - Notification access (for notification capture)
   - MediaProjection prompt (for screen capture/live stream)
4. Ensure the app can reach backend URL (LAN IP or ngrok URL).

Build from CLI:

```bash
cd android
./gradlew :app:assembleDebug
```

Debug APK output:

```text
android/app/build/outputs/apk/debug/app-debug.apk
```

---

## Configuration

### Backend configuration precedence

`environment variables` / `.env` override `config.json`, which overrides defaults.

Key backend variables:

| Variable | Description | Default |
|---|---|---|
| `SERVER_HOST` | Host bind address | `0.0.0.0` |
| `SERVER_PORT` | Backend port | `8080` |
| `API_KEY` | Shared Bearer auth key | auto-generated if missing |
| `NGROK_URL` | Public base URL (optional) | empty |
| `SCREENSHOT_DIR` | Screenshot storage path | `./screenshots` |
| `HEARTBEAT_TIMEOUT_SECONDS` | Device offline timeout | `45` |

### Android build defaults

Android defaults are injected via `BuildConfig` using:

- `android/gradle.properties`
  - `APP_DEFAULT_SERVER_URL`
  - `APP_DEFAULT_API_KEY`

---

## API quick reference

All endpoints require auth except `GET /api/health`.

- `POST /api/devices/register`
- `POST /api/devices/{device_id}/heartbeat`
- `GET /api/devices`
- `POST /api/screenshots/request/{device_id}`
- `POST /api/screenshots/upload`
- `GET /api/screenshots`
- `GET /api/screenshots/{screenshot_id}/image`
- `GET /api/screenshots/status/{command_id}`
- `POST /api/live/start/{device_id}`
- `POST /api/live/stop/{device_id}`
- `GET /api/live/status/{device_id}`
- `GET /api/live/latest/{device_id}`
- `GET /api/live/mjpeg/{device_id}`
- `WS /api/live/ws/{device_id}`
- `WS /api/live/push/{device_id}`
- `POST /api/notifications`
- `POST /api/notifications/batch`
- `GET /api/notifications/{device_id}`
- `DELETE /api/notifications/{device_id}`

For request/response models, see: **`docs/api.md`** and **`API_CONTRACT.md`**.

---

## Useful developer commands

Backend health check:

```bash
curl http://localhost:8080/api/health
```

Android Kotlin compile check:

```bash
cd android
./gradlew :app:compileDebugKotlin
```

---

## Troubleshooting

- Device stays offline:
  - Verify backend URL/API key in app config.
  - Confirm phone and server can reach each other.
- ngrok URL changed:
  - Update URL where used (`.env`, app defaults/config).
- Live stream not starting:
  - Ensure MediaProjection permission is granted.
  - Keep app exempt from aggressive battery optimization.
- No notifications captured:
  - Verify notification listener permission is enabled.

More details: `docs/troubleshooting.md`

---

## Documentation

- `docs/setup.md` – full setup
- `docs/api.md` – API details with examples
- `docs/security.md` – security model and limits
- `docs/troubleshooting.md` – common fixes
- `API_CONTRACT.md` – compact endpoint contract

---

## Security notes

- Do **not** expose production keys in public repositories.
- Rotate API keys if they were ever committed publicly.
- Restrict backend exposure (firewall, allowlist, HTTPS tunnel).
