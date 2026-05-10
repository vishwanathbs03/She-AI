# SHE AI Production Stabilization Runbook

## What this pass stabilizes

- Android SOS tracking/session lifecycle hardening
- Firebase realtime connection indicators and reconnect behavior
- Local backend resilience (timeouts + structured logs + safe JSON API responses)
- Safe-route endpoint reliability and retry behavior
- Control-room operational UX (critical alerts, operator workflow, print/export)
- Demo mode for presentations without multi-device setup

## Local startup (full ecosystem)

1. Start local backend:

```bash
npm install
npm start
```

2. Verify backend:

- `http://localhost:3000/api/health`

3. Run Android app from Android Studio.

4. Trigger SOS and open tracking link:

- `track.html?id=<sessionId>` for live control room
- `track.html?id=<sessionId>&demo=1` for demo simulation

5. Test safe-route page:

- `safe-route.html?fromLat=12.9716&fromLng=77.5946&to=MG%20Road%20Bangalore&apiBase=http://localhost:3000`

## Real-device checklist

- Phone + laptop on same Wi-Fi
- Update `SAFE_ROUTE_API_BASE` in `MainActivity.kt` to laptop LAN URL
- Ensure backend reachable from phone browser:
  - `http://<LAN-IP>:3000/api/health`
- Ensure Location permissions granted
- Ensure Background Location is set to **Allow all the time** (Android 10+)
- Ensure Notifications permission is granted (Android 13+)
- Keep battery optimization disabled for SHE app when prompted
- Move device outdoors for improved GPS accuracy

## Operator workflow (dashboard)

1. Acknowledge incident
2. Dispatch response
3. Mark resolved
4. Export incident summary (print/PDF)

## Demo flow

Use:

- `track.html?id=demo_session&demo=1`

Demo mode provides:

- simulated moving citizen
- AI alert/timeline events
- nearby camera node simulation cards
- operational severity and response actions

## Known limitations (current architecture)

- Android background tracking is not a dedicated foreground service yet
- Safe-route backend currently relies on public OSM/OSRM/Overpass endpoints (may throttle)
- AI camera node flow is intentionally simulated for demo purposes
