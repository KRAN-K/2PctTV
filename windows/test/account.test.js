'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const { createAccounts, SIGN_IN_PORT } = require('../account.js');
const { fakeAccounts } = require('./fake-accounts.js');
const { mergeLibrary, oldLibrary, shown } = require('../ui/data.js');

const movie = (id, name = id) => ({ id, type: 'movie', name, poster: '', year: '2020' });
const lib = (list = {}, watch = {}) => ({ list, watch });
async function setUp(t, saved = {}) {
  const fake = await fakeAccounts();
  t.after(fake.close);
  const box = { saved };
  const catalog = { metas: [{ id: 'tt0133093', name: 'The Matrix', releaseInfo: '1999' }, { id: 'tt9', name: 'The Matrix', releaseInfo: '2030' }] };
  const make = () => createAccounts({ request: fetch, load: () => box.saved, save: (s) => { box.saved = structuredClone(s); }, config: () => fake.config, fetchJson: async () => catalog });
  return { ...fake, box, make, accounts: make() };
}
async function google(accounts) { const { url } = await accounts.googleStart(); const wait = accounts.wait(); const page = await fetch(url); await wait; return page.text(); }
async function trakt(accounts, db) { db.approve = true; await accounts.traktStart(); await accounts.wait(); }

test('Google sign-in works, survives a restart, and never hands out tokens', async (t) => {
  const { accounts, make } = await setUp(t);
  assert.match(await google(accounts), /Signed in/);
  assert.deepEqual(make().status().google, { name: 'Test Fan', email: 'fan@example.com' });
  assert.doesNotMatch(JSON.stringify(accounts.status()), /g-\d|refresh/);
});

test('a refused or cancelled Google sign-in ends cleanly and can be tried again', async (t) => {
  const { accounts } = await setUp(t);
  await accounts.googleStart();
  const refused = accounts.wait();
  fetch(`http://127.0.0.1:${SIGN_IN_PORT}/signed-in?error=access_denied&error_description=Not+allowed`).catch(() => {});
  await assert.rejects(refused, /Not allowed/);
  await accounts.googleStart();
  const stopped = accounts.wait();
  accounts.cancel();
  await assert.rejects(stopped, /cancelled/);
  await google(accounts);
  assert.ok(accounts.status().google);
});

test('a stolen code is no use without the app’s own secret', async (t) => {
  const { accounts, url } = await setUp(t);
  await accounts.googleStart();
  const wait = accounts.wait();
  await fetch(`${url}/auth/v1/authorize?provider=google&code_challenge_method=s256&code_challenge=other&redirect_to=http://127.0.0.1:${SIGN_IN_PORT}/signed-in`);
  await assert.rejects(wait, /Bad code/);
});

test('Trakt sign-in waits for approval', async (t) => {
  const { accounts, db } = await setUp(t);
  assert.equal((await accounts.traktStart()).code, 'AB12CD34');
  const wait = accounts.wait();
  setTimeout(() => { db.approve = true; }, 500);
  await wait;
  assert.deepEqual(accounts.status().trakt, { name: 'traktfan' });
});

test('two PCs share My List and Continue watching, including removals', async (t) => {
  const a = await setUp(t);
  await google(a.accounts);
  const other = createAccounts({ request: fetch, load: () => ({}), save() {}, config: () => a.config, fetchJson: async () => ({}) });
  const first = lib({ tt1: { item: movie('tt1'), at: 10 }, tt2: { item: movie('tt2'), at: 10 } }, { tt5: { item: { ...movie('tt5'), type: 'series' }, video: 'tt5:1:2', label: 'x', time: 90, duration: 900, at: 10 } });
  assert.deepEqual((await a.accounts.sync(first)).errors, []);
  assert.equal(a.db.playback_history[0].media_id, 'tt5::s1_e2');
  assert.equal(a.db.watchlist[0].media_type, 'MOVIE');
  await google(other);
  const second = (await other.sync(lib())).library;
  assert.deepEqual(Object.keys(second.list).sort(), ['tt1', 'tt2']);
  assert.equal(second.watch.tt5.video, 'tt5:1:2');
  assert.equal(second.watch.tt5.time, 90);
  second.list.tt1 = { ...second.list.tt1, gone: true, at: 20 };
  await other.sync(second);
  await google(a.accounts); // The stand-in allows one session at a time.
  assert.deepEqual(shown((await a.accounts.sync(first)).library.list).map((r) => r.item.id), ['tt2']);
});

