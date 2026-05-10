const functions = require("firebase-functions/v2/https");
const fs = require("fs");
const path = require("path");

const unsafeZonesPath = path.join(__dirname, "data", "unsafe_zones.json");
const unsafeZonesData = JSON.parse(fs.readFileSync(unsafeZonesPath, "utf8"));

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET,POST,OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type"
};

exports.api = functions.onRequest(async (req, res) => {
  Object.entries(CORS_HEADERS).forEach(([k, v]) => res.setHeader(k, v));
  if (req.method === "OPTIONS") {
    res.status(204).send("");
    return;
  }

  const routePath = req.path || req.url || "";
  if (routePath.includes("/api/safe-route")) {
    await handleSafeRoute(req, res);
    return;
  }

  res.status(404).json({ error: "Not found" });
});

async function handleSafeRoute(req, res) {
  try {
    const payload = req.method === "POST" ? req.body : req.query;
    const fromLat = asNum(payload.fromLat);
    const fromLng = asNum(payload.fromLng);
    const destinationText = (payload.destination || payload.to || "").toString().trim();

    if (fromLat === null || fromLng === null || !destinationText) {
      res.status(400).json({
        error: "Missing required params: fromLat, fromLng, destination"
      });
      return;
    }

    const destination = await geocodeDestination(destinationText);
    if (!destination) {
      res.status(404).json({ error: "Destination not found" });
      return;
    }

    const osrmRoutes = await fetchOsrmRoutes(fromLat, fromLng, destination.lat, destination.lng);
    if (!osrmRoutes.length) {
      res.status(502).json({ error: "No routes returned by OSRM" });
      return;
    }

    const scored = [];
    for (let i = 0; i < osrmRoutes.length; i += 1) {
      const route = osrmRoutes[i];
      const scoreResult = await scoreRoute(route, i + 1);
      scored.push(scoreResult);
    }

    scored.sort((a, b) => b.safetyScore - a.safetyScore);
    const recommendedRouteId = scored[0]?.routeId || null;

    res.status(200).json({
      city: "Bengaluru, Karnataka",
      origin: { lat: fromLat, lng: fromLng },
      destination,
      recommendedRouteId,
      routes: scored
    });
  } catch (err) {
    console.error("safe-route error", err);
    res.status(500).json({
      error: "Failed to compute safe route",
      details: err?.message || String(err)
    });
  }
}

async function geocodeDestination(destinationText) {
  const q = `${destinationText}, Bengaluru, Karnataka, India`;
  const url = `https://nominatim.openstreetmap.org/search?format=json&limit=1&q=${encodeURIComponent(q)}`;
  const response = await fetch(url, {
    headers: {
      "User-Agent": "SHE-SafeRoute/1.0 (Firebase Functions)"
    }
  });
  const data = await response.json();
  if (!Array.isArray(data) || data.length === 0) {
    return null;
  }
  return {
    name: data[0].display_name,
    lat: Number(data[0].lat),
    lng: Number(data[0].lon)
  };
}

async function fetchOsrmRoutes(fromLat, fromLng, toLat, toLng) {
  const coordinates = `${fromLng},${fromLat};${toLng},${toLat}`;
  const query = "overview=full&geometries=geojson&alternatives=true&steps=true";
  const url = `https://router.project-osrm.org/route/v1/driving/${coordinates}?${query}`;
  const response = await fetch(url);
  const data = await response.json();
  if (data.code !== "Ok" || !Array.isArray(data.routes)) {
    return [];
  }
  return data.routes.slice(0, 3);
}

async function scoreRoute(route, idx) {
  const coords = route?.geometry?.coordinates || [];
  const sampled = sampleCoordinates(coords, 12);
  const crowdLighting = await fetchCrowdLightingSignals(sampled);
  const unsafePenalty = computeUnsafeZonePenalty(sampled);
  const unnamedRatio = computeUnnamedRatio(route);
  const avgSpeedMps = route.duration > 0 ? route.distance / route.duration : 0;

  // Phase-1 weighted scoring priorities:
  // 1) avoid isolated roads  2) prefer crowded/main roads
  // 3) prefer well-lit roads 4) avoid unsafe zones
  const isolationPenalty = clamp01(1 - crowdLighting.poiDensityNorm) * 0.4 + unnamedRatio * 0.6;
  const crowdReward = clamp01(crowdLighting.poiDensityNorm);
  const lightReward = clamp01(crowdLighting.lightingDensityNorm);
  const speedMainRoadReward = clamp01(avgSpeedMps / 16); // ~58 kmph normalization
  const unsafeZonePenalty = clamp01(unsafePenalty);

  const scoreRaw =
    (1 - isolationPenalty) * 0.35 +
    ((crowdReward * 0.65) + (speedMainRoadReward * 0.35)) * 0.30 +
    lightReward * 0.20 +
    (1 - unsafeZonePenalty) * 0.15;

  const safetyScore = Math.round(clamp01(scoreRaw) * 100);

  return {
    routeId: `route_${idx}`,
    safetyScore,
    etaMinutes: Math.round(route.duration / 60),
    distanceKm: round(route.distance / 1000, 2),
    riskFlags: buildRiskFlags({
      unnamedRatio,
      unsafeZonePenalty,
      poiDensityNorm: crowdLighting.poiDensityNorm,
      lightingDensityNorm: crowdLighting.lightingDensityNorm
    }),
    geometry: route.geometry,
    diagnostics: {
      unnamedRatio: round(unnamedRatio, 3),
      unsafeZonePenalty: round(unsafeZonePenalty, 3),
      poiDensityNorm: round(crowdLighting.poiDensityNorm, 3),
      lightingDensityNorm: round(crowdLighting.lightingDensityNorm, 3),
      avgSpeedMps: round(avgSpeedMps, 2)
    }
  };
}

