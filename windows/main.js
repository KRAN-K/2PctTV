'use strict';
const { app, BrowserWindow, dialog, ipcMain, net, session, shell } = require('electron');
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const { pathToFileURL } = require('node:url');

if (process.env.TWOPCT_USER_DATA) app.setPath('userData', process.env.TWOPCT_USER_DATA);
if (!app.requestSingleInstanceLock()) app.quit();

const MAX_BYTES = 12_000_000;
const UI = pathToFileURL(path.join(__dirname, 'ui', 'index.html')).href;
let window;
/** Extra request headers an add-on asked for, used only while its stream plays. */
let playbackHeaders = null;

const isWeb = (url) => { try { return ['http:', 'https:'].includes(new URL(url).protocol); } catch { return false; } };

function createWindow() {
  window = new BrowserWindow({
    width: 1280, height: 800, minWidth: 760, minHeight: 520,
    backgroundColor: '#000000', autoHideMenuBar: true, title: '2%TV',
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false }
  });
  window.removeMenu();
  // The app shows only its own page. Links go to the normal browser.
  window.webContents.setWindowOpenHandler(({ url }) => { if (isWeb(url)) shell.openExternal(url); return { action: 'deny' }; });
  window.webContents.on('will-navigate', (event, url) => { if (url !== UI) event.preventDefault(); });
  window.loadURL(UI);
}

function setUpMediaRequests() {
  const filter = { urls: ['http://*/*', 'https://*/*'] };
  const fromPlayer = (d) => window && d.webContentsId === window.webContents.id && d.resourceType !== 'image';
  session.defaultSession.webRequest.onBeforeSendHeaders(filter, (details, done) => {
    const headers = { ...details.requestHeaders };
    if (playbackHeaders && fromPlayer(details)) {
      for (const [name, value] of Object.entries(playbackHeaders)) {
        for (const key of Object.keys(headers)) if (key.toLowerCase() === name.toLowerCase()) delete headers[key];
        headers[name] = value;
      }
    }
    done({ requestHeaders: headers });
  });
  // Video servers rarely expect a web page to read them, and the player counts as one.
  session.defaultSession.webRequest.onHeadersReceived(filter, (details, done) => {
    if (!fromPlayer(details)) return done({});
    const headers = { ...details.responseHeaders };
    for (const key of Object.keys(headers)) if (key.toLowerCase().startsWith('access-control-')) delete headers[key];
    headers['Access-Control-Allow-Origin'] = ['*'];
    headers['Access-Control-Allow-Headers'] = ['*'];
    done({ responseHeaders: headers });
  });
  session.defaultSession.setPermissionRequestHandler((_, permission, done) => done(permission === 'fullscreen'));
}

async function fetchText(url) {
  if (!isWeb(url)) throw new Error('Only http and https addresses work.');
  const response = await net.fetch(url, { signal: AbortSignal.timeout(20_000), credentials: 'omit' });
  if (!response.ok) throw new Error(`The server answered ${response.status}.`);
  const parts = [];
  let size = 0;
  for await (const chunk of response.body) {
    size += chunk.length;
    if (size > MAX_BYTES) throw new Error('The answer was too large.');
    parts.push(chunk);
  }
  return Buffer.concat(parts).toString('utf8');
}

const vlcPath = () => [process.env.ProgramFiles, process.env['ProgramFiles(x86)'], process.env.ProgramW6432]
  .filter(Boolean).map((dir) => path.join(dir, 'VideoLAN', 'VLC', 'vlc.exe')).find((file) => fs.existsSync(file));

/** Every request must come from the app's own page. */
const handle = (name, run) => ipcMain.handle(name, (event, ...args) => {
  if (event.senderFrame?.url !== UI) throw new Error('Refused.');
  return run(...args);
});

handle('fetch-text', async (url) => {
  try { return { text: await fetchText(String(url)) }; } catch (error) {
    return { error: error.name === 'TimeoutError' ? 'The server took too long to answer.' : error.message };
  }
});
handle('playback-headers', (headers) => {
  const safe = Object.entries(headers || {}).filter(([k, v]) => /^[A-Za-z0-9-]+$/.test(k) && typeof v === 'string' && !/[\r\n]/.test(v));
  playbackHeaders = safe.length ? Object.fromEntries(safe) : null;
});
handle('open-link', (url) => { if (isWeb(url)) return shell.openExternal(url); });
handle('has-vlc', () => Boolean(vlcPath()));
handle('open-in-vlc', (url, headers) => {
  const vlc = vlcPath();
  if (!vlc || !(isWeb(url) || String(url).startsWith('file:'))) return false;
  const find = (name) => Object.entries(headers || {}).find(([key]) => key.toLowerCase() === name)?.[1];
  const args = [];
  if (find('user-agent')) args.push(`--http-user-agent=${find('user-agent')}`);
  if (find('referer')) args.push(`--http-referrer=${find('referer')}`);
  spawn(vlc, [...args, '--', new URL(url).href], { detached: true, stdio: 'ignore' }).unref();
  return true;
});
handle('pick-video', async () => {
  const result = await dialog.showOpenDialog(window, {
    properties: ['openFile'], filters: [{ name: 'Video', extensions: ['mp4', 'm4v', 'webm', 'mkv', 'mov', 'ogv', 'mp3', 'm4a'] }]
  });
  const file = result.filePaths[0];
  return file ? { url: pathToFileURL(file).href, name: path.basename(file) } : null;
});

app.on('second-instance', () => { if (window) { if (window.isMinimized()) window.restore(); window.focus(); } });
app.on('window-all-closed', () => app.quit());
app.whenReady().then(() => { setUpMediaRequests(); createWindow(); });
