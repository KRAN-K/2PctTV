# 2%TV Sports Plugin Manager — foundation

## Scope

Sports is a separate product domain. Its provider registry, manifest schema, provider settings, event models, diagnostics and future update lifecycle must not reuse movie/TV scraper manifests or execute movie/TV JavaScript plugins.

This first foundation adds typed sports-only models and a safe manifest parser under `core.sports`. It deliberately does not add a UI route or claim a live sports backend is deployed.

## Provider contract

A repository is a JSON document served over HTTPS:

```json
{
  "schemaVersion": 1,
  "id": "home-sports",
  "name": "Home Sports",
  "description": "Household sports providers",
  "plugins": [{
    "id": "fixture-api",
    "name": "Fixture API",
    "version": "1.0.0",
    "description": "Scores, schedules and standings",
    "apiBaseUrl": "http://192.168.4.112:7000",
    "healthCheckPath": "/health",
    "sports": ["soccer", "basketball"],
    "leagues": ["MLS", "NBA"],
    "capabilities": ["LIVE_SCORES", "SCHEDULES", "STANDINGS"]
  }]
}
```

Allowed capabilities: `LIVE_SCORES`, `SCHEDULES`, `LEAGUES`, `TEAMS`, `ROSTERS`, `STANDINGS`, `PLAYER_STATS`, `TEAM_STATS`, `REPLAYS`, `NEWS`, `AUTHORIZED_STREAMS`, and `NOTIFICATIONS`.

Repository manifest URLs must use HTTPS. Provider API endpoints may use HTTPS, or HTTP only for localhost/private LAN/Tailscale IPv4 hosts so a self-hosted Raspberry Pi service can be used at home. Health-check paths must be safe same-origin absolute paths; query strings, fragments, protocol-relative URLs and path traversal are rejected. The Set Up action calls the declared health endpoint and saves the provider only after an HTTP 2xx response. Redirects are not followed and the request has bounded timeouts.

## Runtime boundaries

- Android consumes structured JSON APIs; it does not run arbitrary repository JavaScript.
- Sports providers are isolated from movie/TV scraper storage and plugin settings.
- Provider priority, enabled state, installed version and health/error state are represented by `SportsProviderState`. The current Set Up flow verifies reachability before persisting an installed provider; a green/connected state means the health endpoint responded, not that every capability is already wired into the app screens.
- Built-in score/schedule providers should remain available if an optional plugin service is offline.
- Stream entries must be marked as authorized by the provider. Do not implement protected-stream decryption, DRM circumvention, access-control bypass, or proxying of sources without distribution rights.

## Watching a game

**Watch** on a game's details does not use this registry. It searches the Stremio-style add-ons the user has installed and enabled:

1. `SportsStreamResolver` reads catalogs of live types (`tv`, `channel`, `live`, `events`, `sports`), using search and genre options where offered.
2. `SportsListingMatcher` accepts a listing only when it names both teams and any stated sport, league, date and home/away order agree. When in doubt it shows nothing.
3. The user picks a source. The player opens it as live TV and looks up the add-on's streams again, so links are never stored.

ESPN and TheSportsDB supply scores and schedules only. No streaming add-on is bundled, installed or recommended by this feature; users choose add-ons they have the right to use. A provider in this registry that declares `AUTHORIZED_STREAMS` is not searched, because no stream endpoint has been defined for it yet.

## Upstream sports aggregator evaluation

The separately maintained `rajhodedara/live-sport-plugin` project identifies itself as a Node.js 22+ Stremio/Nuvio addon and recommends self-hosting on a PC or Raspberry Pi. Its README explicitly warns against free/shared PaaS hosting including Railway. Its package metadata declares MIT, while its README also states the same license. This 2%TV foundation does not copy upstream code; it defines a native Android-facing API boundary so the upstream project can be evaluated/adapted independently.

The upstream service must remain separate from the existing Railway movie/TV catalog backend. Before enabling any source, verify the provider's rights and terms. Publicly indexed fixtures/replay metadata do not establish that every linked stream is authorized.

## Planned follow-on work

1. Finish the sports provider registry/repository store independent from movie/TV plugins and persist health/enable state.
2. Add a sports service client and normalized endpoints for live, upcoming, results, replays, standings, teams and diagnostics.
3. Add a Sports Sources manager UI with add/test/enable/disable/update/remove and provider priority controls.
4. Add Sports Home, Live Now, Upcoming, Replays, My Teams and diagnostics screens.
5. Add favorites and opt-in game/score notifications.
6. Add a separate Raspberry Pi Docker deployment and authenticated LAN/Tailscale access. Do not deploy the scraper/media-proxy service to Railway.
7. Verify Android phone and Android TV layouts, CI tests and release APK before calling the feature complete.