function buildRiskFlags(metrics) {
  const flags = [];
  if (metrics.unsafeZonePenalty > 0.25) flags.push("unsafe_zone_exposure");
  if (metrics.unnamedRatio > 0.4) flags.push("possibly_isolated_segments");
  if (metrics.poiDensityNorm < 0.2) flags.push("low_crowd_activity");
  if (metrics.lightingDensityNorm < 0.15) flags.push("low_street_lighting");
  return flags;
}

function computeUnnamedRatio(route) {
  const steps = (route.legs || []).flatMap((leg) => leg.steps || []);
  if (steps.length === 0) return 0.5;
  const unnamed = steps.filter((s) => !s.name || s.name.trim().length === 0).length;
  return unnamed / steps.length;
}

async function fetchCrowdLightingSignals(sampledCoords) {
  if (!sampledCoords.length) {
    return { poiDensityNorm: 0, lightingDensityNorm: 0 };
  }
  const aroundBlocks = sampledCoords.map(([lng, lat]) => {
    return `
      node(around:250,${lat},${lng})[amenity];
      node(around:250,${lat},${lng})[shop];
      node(around:250,${lat},${lng})[public_transport];
      node(around:250,${lat},${lng})[highway=street_lamp];
    `;
  }).join("\n");
  const query = `[out:json][timeout:20];(${aroundBlocks});out body;`;

  try {
    const resp = await fetch("https://overpass-api.de/api/interpreter", {
      method: "POST",
      headers: {
        "Content-Type": "application/x-www-form-urlencoded",
        "User-Agent": "SHE-SafeRoute/1.0 (Firebase Functions)"
      },
      body: `data=${encodeURIComponent(query)}`
    });
    const data = await resp.json();
    const elements = data?.elements || [];
    const lamps = elements.filter((e) => e.tags?.highway === "street_lamp").length;
    const poi = elements.filter((e) =>
      e.tags?.amenity || e.tags?.shop || e.tags?.public_transport
    ).length;

    // Normalize around expected range for sampled points.
    const poiDensityNorm = clamp01(poi / (sampledCoords.length * 8));
    const lightingDensityNorm = clamp01(lamps / (sampledCoords.length * 5));
    return { poiDensityNorm, lightingDensityNorm };
  } catch (err) {
    console.warn("Overpass fetch failed, using neutral scores:", err?.message || err);
    return { poiDensityNorm: 0.35, lightingDensityNorm: 0.35 };
  }
}

function computeUnsafeZonePenalty(sampledCoords) {
  const zones = unsafeZonesData.zones || [];
  if (!sampledCoords.length || !zones.length) return 0;
  let penalty = 0;
  for (const [lng, lat] of sampledCoords) {
    for (const zone of zones) {
      if (zone.type === "circle" && zone.center && zone.radius_m) {
        const d = haversineMeters(lat, lng, zone.center.lat, zone.center.lng);
        if (d <= zone.radius_m) penalty += zone.severity || 0.5;
      } else if (zone.type === "polygon" && Array.isArray(zone.points)) {
        if (pointInPolygon({ lat, lng }, zone.points)) penalty += zone.severity || 0.5;
      }
    }
  }
  return clamp01(penalty / Math.max(1, sampledCoords.length));
}

function sampleCoordinates(coords, maxSamples) {
  if (!Array.isArray(coords) || coords.length === 0) return [];
  if (coords.length <= maxSamples) return coords;
  const sampled = [];
  for (let i = 0; i < maxSamples; i += 1) {
    const idx = Math.round((i * (coords.length - 1)) / (maxSamples - 1));
    sampled.push(coords[idx]);
  }
  return sampled;
}

function pointInPolygon(point, polygon) {
  let inside = false;
  for (let i = 0, j = polygon.length - 1; i < polygon.length; j = i++) {
    const xi = polygon[i].lng;
    const yi = polygon[i].lat;
    const xj = polygon[j].lng;
    const yj = polygon[j].lat;
    const intersect = ((yi > point.lat) !== (yj > point.lat)) &&
      (point.lng < ((xj - xi) * (point.lat - yi)) / ((yj - yi) || 1e-9) + xi);
    if (intersect) inside = !inside;
  }
  return inside;
}

function haversineMeters(lat1, lon1, lat2, lon2) {
  const R = 6371000;
  const toRad = (v) => (v * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const a = Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) *
    Math.sin(dLon / 2) ** 2;
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return R * c;
}

function asNum(value) {
  const n = Number(value);
  return Number.isFinite(n) ? n : null;
}

function clamp01(v) {
  return Math.max(0, Math.min(1, v));
}

function round(v, d) {
  const p = 10 ** d;
  return Math.round(v * p) / p;
}
