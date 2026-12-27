'use strict';
/** Drives the real app against a small local add-on, then checks what a person would see. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { spawn } = require('node:child_process');
const { chromium } = require('playwright');
const { fakeAccounts } = require('./fake-accounts.js');

const shots = process.env.SCREENSHOT_DIR;
const media = path.join(__dirname, 'media');
const seen = {};
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(req.url);
  const base = `http://127.0.0.1:${server.address().port}`;
  const json = (value) => { res.setHeader('content-type', 'application/json'); res.end(JSON.stringify(value)); };
  const metas = [{ id: 'tt1', type: 'movie', name: 'Test Movie' }, { id: 'tt2', type: 'series', name: '<img src=x onerror=alert(1)>' }];
  if (url === '/manifest.json') return json({ id: 't', name: 'Test add-on', description: 'For testing', types: ['movie', 'series'], resources: ['catalog', 'meta', 'stream', 'subtitles'],
    catalogs: [{ type: 'movie', id: 'top', name: 'Popular', extra: [{ name: 'search' }] }] });
  if (url.startsWith('/catalog/')) return json({ metas: url.includes('search=') ? metas.slice(0, 1) : metas });
  if (url === '/meta/movie/tt1.json') return json({ meta: { ...metas[0], description: 'A film.' } });
  if (url === '/meta/series/tt2.json') return json({ meta: { ...metas[1], videos: [{ id: 'tt2:1:1', season: 1, episode: 1, title: 'Pilot' }] } });
  if (url.startsWith('/stream/')) return json({ streams: [{ name: 'Good', url: `${base}/v.webm`, behaviorHints: { proxyHeaders: { request: { Referer: 'https://ref.example/' } } } },
    { name: 'Live', url: `${base}/v.m3u8` }, { name: 'Broken', url: `${base}/missing.mp4` }, { infoHash: 'x' }] });
  if (url.startsWith('/subtitles/')) return json({ subtitles: [{ id: '1', lang: 'eng', url: `${base}/s.srt` }] });
  if (url === '/s.srt') return res.end('1\n00:00:00,000 --> 00:00:09,000\nHello there');
  const file = path.join(media, path.basename(url));
  if (fs.existsSync(file)) { seen[path.basename(url)] = req.headers.referer; return fs.createReadStream(file).pipe(res); }
  res.statusCode = 404; res.end();
});

(async () => {
  await new Promise((done) => server.listen(0, '127.0.0.1', done));
  const manifest = `http://127.0.0.1:${server.address().port}/manifest.json`;
  const accounts = await fakeAccounts();
  const userData = fs.mkdtempSync(path.join(os.tmpdir(), 'twopct-'));
  /** Starts the app as an ordinary program. Only its window is driven, so nothing holds up its exit. */
  const launch = async () => {
    const port = await new Promise((done) => {
      const probe = http.createServer().listen(0, '127.0.0.1', () => { const { port: free } = probe.address(); probe.close(() => done(free)); });
    });
    const args = [`--remote-debugging-port=${port}`];
    if (process.platform === 'linux') args.push('--no-sandbox');
    if (!process.env.APP_EXE) args.push(path.join(__dirname, '..'));
    const child = spawn(process.env.APP_EXE || require('electron'), args, { env: { ...process.env, TWOPCT_USER_DATA: userData, TWOPCT_TEST_ACCOUNTS: JSON.stringify(testAccounts) }, stdio: 'ignore' });
    const exited = new Promise((done) => child.once('exit', done));
    for (let tries = 0; ; tries += 1) {
      try {
        const browser = await chromium.connectOverCDP(`http://127.0.0.1:${port}`);
        const context = browser.contexts()[0];
        const window = context.pages()[0] || await context.waitForEvent('page');
        return { child, exited, window };
      } catch (error) {
        if (tries > 60) throw error;
        await new Promise((done) => setTimeout(done, 250));
      }
    }
  };
  let testAccounts = {};
  const closeApp = async () => {
    // The app must exit by itself when its window closes, and keep what was saved.
    await app.window.evaluate(() => { setTimeout(() => window.close(), 100); });
    await Promise.race([app.exited, new Promise((_, fail) => { setTimeout(() => fail(new Error('The app kept running after its window closed.')), 10_000).unref(); })]);
  };
  let app = await launch();
  try {
    let win = app.window;
    const errors = [];
    win.on('pageerror', (e) => errors.push(e.message));
    const shot = async (name) => { if (shots) await win.screenshot({ path: path.join(shots, `win-${name}.png`) }); };

    const toggle = win.locator('#sportsToggle');
    await toggle.waitFor();
    assert.equal(await toggle.getAttribute('aria-expanded'), 'false', 'sports starts closed');

    await win.getByRole('button', { name: 'Add-ons', exact: true }).click();
    await win.getByLabel('Add-on link').fill('https://127.0.0.1:1/manifest.json');
    await win.getByRole('button', { name: 'Install add-on' }).click();
    await win.locator('p.error').first().waitFor();
    await win.getByLabel('Add-on link').fill(manifest);
    await win.getByRole('button', { name: 'Install add-on' }).click();
    await win.getByText('Test add-on is installed.').waitFor();
    await shot('addons');

    await win.getByRole('button', { name: 'Home', exact: true }).click();
    await win.getByRole('button', { name: 'Test Movie' }).waitFor();
    // The built-in catalog is a real online service, so check it only where the network is open.
    if (process.env.CI) await win.getByRole('heading', { name: /· Shows$/ }).first().waitFor();
    await toggle.click();
    await win.waitForTimeout(3000);
    await shot('home');
    await win.getByLabel('Search movies and shows').fill('test');
    await win.getByLabel('Search movies and shows').press('Enter');
    await win.getByRole('button', { name: 'Test Movie' }).click();
    await win.getByRole('button', { name: 'Add to My List' }).click();
    await win.getByRole('button', { name: 'Watch', exact: true }).click();
    await win.getByText('1 torrent source left out').waitFor();
    {
      for (const name of ['Good', 'Live']) {
        await win.getByRole('button', { name }).click();
        await win.waitForFunction(() => document.querySelector('#video').currentTime > 0.5, null, { timeout: 15_000 });
        if (name === 'Good') {
          await win.locator('#subtitles').selectOption('0');
          await win.waitForFunction(() => document.querySelector('#video').textTracks[0]?.activeCues?.length === 1);
          await shot('player');
        }
        assert.ok(await win.evaluate(() => document.querySelector('#page').inert), 'the page behind the player is out of reach');
        await win.locator('#closePlayer').click();
      }
      assert.equal(seen['v.webm'], 'https://ref.example/', 'the stream gets the header its add-on asked for');
      assert.notEqual(seen['v.m3u8'], 'https://ref.example/', 'the next stream does not');
    }
    await win.getByRole('button', { name: 'Broken' }).click();
    await win.getByText('This video can’t be played here').waitFor();
    await win.keyboard.press('Escape');
    assert.ok(await win.locator('#player').isHidden());

    if (!process.env.OFFLINE) {
      await win.getByRole('button', { name: 'Sports', exact: true }).first().click();
      await win.locator('.game').first().waitFor();
      await shot('sports');
      await win.locator('.game').first().click();
      await win.getByRole('button', { name: /^Follow/ }).first().click();
      await shot('game');
      await win.getByRole('button', { name: /^Unfollow/ }).waitFor();
    }
    // Sign-in, with a stand-in for Google and Trakt.
    await win.getByRole('button', { name: 'Account', exact: true }).click();
    const google = win.getByRole('region', { name: 'Google' });
    await google.waitFor();
    await shot('account-setup');
    assert.deepEqual(errors, []);

    await closeApp();
    app = await launch();
    win = app.window;
    await win.getByRole('button', { name: 'My List' }).click();
    await win.getByRole('button', { name: 'Test Movie' }).waitFor();

    testAccounts = accounts.config;
    await closeApp();
    app = await launch();
    win = app.window;
    win.on('pageerror', (e) => errors.push(e.message));
    await win.getByRole('button', { name: 'Account', exact: true }).click();
    const googleBox = win.getByRole('region', { name: 'Google' });
    const traktBox = win.getByRole('region', { name: 'Trakt' });
    await traktBox.getByRole('button', { name: 'Sign in with Trakt' }).click();
    await traktBox.getByText('AB12CD34').waitFor();
    if (shots) await win.screenshot({ path: path.join(shots, 'win-trakt.png') });
    accounts.db.approve = true;
    await traktBox.getByText('Signed in as traktfan').waitFor();
    await googleBox.getByRole('button', { name: 'Sign in with Google' }).click();
    // Where a browser is installed it finishes the sign-in by itself; otherwise do its part here.
    await googleBox.getByText('Your browser has opened').or(googleBox.getByText('Signed in as')).waitFor();
    if (process.platform === 'linux') {
      const challenge = await win.evaluate(() => desktop.startSignIn('google').then((a) => a.value.url));
      const finished = win.evaluate(() => desktop.waitForSignIn());
      await fetch(challenge);
      assert.equal((await finished).error, undefined);
      await win.getByRole('button', { name: 'Home', exact: true }).click();
      await win.getByRole('button', { name: 'Account', exact: true }).click();
    }
    await googleBox.getByText('Signed in as Test Fan (fan@example.com)').waitFor();
    await googleBox.getByRole('button', { name: 'Sync now' }).click();
    await win.getByText('Everything is up to date.').waitFor();
    assert.deepEqual(accounts.db.watchlist.map((r) => r.media_id), ['tt1'], 'My List reaches the cloud');
    assert.equal(accounts.db.trakt[0].movie.ids.imdb, 'tt1', 'My List reaches Trakt');
    if (shots) await win.screenshot({ path: path.join(shots, 'win-account.png') });
    if (process.platform === 'win32') {
      await closeApp();
      const files = fs.readdirSync(userData).filter((f) => ['accounts', 'sign-in-setup'].includes(f)).map((f) => fs.readFileSync(path.join(userData, f), 'latin1')).join('');
      assert.ok(files.length > 0 && !files.includes('g-refresh') && !files.includes('t-refresh'), 'sign-ins are stored encrypted');
      app = await launch();
      win = app.window;
      await win.getByRole('button', { name: 'Account', exact: true }).click();
      await win.getByText('Signed in as Test Fan').waitFor();
      await win.getByRole('region', { name: 'Google' }).getByRole('button', { name: 'Sign out' }).click();
      await win.getByRole('button', { name: 'Sign in with Google' }).waitFor();
    }
    assert.deepEqual(errors, []);
    console.log('App test passed.');
  } finally { app.child.kill(); }
  process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
