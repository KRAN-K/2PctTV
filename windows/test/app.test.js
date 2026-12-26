'use strict';
/** Drives the real app against a small local add-on, then checks what a person would see. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const { _electron } = require('playwright');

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
  const userData = fs.mkdtempSync(path.join(os.tmpdir(), 'twopct-'));
  const launch = () => _electron.launch({
    ...(process.env.APP_EXE ? { executablePath: process.env.APP_EXE, args: [] } : { executablePath: require('electron'), args: [...(process.platform === 'linux' ? ['--no-sandbox'] : []), path.join(__dirname, '..')] }),
    env: { ...process.env, TWOPCT_USER_DATA: userData }
  });
  let app = await launch();
  try {
    let win = await app.firstWindow();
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
    assert.deepEqual(errors, []);

    // Close the window as a person would. The app must shut down by itself, or it could not be opened again.
    // Its process is then ended here, because Node can wait forever for the test tool's debugger to let go.
    const quit = new Promise((done, fail) => {
      app.process().stderr.on('data', (text) => { if (String(text).includes('TEST: quit')) done(); });
      setTimeout(() => fail(new Error('The app kept running after its window closed.')), 10_000).unref();
    });
    await app.evaluate(({ app: electronApp, BrowserWindow, session }) => {
      session.defaultSession.flushStorageData();
      electronApp.on('quit', () => process.stderr.write('TEST: quit\n'));
      setTimeout(() => BrowserWindow.getAllWindows()[0].close(), 500);
    });
    await quit;
    if (app.process().exitCode === null) {
      const ended = new Promise((done) => app.process().once('exit', done));
      app.process().kill('SIGKILL');
      await ended;
    }
    app = await launch();
    win = await app.firstWindow();
    await win.getByRole('button', { name: 'My List' }).click();
    await win.getByRole('button', { name: 'Test Movie' }).waitFor();
    console.log('App test passed.');
  } finally { app.process().kill(); }
  process.exit(0);
})().catch((error) => { console.error(error); process.exit(1); });
