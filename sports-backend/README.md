# 2%TV Sports API

A standalone cloud API for the 2%TV Sports feature. It is a separate deployable service and does not require a Raspberry Pi.

## Runtime

- Node.js 22
- Port: `PORT` (Railway supplies this; defaults to 8080 locally)
- Provider credential: `API_FOOTBALL_KEY` (server-side secret only)
- Health check: `GET /health`

## Initial API contract

- `GET /v1/football/fixtures?date=YYYY-MM-DD`
- `GET /v1/football/live`
- `GET /v1/football/leagues?country=...`
- `GET /v1/football/teams?id=...`
- `GET /v1/football/teams/search?name=...`
- `GET /v1/football/standings?league=ID&season=YYYY`
- `GET /v1/football/players?id=ID&season=YYYY`
- `GET /v1/football/fixtures/details?id=ID`

Responses are normalized envelopes around API-Football's documented response fields. The provider key is never returned to clients. The service uses fixed upstream hosts and allowlisted paths, validates identifiers/dates, rejects redirects, applies request timeouts and response-size limits, and caches identical provider requests briefly.

## Provider quota

API-Football's free tier has a small daily request allowance. The shared server cache reduces duplicate calls across devices, but it does not make continuous high-frequency live polling viable. The app should refresh on demand and use conservative polling with visible stale-data timestamps.

## Deploy on Raspberry Pi 5\n\nA hardened ARM64 Docker Compose profile is included at `docker-compose.pi.yml`. It binds to loopback by default; set `PI_SPORTS_BIND_ADDRESS` to the Pi LAN or Tailscale IP to allow Shield clients, restrict access with the host firewall, and keep `API_FOOTBALL_KEY` in the Pi environment. See [the Pi and Shield tuning guide](../docs/PI_SHIELD_OPTIMIZATION.md).\n\n## Deploy on Railway

Create a separate Railway project/service for this API, connect this repository, set the service root directory to `/sports-backend`, and set `API_FOOTBALL_KEY` as a Railway secret variable. The existing movie/catalog service is intentionally not modified.