test('a title saved on Android is matched by name and year and updated in place', async (t) => {
  const { accounts, db } = await setUp(t);
  db.watchlist.push({ user_id: 'user-a', profile_id: 'default_user', media_id: '603', title: 'The Matrix', media_type: 'MOVIE', release_year: 1999, is_deleted: false, client_updated_at_ms: 5 });
  await google(accounts);
  const { library } = await accounts.sync(lib());
  assert.deepEqual(Object.keys(library.list), ['tt0133093']);
  library.list.tt0133093 = { ...library.list.tt0133093, gone: true, at: 9 };
  await accounts.sync(library);
  assert.deepEqual(db.watchlist.map((r) => [r.media_id, r.is_deleted]), [['603', true]]);
});

test('nothing is sent again when nothing changed', async (t) => {
  const { accounts, db } = await setUp(t);
  await google(accounts);
  const { library } = await accounts.sync(lib({ tt1: { item: movie('tt1'), at: 10 } }));
  db.calls.length = 0;
  await accounts.sync(library);
  assert.deepEqual(db.calls.filter((c) => c.startsWith('POST')), []);
});

test('signing in as someone else does not mix the two people’s titles', async (t) => {
  const { accounts, db } = await setUp(t);
  await google(accounts);
  await accounts.sync(lib({ tt1: { item: movie('tt1'), at: 10 } }));
  await accounts.signOut('google');
  db.user = 'user-b';
  await google(accounts);
  const answer = await accounts.sync(lib({ tt1: { item: movie('tt1'), at: 10 } }));
  assert.equal(answer.replace, true);
  assert.deepEqual(answer.library.list, {});
  assert.deepEqual(db.watchlist.map((r) => r.user_id), ['user-a']);
});

test('Trakt changes go both ways, and a first sync never removes anything', async (t) => {
  const { accounts, db } = await setUp(t);
  db.trakt = [{ type: 'movie', movie: { title: 'Theirs', year: 2001, ids: { imdb: 'tt1' } } }];
  db.playback = [{ type: 'episode', progress: 40, paused_at: '2026-01-01T00:00:00Z', show: { title: 'Show', ids: { imdb: 'tt7' } }, episode: { season: 2, number: 3 } }];
  await trakt(accounts, db);
  let { library, errors } = await accounts.sync(lib({ tt2: { item: movie('tt2'), at: 10 } }));
  assert.deepEqual(errors, []);
  assert.deepEqual(shown(library.list).map((r) => r.item.id).sort(), ['tt1', 'tt2']);
  assert.deepEqual(db.trakt.map((r) => r.movie.ids.imdb).sort(), ['tt1', 'tt2']);
  assert.deepEqual([library.watch.tt7.video, library.watch.tt7.percent], ['tt7:2:3', 40]);
  db.trakt = db.trakt.filter((r) => r.movie.ids.imdb !== 'tt1'); // Removed on Trakt.
  library.list.tt2 = { ...library.list.tt2, gone: true, at: Date.now() }; // Removed here.
  ({ library } = await accounts.sync(library));
  assert.deepEqual(shown(library.list), []);
  assert.deepEqual(db.trakt, []);
});

test('an expired Trakt session is renewed once, even when used twice at the same time', async (t) => {
  const { accounts, db, box, make } = await setUp(t);
  await trakt(accounts, db);
  box.saved.trakt.until = 0;
  const again = make();
  await Promise.all([again.scrobble('start', 'tt1', 5), again.scrobble('stop', 'tt5:1:2', 95)]);
  assert.equal(db.calls.filter((c) => c === 'POST /oauth/token').length, 1);
  assert.deepEqual(db.scrobbles.map((s) => s.action).sort(), ['start', 'stop']);
  assert.deepEqual(db.scrobbles.find((s) => s.action === 'stop').episode, { season: 1, number: 2 });
});

test('a sign-in that was ended elsewhere says so and keeps the saved titles', async (t) => {
  const { accounts, db } = await setUp(t);
  await google(accounts);
  db.googleTokens.clear();
  db.refresh = 'gone';
  const mine = lib({ tt1: { item: movie('tt1'), at: 10 } });
  const answer = await accounts.sync(mine);
  assert.match(answer.errors[0], /Sign in again/);
  assert.deepEqual(answer.library, mine);
  assert.equal(accounts.status().google, null);
});

test('titles saved by version 1.0.0 are kept', () => {
  const old = oldLibrary([movie('tt1'), movie('tt2')], [{ item: movie('tt3'), video: 'tt3', label: 'x', time: 60 }]);
  assert.deepEqual(shown(old.list).map((r) => r.item.id), ['tt1', 'tt2']);
  assert.equal(old.watch.tt3.time, 60);
  assert.equal(mergeLibrary(old, { list: { tt1: { gone: true, at: Date.now() + 5 } }, watch: {} }).list.tt1.gone, true);
});
