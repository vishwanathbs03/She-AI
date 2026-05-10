# Safe Route Engine (Production Scaffold)

This file defines the backend contract to move from beta Google Maps routing to true AI-safe routing based on city intelligence.

## Goal

Rank route segments by safety using:

- street lighting
- CCTV density
- crowd activity
- traffic conditions
- incident/crime history
- time-of-day risk

## Suggested Backend

- Endpoint: `POST /api/safe-route`
- Input:
  - `origin` (lat, lng)
  - `destination` (lat, lng or place text)
  - `travelMode` (`driving`, `walking`, `two_wheeler`)
  - `timestamp`
- Output:
  - `routes[]` with `polyline`, `eta`, `distanceMeters`, `safetyScore`, `riskFlags`
  - `recommendedRouteId`

## Route Scoring Model

For each route segment:

`segmentRisk = w1*crime + w2*darkness + w3*lowCctv + w4*lowCrowd + w5*trafficRisk`

For route:

`routeSafetyScore = 100 - normalized(sum(segmentRisk))`

Example initial weights:

- `w1 = 0.35` crime
- `w2 = 0.20` darkness
- `w3 = 0.15` CCTV scarcity
- `w4 = 0.15` crowd scarcity
- `w5 = 0.15` traffic risk

## Data Connectors (to plug in later)

- Maps directions/roads API
- City open-data lighting map
- CCTV registry feed
- Live traffic API
- Incident/crime feed
- Optional telecom/crowd density estimate

## Distress/AI Alerts

Raise dashboard warning when:

- sudden stop after high speed
- repeated erratic heading changes
- prolonged low crowd + low light zone
- stationary at high-risk segment for threshold duration

## Firebase Storage Suggestion

Store evaluated route snapshots:

`safe_routes/{sessionId}/{routeId}`

Fields:

- `safetyScore`
- `eta`
- `distanceMeters`
- `riskFlags[]`
- `generatedAt`
- `segmentScores[]`

## Rollout Plan

1. Beta (already in app): destination-based safer-preference route open in Maps.
2. Backend v1: API returns scored alternatives.
3. Control room: visualize risk overlays on map.
4. Continuous learning: adjust weights using incident outcomes.
