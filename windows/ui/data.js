'use strict';
/** Everything that reads scores and add-on answers. No screen or network code, so it can be tested alone. */
(function (root, make) {
  if (typeof module === 'object') module.exports = make(); else root.Data = make();
})(typeof self === 'undefined' ? this : self, () => {
  const list = (value) => (Array.isArray(value) ? value : []);
  const text = (value) => (typeof value === 'string' || typeof value === 'number' ? String(value).trim() : '');
  const web = (value) => (/^https?:\/\//i.test(text(value)) ? text(value) : '');

  // ---- Sports ----
  const ESPN = 'https://site.api.espn.com/apis/site/v2/sports';
  const LEAGUES = [
    { label: 'NFL', path: 'football/nfl' }, { label: 'NBA', path: 'basketball/nba' },
    { label: 'NHL', path: 'hockey/nhl' }, { label: 'MLB', path: 'baseball/mlb' }
  ];
  const DAY = 86_400_000;

  function parseTeam(side) {
    const team = side?.team || {};
    const color = [team.color, team.alternateColor].map(text).filter((c) => /^[0-9a-f]{6}$/i.test(c)).find((c) => {
      const [r, g, b] = [0, 2, 4].map((i) => parseInt(c.slice(i, i + 2), 16));
      const light = (0.21 * r + 0.72 * g + 0.07 * b) / 255;
      return light > 0.06 && light < 0.75; // Not lost on black, and white text stays readable.
    });
    return {
      name: text(team.displayName) || 'TBD', short: text(team.shortDisplayName) || text(team.displayName) || 'TBD',
      logo: web(team.logo), color: color ? `#${color}` : '#3a3a3a', score: text(side?.score?.displayValue ?? side?.score)
    };
  }

  function parseGames(json, league) {
    return list(json?.events).flatMap((event) => {
      const match = list(event.competitions)[0];
      if (!match || !event.id) return [];
      const type = match.status?.type || {};
      const state = type.state === 'in' ? 'live' : type.state === 'post' ? 'final' : 'upcoming';
      const sides = list(match.competitors);
      const home = parseTeam(sides.find((s) => s.homeAway === 'home'));
      const away = parseTeam(sides.find((s) => s.homeAway !== 'home'));
      if (state === 'upcoming') home.score = away.score = ''; // Listed as 0-0 before the start.
      const channels = list(match.geoBroadcasts)
        .filter((b) => b.type?.shortName !== 'Radio' && text(b.media?.shortName))
        .map((b) => ({ name: text(b.media.shortName), national: b.market?.type === 'National' }));
      return [{
        id: `${league}-${event.id}`, league, name: text(event.name) || `${away.name} at ${home.name}`, home, away, state,
        detail: text(type.shortDetail) || text(type.description), start: Date.parse(event.date) || 0,
        timeKnown: match.timeValid !== false,
        channels: channels.filter((c, i) => channels.findIndex((o) => o.name === c.name) === i)
      }];
    });
  }

  const sameTeam = (a, b) => text(a).toLowerCase() === text(b).toLowerCase();
  const isFavorite = (game, favorites) => favorites.some((name) => sameTeam(name, game.home.name) || sameTeam(name, game.away.name));

  /** Favorite teams, then games on now, then upcoming, then finished. Only yesterday through next week. */
  function orderGames(games, favorites, now = Date.now()) {
    const rank = { live: 0, upcoming: 1, final: 2 };
    return games
      .filter((g) => g.state === 'live' || (g.start >= now - DAY && g.start <= now + 7 * DAY))
      .sort((a, b) => (isFavorite(b, favorites) - isFavorite(a, favorites)) || (rank[a.state] - rank[b.state]) ||
        (a.state === 'final' ? b.start - a.start : a.start - b.start));
  }

  function gameTime(game, now = new Date()) {
    if (game.state !== 'upcoming') return game.detail;
    const start = new Date(game.start);
    const time = game.timeKnown ? start.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' }) : 'Time TBD';
    return start.toDateString() === now.toDateString() ? time : `${start.toLocaleDateString('en-US', { weekday: 'short' })} ${time}`;
  }

  /** The official site for a national channel. */
  function service(channel) {
    const name = text(channel).toLowerCase();
    if (name === 'netflix') return { label: 'Netflix', url: 'https://www.netflix.com' };
    if (name === 'prime video') return { label: 'Prime Video', url: 'https://www.primevideo.com' };
    if (name === 'peacock' || name === 'nbc') return { label: 'Peacock', url: 'https://www.peacocktv.com' };
    if (name === 'paramount+' || name === 'cbs') return { label: 'Paramount+', url: 'https://www.paramountplus.com' };
    if (name.startsWith('espn') || name === 'abc') return { label: 'ESPN', url: 'https://www.espn.com/watch/' };
    if (['fox', 'fs1', 'fs2'].includes(name)) return { label: 'FOX Sports', url: 'https://www.foxsports.com/live' };
    if (name === 'nfl net') return { label: 'NFL', url: 'https://www.nfl.com/network/watch/' };
    if (name === 'mlb.tv') return { label: 'MLB', url: 'https://www.mlb.com/tv' };
    if (name.startsWith('apple tv')) return { label: 'Apple TV', url: 'https://tv.apple.com' };
    if (name === 'hbo max') return { label: 'HBO Max', url: 'https://www.hbomax.com' };
    return null;
  }
  const services = (game) => game.channels.filter((c) => c.national).map((c) => service(c.name)).filter(Boolean)
    .filter((s, i, all) => all.findIndex((o) => o.label === s.label) === i);

  // ---- Add-ons ----
  function manifestUrl(input) {
    let value = text(input).replace(/^stremio:\/\//i, 'https://');
    if (!value) throw new Error('Paste the add-on’s link first.');
    if (!/^https?:\/\//i.test(value)) value = `https://${value}`;
    let url;
    try { url = new URL(value); } catch { throw new Error('That is not a web address.'); }
    if (!/\.json$/i.test(url.pathname)) url.pathname = `${url.pathname.replace(/\/+$/, '')}/manifest.json`;
    return url.href;
  }

  function parseManifest(json) {
    if (!text(json?.id) || !text(json?.name) || !Array.isArray(json.resources)) throw new Error('That link is not an add-on.');
    const types = list(json.types).map(text);
    const prefixes = list(json.idPrefixes).map(text);
    return {
      id: text(json.id), name: text(json.name), description: text(json.description), logo: web(json.logo),
      needsSetup: Boolean(json.behaviorHints?.configurationRequired),
      resources: json.resources.map((r) => (typeof r === 'string'
        ? { name: r, types, prefixes }
        : { name: text(r?.name), types: Array.isArray(r?.types) ? r.types.map(text) : types, prefixes: Array.isArray(r?.idPrefixes) ? r.idPrefixes.map(text) : prefixes })),
      catalogs: list(json.catalogs).filter((c) => text(c?.id) && text(c?.type)).map((c) => {
        const extra = list(c.extra).length ? list(c.extra).map((e) => ({ name: text(e.name), required: Boolean(e.isRequired) }))
          : list(c.extraSupported).map((n) => ({ name: text(n), required: list(c.extraRequired).includes(n) }));
        return {
          type: text(c.type), id: text(c.id), name: text(c.name) || text(c.id), search: extra.some((e) => e.name === 'search'),
          browse: !extra.some((e) => e.required), searchOnly: extra.filter((e) => e.required).every((e) => e.name === 'search')
        };
      })
    };
  }

  function resourceUrl(manifest, resource, type, id, extra = '') {
    const url = new URL(manifest);
    const base = url.pathname.replace(/\/[^/]*\.json$/i, '');
    url.pathname = `${base}/${[resource, type, id].map(encodeURIComponent).join('/')}${extra ? `/${extra}` : ''}.json`;
    return url.href;
  }

  const supports = (manifest, resource, type, id) => manifest.resources.some((r) => r.name === resource &&
    (!r.types.length || r.types.includes(type)) && (!r.prefixes.length || r.prefixes.some((p) => id.startsWith(p))));

  function parseMetas(json) {
    const seen = new Set();
    return list(json?.metas).filter((m) => text(m?.id) && text(m?.name) && !seen.has(m.id) && seen.add(m.id)).map((m) => ({
      id: text(m.id), type: text(m.type), name: text(m.name), poster: web(m.poster), background: web(m.background),
      logo: web(m.logo), description: text(m.description), year: text(m.releaseInfo || m.year), rating: text(m.imdbRating)
    }));
  }

  function parseMeta(json, fallback) {
    const m = json?.meta;
    if (!text(m?.id) || !text(m?.name)) return { ...fallback, episodes: [], genres: [] };
    const base = parseMetas({ metas: [m] })[0];
    const merged = { ...fallback };
    for (const [key, value] of Object.entries(base)) if (value) merged[key] = value;
    merged.genres = list(m.genres).map(text).filter(Boolean).slice(0, 4);
    merged.runtime = text(m.runtime);
    merged.defaultVideo = text(m.behaviorHints?.defaultVideoId);
    merged.episodes = list(m.videos).filter((v) => text(v?.id)).map((v) => ({
      id: text(v.id), season: Number(v.season) || 0, episode: Number(v.episode ?? v.number) || 0,
      name: text(v.name || v.title), released: Date.parse(v.released || v.firstAired) || 0
    })).sort((a, b) => a.season - b.season || a.episode - b.episode);
    return merged;
  }

  function parseStreams(json, addon) {
    return list(json?.streams).flatMap((s) => {
      const base = {
        addon, title: text(s?.name) || addon, detail: text(s?.title || s?.description),
        headers: s?.behaviorHints?.proxyHeaders?.request || null
      };
      if (web(s?.url)) return [{ ...base, kind: 'video', url: web(s.url), subtitles: parseSubtitles({ subtitles: s.subtitles }) }];
      if (web(s?.externalUrl)) return [{ ...base, kind: 'link', url: web(s.externalUrl) }];
      if (/^[\w-]{11}$/.test(text(s?.ytId))) return [{ ...base, kind: 'link', url: `https://www.youtube.com/watch?v=${s.ytId}` }];
      return text(s?.infoHash) ? [{ ...base, kind: 'torrent' }] : [];
    });
  }

  const parseSubtitles = (json) => list(json?.subtitles).filter((s) => web(s?.url)).map((s) => ({ url: web(s.url), lang: text(s.lang) || 'Unknown' }));

  /** Browsers read WebVTT; most subtitles come as SRT. */
  function toVtt(body) {
    const clean = body.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n');
    if (clean.startsWith('WEBVTT')) return clean;
    return `WEBVTT\n\n${clean.replace(/(\d{1,2}:\d{2}:\d{2}),(\d{3})/g, '$1.$2')}`;
  }

  // ---- Saved titles. account.js explains the format. ----
  /** Reads what version 1.0.0 saved. */
  function oldLibrary(list, watching, now = Date.now()) {
    const library = { list: {}, watch: {} };
    list.forEach((item, i) => { library.list[item.id] = { item, at: now - i }; });
    watching.forEach((w, i) => { library.watch[w.item.id] = { item: w.item, video: w.video, label: w.label, time: w.time, duration: 0, at: now - i }; });
    return library;
  }
  function mergeLibrary(a, b) {
    const merge = (x, y) => {
      const out = { ...x };
      for (const [id, record] of Object.entries(y)) if (!out[id] || record.at > out[id].at) out[id] = record;
      return out;
    };
    return { list: merge(a.list, b.list), watch: merge(a.watch, b.watch) };
  }
  const shown = (records) => Object.values(records).filter((r) => !r.gone).sort((a, b) => b.at - a.at);

  return { oldLibrary, mergeLibrary, shown, ESPN, LEAGUES, parseGames, orderGames, isFavorite, gameTime, services, manifestUrl, parseManifest, resourceUrl, supports, parseMetas, parseMeta, parseStreams, parseSubtitles, toVtt };
});
