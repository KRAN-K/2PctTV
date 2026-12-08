import http from "node:http";
import { URL } from "node:url";

const PORT = Number(process.env.PORT || 8080);
const API_KEY = process.env.API_FOOTBALL_KEY || "";
const API_BASE = "https://v3.football.api-sports.io";
const MAX_BODY_BYTES = 64 * 1024;
const CACHE_TTL_MS = 30_000;
const cache = new Map();
const inbound = new Map();
const inFlight = new Map();
const MAX_CACHE_ENTRIES = 2_000;
const MAX_TRACKED_CLIENTS = 1_000;

const json = (res, status, payload, headers = {}) => {
  const body = JSON.stringify(payload);
  res.writeHead(status, {
    "content-type": "application/json; charset=utf-8",
    "cache-control": "no-store",
    "x-content-type-options": "nosniff",
    ...headers
  });
  res.end(body);
};

function allowRequest(ip) {
  const now = Date.now();
  const current = inbound.get(ip);
  if (!current || now - current.startedAt >= 60_000) {
    if (inbound.size >= MAX_TRACKED_CLIENTS) {
      for (const [clientIp, entry] of inbound) {
        if (now - entry.startedAt >= 60_000) inbound.delete(clientIp);
      }
      if (inbound.size >= MAX_TRACKED_CLIENTS) inbound.delete(inbound.keys().next().value);
    }
    inbound.set(ip, { startedAt: now, count: 1 });
    return true;
  }
  current.count += 1;
  return current.count <= 60;
}

function validDate(value) {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value || "")) return false;
  const date = new Date(value + "T00:00:00Z");
  return !Number.isNaN(date.valueOf()) && date.toISOString().slice(0, 10) === value;
}

function validId(value) {
  return /^\d{1,12}$/.test(value || "");
}

async function providerGet(path, params) {
  const url = new URL(API_BASE + path);
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && String(value).length) {
      url.searchParams.set(key, String(value));
    }
  }
  const cacheKey = url.toString();
  const cached = cache.get(cacheKey);
  if (cached && cached.expiresAt > Date.now()) return { data: cached.data, cached: true };

  // Coalesce identical concurrent requests to reduce Pi CPU and upstream API quota.
  const existing = inFlight.get(cacheKey);
  if (existing) return { data: await existing, cached: true };

  const pending = (async () => {
    const response = await fetch(url, {
      headers: { "x-apisports-key": API_KEY, "accept": "application/json" },
      signal: AbortSignal.timeout(8_000),
      redirect: "error"
    });
    if (!response.ok) {
      const error = new Error("Sports provider request failed");
      error.status = response.status === 429 ? 429 : 502;
      throw error;
    }
    const text = await response.text();
    if (text.length > MAX_BODY_BYTES) {
      const error = new Error("Sports provider response exceeded the size limit");
      error.status = 502;
      throw error;
    }
    let payload;
    try { payload = JSON.parse(text); } catch {
      const error = new Error("Sports provider returned invalid JSON");
      error.status = 502;
      throw error;
    }
    if (payload.errors && Object.keys(payload.errors).length) {
      const error = new Error("Sports provider rejected the request");
      error.status = 502;
      throw error;
    }
    return payload;
  })();

  inFlight.set(cacheKey, pending);
  try {
    const payload = await pending;
    if (cache.size >= MAX_CACHE_ENTRIES) {
      const now = Date.now();
      for (const [key, entry] of cache) {
        if (entry.expiresAt <= now) cache.delete(key);
      }
      if (cache.size >= MAX_CACHE_ENTRIES) cache.delete(cache.keys().next().value);
    }
    cache.set(cacheKey, { data: payload, expiresAt: Date.now() + CACHE_TTL_MS });
    return { data: payload, cached: false };
  } finally {
    if (inFlight.get(cacheKey) === pending) inFlight.delete(cacheKey);
  }
}

const routes = [
  {
    test: (p, q) => p === "/v1/football/fixtures" && validDate(q.get("date")),
    run: q => providerGet("/fixtures", { date: q.get("date"), league: q.get("league"), season: q.get("season"), team: q.get("team"), timezone: q.get("timezone") })
  },
  {
    test: (p, q) => p === "/v1/football/live",
    run: q => providerGet("/fixtures", { live: q.get("league") || "all", timezone: q.get("timezone") })
  },
  {
    test: (p, q) => p === "/v1/football/leagues",
    run: q => providerGet("/leagues", { country: q.get("country"), season: q.get("season"), name: q.get("name"), id: q.get("id") })
  },
  {
    test: (p, q) => p === "/v1/football/teams" && validId(q.get("id")),
    run: q => providerGet("/teams", { id: q.get("id") })
  },
  {
    test: (p, q) => p === "/v1/football/teams/search" && (q.get("name") || "").trim().length >= 2,
    run: q => providerGet("/teams", { search: q.get("name").trim().slice(0, 80), league: q.get("league"), season: q.get("season") })
  },
  {
    test: (p, q) => p === "/v1/football/standings" && validId(q.get("league")) && /^\d{4}$/.test(q.get("season") || ""),
    run: q => providerGet("/standings", { league: q.get("league"), season: q.get("season") })
  },
  {
    test: (p, q) => p === "/v1/football/players" && validId(q.get("id")) && /^\d{4}$/.test(q.get("season") || ""),
    run: q => providerGet("/players", { id: q.get("id"), season: q.get("season") })
  },
  {
    test: (p, q) => p === "/v1/football/fixtures/details" && validId(q.get("id")),
    run: q => providerGet("/fixtures", { id: q.get("id") })
  }
];

const server = http.createServer(async (req, res) => {
  if (req.method !== "GET" && req.method !== "HEAD") {
    return json(res, 405, { error: "method_not_allowed" }, { allow: "GET, HEAD" });
  }
  const url = new URL(req.url || "/", "http://localhost");
  if (url.pathname === "/health") {
    return json(res, 200, { ok: true, service: "2pct-sports-api", providerConfigured: Boolean(API_KEY) });
  }
  const ip = req.socket.remoteAddress || "unknown";
  if (!allowRequest(ip)) return json(res, 429, { error: "rate_limited", retryAfterSeconds: 60 });
  if (!url.pathname.startsWith("/v1/")) return json(res, 404, { error: "not_found" });
  if (!API_KEY) return json(res, 503, { error: "provider_not_configured", message: "Sports provider credentials are not configured on the server." });

  const route = routes.find(candidate => candidate.test(url.pathname, url.searchParams));
  if (!route) return json(res, 400, { error: "invalid_request", message: "Unknown endpoint or invalid query parameters." });

  try {
    const result = await route.run(url.searchParams);
    return json(res, 200, {
      provider: "api-football",
      cached: result.cached,
      data: result.data.response,
      paging: result.data.paging,
      results: result.data.results,
      quota: result.data.errors?.requests || null
    }, { "cache-control": "public, max-age=15" });
  } catch (error) {
    const status = Number.isInteger(error.status) ? error.status : 502;
    return json(res, status, { error: status === 429 ? "provider_rate_limited" : "provider_unavailable", message: error.message || "Sports provider unavailable." });
  }
});

server.keepAliveTimeout = 5_000;
server.headersTimeout = 6_000;
server.requestTimeout = 10_000;
server.maxConnections = 128;

server.listen(PORT, "0.0.0.0", () => {
  console.log(`2%TV Sports API listening on ${PORT}`);
});
