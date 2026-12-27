'use strict';
/**
 * Google (through Supabase) and Trakt sign-in, and keeping My List and Continue watching in step.
 * Runs outside the app's page, so sign-in tokens never reach it. All network and storage is passed in.
 *
 * Saved titles are "records": { item, at, gone, ... } keyed by IMDb ID. The newest record wins, and
 * a removed title stays as a "gone" record so that a removal also reaches other devices.
 */
const crypto = require('node:crypto');
const http = require('node:http');

const TRAKT = 'https://api.trakt.tv';
/** This exact address must be on the Supabase project's list of redirect URLs. */
const SIGN_IN_PORT = 47825;
const PROFILE = 'default_user';
const WAIT = 5 * 60_000;

const isImdb = (id) => /^tt\d+$/.test(id || '');
const newest = (a, b) => (!a ? b : !b ? a : b.at > a.at ? b : a);
function merge(a = {}, b = {}) {
  const out = { ...a };
  for (const [id, record] of Object.entries(b)) out[id] = newest(a[id], record);
  return out;
}
const posterFor = (id) => `https://images.metahub.space/poster/medium/${id}/img`;

// ---- Cloud rows, in the format the Android app uses ----
const cloudType = (type) => (type === 'series' ? 'TV_SERIES' : 'MOVIE');
const localType = (type) => (type === 'TV_SERIES' ? 'series' : 'movie');
const webOnly = (url) => (/^https?:\/\//.test(url || '') ? url : null);

function listRow(userId, record, cloudId) {
  const { item } = record;
  return {
    user_id: userId, profile_id: PROFILE, media_id: cloudId || item.id, title: item.name, poster_url: webOnly(item.poster),
    media_type: cloudType(item.type), release_year: Number.parseInt(item.year, 10) || null, status: 'TO_BE_WATCHED',
    is_deleted: Boolean(record.gone), added_timestamp: record.at, client_updated_at_ms: record.at
  };
}
function watchRow(userId, record, cloudId) {
  const { item } = record;
  const [, season, episode] = record.video.match(/^tt\d+:(\d+):(\d+)$/) || [];
  const base = cloudId || item.id;
  return {
    user_id: userId, profile_id: PROFILE, provider: 'default', media_id: season ? `${base}::s${season}_e${episode}` : base,
    title: item.name, season_number: season ? Number(season) : null, episode_number: season ? Number(episode) : null,
    poster_url: webOnly(item.poster), current_position_ms: Math.round((record.time || 0) * 1000), duration_ms: Math.round((record.duration || 0) * 1000),
    is_completed: Boolean(record.gone), media_type: cloudType(item.type), last_watched_timestamp: record.at
  };
}
const label = (name, season, episode) => (season ? `${name} S${season} E${episode}` : name);

function createAccounts({ request, load, save, config, fetchJson }) {
  let state = { google: null, trakt: null, traktKnown: null, lastUser: null, ids: {}, ...load() };
  const keep = (changes) => { state = { ...state, ...changes }; save(state); };
  let waiting = null; // The sign-in in progress, if any.
  const refreshing = {};

  async function call(url, { method = 'GET', headers = {}, body } = {}) {
    let response;
    try {
      response = await request(url, {
        method, headers: { ...(body ? { 'content-type': 'application/json' } : {}), ...headers }, body: body && JSON.stringify(body), signal: AbortSignal.timeout(20_000)
      });
    } catch (error) {
      throw new Error(error.name === 'TimeoutError' ? 'The server took too long to answer.' : 'Could not connect. Check your internet connection.');
    }
    const raw = await response.text();
    let json = null;
    try { json = JSON.parse(raw); } catch { /* Some answers have no body. */ }
    return { status: response.status, ok: response.ok, json };
  }
  const problem = (answer, service) => {
    const detail = answer.json?.error_description || answer.json?.msg || answer.json?.message;
    return Object.assign(new Error(detail ? `${service}: ${detail}` : `${service} answered with error ${answer.status}.`), { status: answer.status });
  };
  function begin() {
    cancel();
    const job = { stopped: false, stops: [] };
    job.ended = new Promise((_, fail) => { job.fail = fail; });
    job.ended.catch(() => {});
    waiting = job;
    return job;
  }
  function finish(job) {
    job.stopped = true;
    job.stops.forEach((stop) => stop());
    if (waiting === job) waiting = null;
  }
  function cancel(message = 'Sign-in cancelled.') {
    if (!waiting) return;
    waiting.fail(new Error(message));
    finish(waiting);
  }

  // ---- Google ----
  const supabase = () => config().supabaseUrl.replace(/\/+$/, '');
  const apikey = () => ({ apikey: config().supabaseKey });
  function googleSession(json) {
    const user = json.user || {};
    const about = user.user_metadata || {};
    return {
      access: json.access_token, refresh: json.refresh_token, until: Date.now() + (json.expires_in || 3600) * 1000,
      userId: user.id, email: user.email || '', name: about.full_name || about.name || user.email || 'Google account', avatar: about.avatar_url || about.picture || null
    };
  }
  /** Starts a sign-in in the person's own browser. Google does not allow it inside apps. */
  async function googleStart() {
    if (!config().supabaseUrl || !config().supabaseKey) throw new Error('Google sign-in is not set up.');
    const job = begin();
    const verifier = crypto.randomBytes(48).toString('base64url');
    const challenge = crypto.createHash('sha256').update(verifier).digest('base64url');
    const back = `http://127.0.0.1:${SIGN_IN_PORT}/signed-in`;
    let gotCode;
    const code = new Promise((done, fail) => {
      gotCode = (query) => (query.get('code') ? done(query.get('code')) : fail(new Error(query.get('error_description') || 'Google sign-in did not finish.')));
    });
    code.catch(() => {});
    const server = http.createServer((req, res) => {
      const url = new URL(req.url, back);
      if (url.pathname !== '/signed-in') { res.statusCode = 404; return res.end(); }
      const good = url.searchParams.has('code');
      res.setHeader('content-type', 'text/html; charset=utf-8');
      res.setHeader('connection', 'close');
      res.end(`<!DOCTYPE html><title>2%TV</title><body style="font:20px system-ui;background:#000;color:#fff;text-align:center;padding-top:20vh">${good ? 'Signed in. You can close this tab and go back to 2%TV.' : 'Sign-in did not finish. Go back to 2%TV and try again.'}`);
      gotCode(url.searchParams);
    });
    job.stops.push(() => { server.close(); setTimeout(() => server.closeAllConnections(), 1000).unref(); });
    try {
      await new Promise((done, fail) => { server.once('error', fail); server.listen(SIGN_IN_PORT, '127.0.0.1', done); });
    } catch {
      finish(job);
      throw new Error('Another program is in the way of signing in. Restart your PC and try again.');
    }
    const timer = setTimeout(() => { if (waiting === job) cancel('Sign-in took too long. Try again.'); }, WAIT);
    job.stops.push(() => clearTimeout(timer));
    job.result = Promise.race([job.ended, (async () => {
      const answer = await call(`${supabase()}/auth/v1/token?grant_type=pkce`, { method: 'POST', headers: apikey(), body: { auth_code: await code, code_verifier: verifier } });
      if (!answer.ok || !answer.json?.access_token) throw problem(answer, 'Google sign-in');
      if (job.stopped) return;
      keep({ google: googleSession(answer.json) });
    })()]).finally(() => finish(job));
    job.result.catch(() => {});
    const url = new URL(`${supabase()}/auth/v1/authorize`);
    for (const [key, value] of Object.entries({ provider: 'google', redirect_to: back, code_challenge: challenge, code_challenge_method: 's256' })) url.searchParams.set(key, value);
    return { url: url.href };
  }

  // ---- Trakt ----
  const trakt = () => (config().traktUrl || TRAKT);
  const traktHeaders = (token) => ({ 'trakt-api-version': '2', 'trakt-api-key': config().traktId, 'user-agent': '2PctTV-Windows', ...(token ? { authorization: `Bearer ${token}` } : {}) });
  const traktSession = (json, name) => ({ access: json.access_token, refresh: json.refresh_token, until: Date.now() + (json.expires_in || 86_400) * 1000, name });
  /** Trakt gives a short code that the person types on its website. */
  async function traktStart() {
    if (!config().traktId || !config().traktSecret) throw new Error('Trakt sign-in is not set up.');
    const job = begin();
    let first;
    try {
      first = await call(`${trakt()}/oauth/device/code`, { method: 'POST', headers: traktHeaders(), body: { client_id: config().traktId } });
      if (first.status === 401 || first.status === 403) throw new Error('Trakt did not accept this app’s Client ID.');
      if (!first.ok || !first.json?.device_code) throw problem(first, 'Trakt');
    } catch (error) { finish(job); throw error; }
    const { device_code: code, user_code: userCode, verification_url: page, interval = 5, expires_in: life = 600 } = first.json;
    const deadline = Date.now() + life * 1000;
    job.result = Promise.race([job.ended, (async () => {
      let pause = interval * 1000;
      while (!job.stopped) {
        await new Promise((done) => setTimeout(done, pause));
        if (job.stopped) return;
        if (Date.now() > deadline) throw new Error('The code ran out. Try again.');
        let answer;
        try {
          answer = await call(`${trakt()}/oauth/device/token`, { method: 'POST', headers: traktHeaders(), body: { code, client_id: config().traktId, client_secret: config().traktSecret } });
        } catch { continue; } // A short network drop should not end the sign-in.
        if (job.stopped) return;
        if (answer.ok) {
          const who = await call(`${trakt()}/users/me`, { headers: traktHeaders(answer.json.access_token) }).catch(() => null);
          if (!job.stopped) keep({ trakt: traktSession(answer.json, who?.json?.username || 'Trakt account'), traktKnown: null });
          return;
        }
        if (answer.status === 429) pause += 1000;
        else if (answer.status === 418) throw new Error('Sign-in was refused on Trakt.');
        else if (answer.status === 410 || answer.status === 409 || answer.status === 404) throw new Error('The code can’t be used any more. Try again.');
        else if (answer.status !== 400 && answer.status < 500) throw new Error('Trakt did not accept this app’s Client ID and Client secret.');
      }
    })()]).finally(() => finish(job));
    job.result.catch(() => {});
    return { code: userCode, url: page };
  }

  // ---- Keeping sessions fresh ----
  /** Runs one refresh at a time, because a refresh token works only once. */
  async function token(service, force = false) {
    const session = state[service];
    if (!session) throw new Error('Signed out.');
    if (!force && session.until > Date.now() + 60_000) return session.access;
    refreshing[service] ??= (async () => {
      const answer = service === 'google'
        ? await call(`${supabase()}/auth/v1/token?grant_type=refresh_token`, { method: 'POST', headers: apikey(), body: { refresh_token: session.refresh } })
        : await call(`${trakt()}/oauth/token`, { method: 'POST', headers: traktHeaders(), body: {
          refresh_token: session.refresh, client_id: config().traktId, client_secret: config().traktSecret, redirect_uri: 'urn:ietf:wg:oauth:2.0:oob', grant_type: 'refresh_token' } });
      if (state[service] !== session) throw new Error('Signed out.');
      if (answer.status >= 400 && answer.status < 500 && answer.status !== 429) {
        keep({ [service]: null });
        throw new Error(`Your ${service === 'google' ? 'Google' : 'Trakt'} sign-in has ended. Sign in again.`);
      }
      if (!answer.ok) throw problem(answer, service === 'google' ? 'Google' : 'Trakt');
      keep({ [service]: service === 'google' ? { ...session, ...googleSession({ ...answer.json, user: answer.json.user || { id: session.userId, email: session.email } }) } : traktSession(answer.json, session.name) });
      return state[service].access;
    })().finally(() => { refreshing[service] = null; });
    return refreshing[service];
  }
  async function signedCall(service, path, options = {}) {
    const run = (access) => (service === 'google'
      ? call(`${supabase()}${path}`, { ...options, headers: { ...apikey(), authorization: `Bearer ${access}`, ...options.headers } })
      : call(`${trakt()}${path}`, { ...options, headers: traktHeaders(access) }));
    let answer = await run(await token(service));
    if (answer.status === 401) answer = await run(await token(service, true));
    return answer;
  }
  async function mustCall(service, path, options) {
    const answer = await signedCall(service, path, options);
    if (!answer.ok) throw problem(answer, service === 'google' ? 'Cloud sync' : 'Trakt');
    return answer.json;
  }

  async function signOut(service) {
    const session = state[service];
    if (!session) return;
    keep(service === 'google' ? { google: null } : { trakt: null, traktKnown: null });
    try { // Also end it on the server. Being offline must not keep anyone signed in here.
      if (service === 'google') await call(`${supabase()}/auth/v1/logout?scope=local`, { method: 'POST', headers: { ...apikey(), authorization: `Bearer ${session.access}` } });
      else await call(`${trakt()}/oauth/revoke`, { method: 'POST', headers: traktHeaders(), body: { token: session.access, client_id: config().traktId, client_secret: config().traktSecret } });
    } catch { /* Nothing more to do. */ }
  }

  // ---- Syncing ----
  /** The Android app often stores TMDB numbers. This finds the same title in the built-in catalog by exact name and year. */
  async function imdbId(row) {
    const id = String(row.media_id).split('::')[0];
    if (isImdb(id)) return id;
    const type = localType(row.media_type);
    const key = `${type}/${id}`;
    if (state.ids[key]) return state.ids[key];
    try {
      const { metas = [] } = await fetchJson(`https://v3-cinemeta.strem.io/catalog/${type}/top/search=${encodeURIComponent(row.title)}.json`);
      const same = metas.filter((m) => isImdb(m.id) && m.name?.toLowerCase() === row.title.toLowerCase() && (!row.release_year || String(m.releaseInfo || '').startsWith(String(row.release_year))));
      if (same.length !== 1) return null; // Better to leave a title out than to show the wrong one.
      state.ids[key] = same[0].id;
      return same[0].id;
    } catch { return null; }
  }
  async function readAll(table, order) {
    const rows = [];
    for (let from = 0; from < 10_000; from += 500) {
      const some = await mustCall('google', `/rest/v1/${table}?user_id=eq.${encodeURIComponent(state.google.userId)}&profile_id=eq.${PROFILE}&order=${order}&limit=500&offset=${from}`);
      rows.push(...(some || []));
      if (!some || some.length < 500) break;
    }
    return rows;
  }
  async function toRecords(rows, make) {
    const records = {};
    const cloudIds = {};
    for (let i = 0; i < rows.length; i += 6) {
      const found = await Promise.all(rows.slice(i, i + 6).map(imdbId));
      found.forEach((id, n) => {
        if (!id) return;
        const row = rows[i + n];
        const record = make(id, row);
        if (newest(records[id], record) === record) { records[id] = record; cloudIds[id] = String(row.media_id).split('::')[0]; }
      });
    }
    return { records, cloudIds };
  }
  async function syncGoogle(library) {
    const { userId } = state.google;
    const item = (id, row) => ({ id, type: localType(row.media_type), name: row.title, poster: webOnly(row.poster_url) || posterFor(id), year: row.release_year ? String(row.release_year) : '' });
    const list = await toRecords(await readAll('watchlist', 'media_id'), (id, row) => ({ item: item(id, row), at: row.client_updated_at_ms, gone: row.is_deleted }));
    const watch = await toRecords(await readAll('playback_history', 'provider,media_id'), (id, row) => {
      const [, s, e] = String(row.media_id).match(/::s(\d+)_e(\d+)$/) || [null, row.season_number, row.episode_number];
      return {
        item: item(id, row), video: s ? `${id}:${s}:${e}` : id, label: label(row.title, s, e), at: row.last_watched_timestamp,
        time: row.current_position_ms / 1000, duration: row.duration_ms / 1000, gone: row.is_completed || row.is_deleted || row.is_dismissed
      };
    });
    const result = { list: merge(list.records, library.list), watch: merge(watch.records, library.watch) };
    const changed = (kind, remote) => Object.entries(result[kind]).filter(([id, record]) => isImdb(id) && record !== remote.records[id]).map(([id, record]) => [record, remote.cloudIds[id]]);
    const send = async (table, keys, rows) => {
      for (let i = 0; i < rows.length; i += 100) {
        await mustCall('google', `/rest/v1/${table}?on_conflict=${keys}`, { method: 'POST', headers: { prefer: 'resolution=merge-duplicates,return=minimal' }, body: rows.slice(i, i + 100) });
      }
    };
    await send('watchlist', 'user_id,profile_id,media_id', changed('list', list).map(([r, id]) => listRow(userId, r, id)));
    await send('playback_history', 'user_id,profile_id,provider,media_id', changed('watch', watch).map(([r, id]) => watchRow(userId, r, id)));
    if (state.google) keep({ lastUser: userId });
    return result;
  }

  /** Trakt does not say what was removed, so compare with what it held last time. */
  async function syncTrakt(library) {
    const list = { ...library.list };
    const remote = {};
    for (const row of await mustCall('trakt', '/sync/watchlist')) {
      const media = row.movie || row.show;
      if ((row.type !== 'movie' && row.type !== 'show') || !isImdb(media?.ids?.imdb)) continue;
      const { imdb } = media.ids;
      remote[imdb] = { id: imdb, type: row.type === 'show' ? 'series' : 'movie', name: media.title, year: media.year ? String(media.year) : '', poster: posterFor(imdb) };
    }
    const known = new Set(state.traktKnown || []);
    const add = [];
    const remove = [];
    const now = Date.now();
    for (const [id, item] of Object.entries(remote)) {
      const here = list[id] && !list[id].gone;
      if (here) continue;
      if (known.has(id) && list[id]?.gone) remove.push(item); else list[id] = { item, at: now };
    }
    for (const [id, record] of Object.entries(list)) {
      if (record.gone || remote[id] || !isImdb(id)) continue;
      if (known.has(id)) list[id] = { item: record.item, at: now, gone: true }; else add.push(record.item);
    }
    const body = (items) => ({
      movies: items.filter((i) => i.type !== 'series').map((i) => ({ ids: { imdb: i.id } })), shows: items.filter((i) => i.type === 'series').map((i) => ({ ids: { imdb: i.id } }))
    });
    let missing = [];
    if (add.length) {
      const answer = await mustCall('trakt', '/sync/watchlist', { method: 'POST', body: body(add) });
      missing = [...(answer?.not_found?.movies || []), ...(answer?.not_found?.shows || [])].map((m) => m.ids?.imdb);
    }
    if (remove.length) await mustCall('trakt', '/sync/watchlist/remove', { method: 'POST', body: body(remove) });

    const watch = {};
    for (const row of await mustCall('trakt', '/sync/playback')) {
      const media = row.movie || row.show;
      const id = media?.ids?.imdb;
      if (!isImdb(id)) continue;
      const { season, number } = row.episode || {};
      const record = {
        item: { id, type: row.show ? 'series' : 'movie', name: media.title, year: media.year ? String(media.year) : '', poster: posterFor(id) },
        video: row.show ? `${id}:${season}:${number}` : id, label: label(media.title, season, number), at: Date.parse(row.paused_at) || 0, percent: row.progress, time: 0, duration: 0
      };
      watch[id] = newest(watch[id], record);
    }
    if (state.trakt) keep({ traktKnown: Object.keys(list).filter((id) => !list[id].gone && isImdb(id) && !missing.includes(id)) });
    return { list, watch: merge(library.watch, watch) };
  }

  /** Whether the titles on this PC belong to a different Google account, and so must not be mixed into this one. */
  const newOwner = () => Boolean(state.google && state.lastUser && state.lastUser !== state.google.userId);
  let queue = Promise.resolve();
  /** Returns the up-to-date library and any problems. One service failing does not stop the other. */
  function sync(library) {
    const run = async () => {
      const switched = newOwner();
      let result = switched ? { list: {}, watch: {} } : library;
      let replace = false;
      const errors = [];
      for (const [service, work] of [['trakt', syncTrakt], ['google', syncGoogle]]) {
        if (!state[service]) continue;
        try {
          const next = await work(result);
          if (!state[service]) continue; // Signed out meanwhile.
          result = next;
          if (service === 'google') replace = switched;
        } catch (error) { if (error.message !== 'Signed out.') errors.push(error.message); }
      }
      return { library: result, errors, replace };
    };
    queue = queue.then(run, run);
    return queue;
  }

  /** Tells Trakt what is playing. Trakt marks a title watched when it stops past 80%. */
  async function scrobble(action, video, percent) {
    const [, id, season, episode] = String(video).match(/^(tt\d+)(?::(\d+):(\d+))?$/) || [];
    if (!state.trakt || !id || !['start', 'pause', 'stop'].includes(action)) return;
    const what = season ? { show: { ids: { imdb: id } }, episode: { season: Number(season), number: Number(episode) } } : { movie: { ids: { imdb: id } } };
    try { await signedCall('trakt', `/scrobble/${action}`, { method: 'POST', body: { ...what, progress: Math.min(100, Math.max(0, Number(percent) || 0)) } }); } catch { /* Watching goes on without Trakt. */ }
  }

  return {
    googleStart, traktStart, cancel, signOut, sync, scrobble,
    wait: () => (waiting ? waiting.result : Promise.reject(new Error('No sign-in is in progress.'))),
    status: () => ({
      google: state.google && { name: state.google.name, email: state.google.email }, trakt: state.trakt && { name: state.trakt.name },
      googleReady: Boolean(config().supabaseUrl && config().supabaseKey), traktReady: Boolean(config().traktId && config().traktSecret)
    })
  };
}

module.exports = { createAccounts, merge, SIGN_IN_PORT };
