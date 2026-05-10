# Local Safe Route Backend (No Blaze Required)

This setup replaces Firebase Functions with a local Express backend.

## 1) Install and run

From project root:

```bash
npm install
npm start
```

Server starts at:

- `http://localhost:3000`
- Health check: `http://localhost:3000/api/health`
- Safe route API: `http://localhost:3000/api/safe-route`

## 2) Endpoint

`POST /api/safe-route`

Body:

```json
{
  "fromLat": 12.9716,
  "fromLng": 77.5946,
  "destination": "MG Road Metro Station"
}
```

## 3) CORS

CORS is enabled in `server.js` with wildcard origin for development:

- `Access-Control-Allow-Origin: *`
- Methods: `GET, POST, OPTIONS`

## 4) unsafe_zones.json

The server reads:

- `functions/data/unsafe_zones.json`

You can replace this with your real Bengaluru risk-zone dataset.

## 5) Android integration

In `MainActivity.kt`:

- `SAFE_ROUTE_API_BASE` is currently set to `http://10.0.2.2:3000` (Android emulator -> host machine).

For physical device:

1. Find your laptop LAN IP (e.g. `192.168.1.20`)
2. Update `SAFE_ROUTE_API_BASE` to `http://192.168.1.20:3000`
3. Ensure phone and laptop are on same Wi-Fi.

## 6) safe-route.html integration

`safe-route.html` reads `apiBase` query parameter and calls:

`{apiBase}/api/safe-route`

Fallback default:

- `http://localhost:3000`

## 7) Free production deployment alternatives

- **Render (free web service)**
- **Railway (starter/free credits)**
- **Fly.io (free allowance)**
- **Deta Space**
- **Oracle Cloud Always Free VM** (self-host Express + PM2 + Nginx)

For production, set:

- a fixed HTTPS backend URL (e.g. `https://your-safe-route-api.onrender.com`)
- update Android `SAFE_ROUTE_API_BASE`
- pass same URL to `safe-route.html?apiBase=...`
