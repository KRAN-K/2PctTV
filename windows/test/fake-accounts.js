'use strict';
/** A small stand-in for Supabase and Trakt that checks what it is sent, as the real ones do. */
const crypto = require('node:crypto');
const http = require('node:http');

async function fakeAccounts() {
  const db = { watchlist: [], playback_history: [], trakt: [], playback: [], scrobbles: [], calls: [], user: 'user-a', approve: false, googleTokens: new Set(), refresh: 'g-refresh-1', traktRefresh: 't-refresh-1', traktToken: 't-1', count: 1 };
  let challenge = '';
  const server = http.createServer(async (req, res) => {
    let raw = '';
    for await (const part of req) raw += part;
    const body = raw ? JSON.parse(raw) : null;
    const url = new URL(req.url, 'http://x');
    const send = (status, value) => { res.statusCode = status; res.setHeader('content-type', 'application/json'); res.end(value === undefined ? '' : JSON.stringify(value)); };
    db.calls.push(`${req.method} ${url.pathname}`);
    const session = () => { const access = `g-${db.count += 1}`; db.googleTokens = new Set([access]); db.refresh = `g-refresh-${db.count}`; return { access_token: access, refresh_token: db.refresh, expires_in: 3600, user: { id: db.user, email: 'fan@example.com', user_metadata: { full_name: 'Test Fan' } } }; };

    if (url.pathname === '/auth/v1/authorize') {
      if (url.searchParams.get('provider') !== 'google' || url.searchParams.get('code_challenge_method') !== 's256') return send(400, {});
      challenge = url.searchParams.get('code_challenge');
      res.writeHead(302, { location: `${url.searchParams.get('redirect_to')}?code=good-code` });
      return res.end();
    }
    if (url.pathname.startsWith('/auth/v1/') || url.pathname.startsWith('/rest/v1/')) {
      if (req.headers.apikey !== 'anon') return send(401, { message: 'Invalid API key' });
      const type = url.searchParams.get('grant_type');
      if (type === 'pkce') {
        const proof = crypto.createHash('sha256').update(body.code_verifier).digest('base64url');
        return body.auth_code === 'good-code' && proof === challenge ? send(200, session()) : send(400, { msg: 'Bad code' });
      }
      if (type === 'refresh_token') return body.refresh_token === db.refresh ? send(200, session()) : send(400, { msg: 'Already used' });
      if (!db.googleTokens.has(String(req.headers.authorization).replace('Bearer ', ''))) return send(401, { message: 'JWT expired' });
      if (url.pathname === '/auth/v1/logout') return send(204);
      const table = url.pathname.split('/').pop();
      const mine = () => db[table].filter((r) => `eq.${r.user_id}` === url.searchParams.get('user_id'));
      if (req.method === 'GET') return send(200, mine().slice(Number(url.searchParams.get('offset')), Number(url.searchParams.get('offset')) + Number(url.searchParams.get('limit'))));
      const keys = url.searchParams.get('on_conflict').split(',');
      for (const row of body) {
        if (row.user_id !== db.user) return send(403, { message: 'Row level security' });
        const at = db[table].findIndex((r) => keys.every((k) => r[k] === row[k]));
        if (at < 0) db[table].push(row); else Object.assign(db[table][at], row);
      }
      return send(201);
    }

    if (req.headers['trakt-api-key'] !== 'trakt-id' || req.headers['trakt-api-version'] !== '2') return send(403);
    if (url.pathname === '/oauth/device/code') return send(200, { device_code: 'device', user_code: 'AB12CD34', verification_url: 'http://127.0.0.1:9/activate', expires_in: 600, interval: 0.2 });
    if (url.pathname === '/oauth/device/token') return body.client_secret !== 'trakt-secret' ? send(401) : db.approve ? send(200, { access_token: db.traktToken, refresh_token: db.traktRefresh, expires_in: 86_400 }) : send(400);
    if (url.pathname === '/oauth/token') {
      if (body.refresh_token !== db.traktRefresh) return send(400, { error_description: 'Used' });
      db.traktToken = 't-2'; db.traktRefresh = 't-refresh-2';
      return send(200, { access_token: db.traktToken, refresh_token: db.traktRefresh, expires_in: 86_400 });
    }
    if (url.pathname === '/oauth/revoke') return send(200, {});
    if (req.headers.authorization !== `Bearer ${db.traktToken}`) return send(401);
    if (url.pathname === '/users/me') return send(200, { username: 'traktfan' });
    if (url.pathname === '/sync/playback') return send(200, db.playback);
    if (url.pathname.startsWith('/scrobble/')) { db.scrobbles.push({ action: url.pathname.split('/').pop(), ...body }); return send(201, {}); }
    if (url.pathname === '/sync/watchlist' && req.method === 'GET') return send(200, db.trakt);
    const change = [...body.movies.map((m) => ['movie', m]), ...body.shows.map((m) => ['show', m])];
    for (const [type, m] of change) {
      db.trakt = db.trakt.filter((r) => r[r.type].ids.imdb !== m.ids.imdb);
      if (url.pathname === '/sync/watchlist') db.trakt.push({ type, [type]: { title: m.ids.imdb, year: 2020, ids: m.ids } });
    }
    return send(201, { not_found: { movies: [], shows: [] } });
  });
  await new Promise((done) => server.listen(0, '127.0.0.1', done));
  const url = `http://127.0.0.1:${server.address().port}`;
  return { db, url, config: { supabaseUrl: url, supabaseKey: 'anon', traktId: 'trakt-id', traktSecret: 'trakt-secret', traktUrl: url }, close: () => { server.closeAllConnections(); server.close(); } };
}
module.exports = { fakeAccounts };
