'use strict';
const test = require('node:test');
const assert = require('node:assert/strict');
const D = require('../ui/data.js');

const game = (id, state, home, start, extra = {}) => ({
  id, date: new Date(start).toISOString(), name: `Away at ${home}`,
  competitions: [{ status: { type: { state, shortDetail: '2nd 4:25' } }, ...extra, competitors: [
    { homeAway: 'home', score: '7', team: { displayName: home, color: '000000', alternateColor: 'aa0000' } },
    { homeAway: 'away', score: '3', team: { displayName: 'Away' } }] }]
});
const now = Date.parse('2026-12-26T18:00:00Z');
const hour = 3_600_000;

test('favorites lead, then live, upcoming and finished games', () => {
  const games = D.parseGames({ events: [
    game('done', 'post', 'A', now - 5 * hour), game('next', 'pre', 'B', now + 2 * hour), game('live', 'in', 'C', now - hour),
    game('mine', 'pre', 'San Francisco 49ers', now + 50 * hour), game('far', 'pre', 'D', now + 900 * hour)
  ] }, 'NFL');
  assert.deepEqual(D.orderGames(games, ['san francisco 49ers'], now).map((g) => g.id), ['NFL-mine', 'NFL-live', 'NFL-next', 'NFL-done']);
});

test('a game that has not started has no score, and black is not a team color', () => {
  const [g] = D.parseGames({ events: [game('1', 'pre', 'B', now)] }, 'NFL');
  assert.equal(g.home.score, '');
  assert.equal(g.home.color, '#aa0000');
});

test('national channels link to one official service each', () => {
  const b = (name, type) => ({ type: { shortName: 'TV' }, market: { type }, media: { shortName: name } });
  const [g] = D.parseGames({ events: [game('1', 'in', 'B', now, { geoBroadcasts: [b('ESPN', 'National'), b('ABC', 'National'), b('Netflix', 'National'), b('CBS', 'Home')] })] }, 'NFL');
  assert.deepEqual(D.services(g).map((s) => s.label), ['ESPN', 'Netflix']);
});

test('add-on links are accepted in every usual form', () => {
  assert.equal(D.manifestUrl('stremio://a.example/x/manifest.json'), 'https://a.example/x/manifest.json');
  assert.equal(D.manifestUrl(' a.example/x/ '), 'https://a.example/x/manifest.json');
  assert.equal(D.manifestUrl('https://a.example/manifest.json?key=1'), 'https://a.example/manifest.json?key=1');
  assert.throws(() => D.manifestUrl(''));
});

test('add-on requests keep the address and its options', () => {
  assert.equal(D.resourceUrl('https://a.example/x/manifest.json?key=1', 'stream', 'series', 'tt1:1:2'), 'https://a.example/x/stream/series/tt1%3A1%3A2.json?key=1');
  assert.equal(D.resourceUrl('https://a.example/manifest.json', 'catalog', 'movie', 'top', 'search=a%20b'), 'https://a.example/catalog/movie/top/search=a%20b.json');
});

test('manifests say what they support', () => {
  const m = D.parseManifest({ id: 'a', name: 'A', types: ['movie'], idPrefixes: ['tt'], resources: ['stream', { name: 'meta', types: ['tv'], idPrefixes: [] }],
    catalogs: [{ type: 'movie', id: 'top' }, { type: 'movie', id: 'find', extra: [{ name: 'search', isRequired: true }] }] });
  assert.ok(D.supports(m, 'stream', 'movie', 'tt1'));
  assert.ok(!D.supports(m, 'stream', 'movie', 'kitsu:1'));
  assert.ok(D.supports(m, 'meta', 'tv', 'anything'));
  assert.deepEqual(m.catalogs.map((c) => [c.browse, c.search]), [[true, false], [false, true]]);
  assert.throws(() => D.parseManifest({ hello: 1 }));
});

test('streams are sorted into videos, links and torrents', () => {
  const kinds = D.parseStreams({ streams: [{ url: 'https://a/v.mp4' }, { externalUrl: 'https://b' }, { ytId: 'abcdefghijk' }, { infoHash: 'f' }, { url: 'javascript:alert(1)' }, null] }, 'A').map((s) => s.kind);
  assert.deepEqual(kinds, ['video', 'link', 'link', 'torrent']);
});

test('SRT subtitles become WebVTT', () => {
  assert.equal(D.toVtt('1\r\n00:00:01,500 --> 00:00:02,000\r\nHi, you'), 'WEBVTT\n\n1\n00:00:01.500 --> 00:00:02.000\nHi, you');
});
