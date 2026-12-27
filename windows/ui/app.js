'use strict';
const $ = (selector) => document.querySelector(selector);
const page = $('#page');
const video = $('#video');

/** Builds an element. Text is always set as text, so nothing from the internet can run as code. */
function el(tag, props = {}, ...children) {
  const node = document.createElement(tag);
  for (const [key, value] of Object.entries(props)) {
    if (value === undefined || value === null) continue;
    if (key.startsWith('on')) node.addEventListener(key.slice(2), value);
    else if (key === 'team') node.style.setProperty('--team', value);
    else if (key in node) node[key] = value;
    else node.setAttribute(key, value);
  }
  node.append(...children.flat().filter((c) => c !== null && c !== undefined && c !== false));
  return node;
}
const image = (src) => (src ? el('img', { src, alt: '', loading: 'lazy', onerror: (e) => e.target.remove() }) : null);
const button = (label, onclick, className = '') => el('button', { onclick, className }, label);

const store = {
  get(key, fallback) { try { return JSON.parse(localStorage.getItem(key)) ?? fallback; } catch { return fallback; } },
  set(key, value) { localStorage.setItem(key, JSON.stringify(value)); }
};
const DEFAULT_ADDONS = ['https://v3-cinemeta.strem.io/manifest.json', 'https://opensubtitles-v3.strem.io/manifest.json'];
let addons = store.get('addons', DEFAULT_ADDONS.map((url) => ({ url, manifest: null })));
let favorites = store.get('favorites', []);
let library = store.get('library', null) || Data.oldLibrary(store.get('list', []), store.get('watching', []));

async function getText(url) {
  const answer = await desktop.fetchText(url);
  if (answer.error) throw new Error(answer.error);
  return answer.text;
}
async function getJson(url) {
  const body = await getText(url);
  try { return JSON.parse(body); } catch { throw new Error('The server sent something unexpected.'); }
}

// ---- Saved titles and syncing ----
let account = {};
let syncProblem = '';
let syncTimer = null;
function saveLibrary(syncSoon = true) {
  store.set('library', library);
  if (!syncSoon || !(account.google || account.trakt)) return;
  clearTimeout(syncTimer);
  syncTimer = setTimeout(syncNow, 3000);
}
async function syncNow() {
  clearTimeout(syncTimer);
  if (!account.google && !account.trakt) return;
  const answer = await desktop.sync(library);
  account = await desktop.accountStatus();
  syncProblem = answer.error || answer.value.errors.join(' ');
  if (answer.value) {
    // Anything changed here while syncing is newer, so it wins.
    library = answer.value.replace ? answer.value.library : Data.mergeLibrary(answer.value.library, library);
    saveLibrary(false);
  }
}

// ---- Moving between pages ----
let current = null;
const history = [];
let leave = [];
/** Shows a page. Its draw function gets a check that says whether the page is still showing. */
function show(draw, name = null, back = false) {
  if (current && !back) history.push({ ...current, scroll: scrollY });
  leave.forEach((stop) => stop());
  leave = [];
  current = { draw, name };
  for (const tab of document.querySelectorAll('[data-page]')) {
    if (tab.dataset.page === name) tab.setAttribute('aria-current', 'page'); else tab.removeAttribute('aria-current');
  }
  page.replaceChildren();
  const mine = current;
  draw(() => current === mine);
  scrollTo(0, 0);
  page.focus({ preventScroll: true });
}
function goBack() {
  const last = history.pop();
  if (last) { show(last.draw, last.name, true); scrollTo(0, last.scroll); }
}
const refresh = () => { const at = scrollY; show(current.draw, current.name, true); scrollTo(0, at); };
const backButton = () => button('Back', goBack);

// ---- Sports ----
let games = [];
let gamesError = '';
async function loadGames() {
  const answers = await Promise.allSettled(Data.LEAGUES.map(async (l) => Data.parseGames(await getJson(`${Data.ESPN}/${l.path}/scoreboard`), l.label)));
  const good = answers.filter((a) => a.status === 'fulfilled');
  gamesError = good.length ? '' : 'Scores could not be loaded. Check your internet connection.';
  if (good.length) games = good.flatMap((a) => a.value);
}
/** Loads scores now and every minute while the page is open. */
function watchGames(active, draw) {
  const update = async () => { await loadGames(); if (active()) draw(); };
  update();
  const timer = setInterval(update, 60_000);
  leave.push(() => clearInterval(timer));
}

function gameCard(game) {
  const team = (t) => el('div', { className: 'team', team: t.color }, image(t.logo), t.short, el('b', {}, t.score));
  return el('button', { className: 'game', onclick: () => show((a) => gamePage(a, game.id, game)) },
    el('div', { className: 'top' }, el('span', { className: game.state === 'live' ? 'live' : '' }, game.state === 'live' ? `LIVE ${game.detail}` : Data.gameTime(game)), game.league),
    team(game.away), team(game.home));
}

function sportsStrip(active) {
  let open = false; // Always starts closed.
  const row = el('div', { className: 'row', hidden: true });
  const summary = el('span', { className: 'soft' }, 'Loading scores…');
  const toggle = el('button', { className: 'sportsToggle', id: 'sportsToggle', 'aria-expanded': 'false', onclick: () => {
    open = !open;
    row.hidden = !open;
    toggle.setAttribute('aria-expanded', String(open));
    arrow.textContent = open ? 'Hide' : 'Show';
  } });
  const arrow = el('span', {}, 'Show');
  toggle.append(el('strong', {}, 'Sports'), summary, arrow);
  watchGames(active, () => {
    const shown = Data.orderGames(games, favorites).slice(0, 24);
    const live = shown.filter((g) => g.state === 'live').length;
    summary.textContent = gamesError || (live ? `${live} live now` : `${shown.length} games`);
    const at = row.scrollLeft;
    const kept = [...row.children].indexOf(document.activeElement);
    row.replaceChildren(...shown.map(gameCard));
    row.scrollLeft = at;
    row.children[kept]?.focus({ preventScroll: true });
  });
  if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
    const timer = setInterval(() => {
      if (!open || row.matches(':hover, :focus-within')) return;
      const end = row.scrollLeft + row.clientWidth >= row.scrollWidth - 4;
      row.scrollTo({ left: end ? 0 : row.scrollLeft + 284, behavior: 'smooth' });
    }, 4000);
    leave.push(() => clearInterval(timer));
  }
  return el('section', {}, toggle, row);
}

let league = 'All';
function sportsPage(active) {
  const body = el('div', {}, el('p', { className: 'soft' }, 'Loading scores…'));
  const picker = el('div', { className: 'actions' });
  const draw = () => {
    picker.replaceChildren(...['All', ...Data.LEAGUES.map((l) => l.label)].map((name) =>
      el('button', { className: name === league ? 'main' : '', 'aria-pressed': String(name === league), onclick: () => { league = name; draw(); } }, name)));
    const shown = Data.orderGames(games, favorites).filter((g) => league === 'All' || g.league === league);
    if (gamesError) return body.replaceChildren(el('p', { className: 'error' }, gamesError));
    const groups = [['Your teams', (g) => Data.isFavorite(g, favorites)], ['Live', (g) => g.state === 'live'], ['Upcoming', (g) => g.state === 'upcoming'], ['Finished', (g) => g.state === 'final']];
    const used = new Set();
    body.replaceChildren(...groups.flatMap(([title, match]) => {
      const some = shown.filter((g) => !used.has(g.id) && match(g));
      some.forEach((g) => used.add(g.id));
      return some.length ? [el('h2', {}, title), el('div', { className: 'games' }, some.map(gameCard))] : [];
    }));
    if (!shown.length) body.replaceChildren(el('p', { className: 'soft' }, 'No games this week.'));
  };
  page.append(el('h1', {}, 'Sports'), picker, body);
  watchGames(active, draw);
}

function gamePage(active, id, first) {
  const box = el('div');
  page.append(backButton(), box);
  const draw = () => {
    const game = games.find((g) => g.id === id) || first;
    const follow = (team) => {
      const on = favorites.some((n) => n.toLowerCase() === team.name.toLowerCase());
      return button(on ? `Unfollow ${team.short}` : `Follow ${team.short}`, () => {
        favorites = on ? favorites.filter((n) => n.toLowerCase() !== team.name.toLowerCase()) : [...favorites, team.name];
        store.set('favorites', favorites);
        draw();
      });
    };
    const services = Data.services(game);
    box.replaceChildren(...[
      el('h1', { style: 'margin-top:18px' }, game.name),
      el('p', { className: 'soft' }, `${game.league} · ${game.state === 'live' ? 'Live · ' : ''}${Data.gameTime(game)}`),
      game.home.score && el('p', { style: 'font-size:22px' }, `${game.away.short} ${game.away.score}, ${game.home.short} ${game.home.score}`),
      game.channels.length ? el('p', {}, `On ${game.channels.map((c) => c.name).join(', ')}`) : null,
      services.length ? el('div', { className: 'actions' }, services.map((s) => button(`Watch on ${s.label}`, () => desktop.openLink(s.url), 'main'))) : null,
      services.length ? el('p', { className: 'soft' }, 'Opens in your browser. The service may need a subscription.') : null,
      el('div', { className: 'actions' }, follow(game.away), follow(game.home))
    ].filter(Boolean));
  };
  draw();
  watchGames(active, draw);
}

// ---- Movies and shows ----
const saveAddons = () => store.set('addons', addons);
async function loadManifests() {
  await Promise.all(addons.filter((a) => !a.manifest).map(async (addon) => {
    try { addon.manifest = Data.parseManifest(await getJson(addon.url)); addon.error = ''; } catch (error) { addon.error = error.message; }
  }));
  saveAddons();
}
const ready = () => addons.filter((a) => a.manifest);
const small = ({ id, type, name, poster, year }) => ({ id, type, name, poster, year });

function poster(item, onclick) {
  return el('button', { className: 'poster', title: item.name, onclick: onclick || (() => show((a) => titlePage(a, item))) },
    el('div', { className: 'art' }, image(item.poster) || item.name), el('span', {}, item.label || item.name));
}
/** Adds one row per catalog in a fixed order, filling each as its answer arrives. */
function catalogRows(active, target, extra = '') {
  const wanted = ready().flatMap((a) => a.manifest.catalogs.filter((c) => (extra ? c.search && c.searchOnly : c.browse)).map((c) => ({ a, c }))).slice(0, 30);
  return Promise.all(wanted.map(async ({ a, c }) => {
    const slot = el('section');
    target.append(slot);
    try {
      const items = Data.parseMetas(await getJson(Data.resourceUrl(a.url, 'catalog', c.type, c.id, extra))).map((m) => ({ ...m, type: m.type || c.type }));
      if (!active() || !items.length) return 0;
      const kind = { movie: 'Movies', series: 'Shows' }[c.type] || c.type;
      slot.append(el('h2', {}, `${c.name} · ${kind}`), el('div', { className: 'row' }, items.slice(0, 40).map((i) => poster(i))));
      return items.length;
    } catch { return -1; }
  }));
}

async function homePage(active) {
  page.append(sportsStrip(active));
  const watching = Data.shown(library.watch).slice(0, 20);
  if (watching.length) {
    page.append(el('h2', {}, 'Continue watching'), el('div', { className: 'row' }, watching.map((w) =>
      poster({ ...w.item, label: w.label }, () => show((a) => (w.video ? streamsPage(a, w.item, w.video, w.label) : titlePage(a, w.item)))))));
  }
  const rows = el('div');
  const note = el('p', { className: 'soft', style: 'margin-top:24px' }, 'Loading movies and shows…');
  page.append(note, rows);
  await loadManifests();
  const counts = await catalogRows(active, rows);
  if (counts.some((n) => n > 0)) note.remove();
  else note.textContent = 'No movies or shows could be loaded. Check your internet connection and your add-ons.';
}

async function searchPage(active, query) {
  const rows = el('div');
  const note = el('p', { className: 'soft' }, 'Searching…');
  page.append(el('h1', {}, `Results for “${query}”`), note, rows);
  await loadManifests();
  const counts = await catalogRows(active, rows, `search=${encodeURIComponent(query)}`);
  if (counts.some((n) => n > 0)) note.remove();
  else note.textContent = counts.length && counts.every((n) => n < 0) ? 'Search is not working right now. Check your internet connection.' : 'Nothing found.';
}

function listPage() {
  const myList = Data.shown(library.list).map((r) => r.item);
  page.append(el('h1', {}, 'My List'), myList.length ? el('div', { className: 'grid' }, myList.map((i) => poster(i)))
    : el('p', { className: 'soft' }, 'Nothing saved yet. Open a movie or show and choose Add to My List.'));
}

async function titlePage(active, item) {
  const box = el('div', {}, el('p', { className: 'soft' }, 'Loading…'));
  page.append(backButton(), box);
  await loadManifests();
  let meta = { ...item, episodes: [], genres: [] };
  for (const addon of ready().filter((a) => Data.supports(a.manifest, 'meta', item.type, item.id))) {
    try { meta = Data.parseMeta(await getJson(Data.resourceUrl(addon.url, 'meta', item.type, item.id)), item); break; } catch { /* The next add-on may know it. */ }
  }
  if (!active()) return;
  const save = button('', () => {
    library.list[item.id] = { item: small(meta), at: Date.now(), gone: saved() };
    saveLibrary();
    label();
  });
  const saved = () => Boolean(library.list[item.id] && !library.list[item.id].gone);
  const label = () => { save.textContent = saved() ? 'Remove from My List' : 'Add to My List'; };
  label();
  const isShow = meta.type === 'series' && meta.episodes.length;
  const facts = [meta.year, meta.runtime, meta.rating && `IMDb ${meta.rating}`, ...meta.genres].filter(Boolean).join(' · ');
  const right = el('div', {}, el('h1', {}, meta.name), el('p', { className: 'soft' }, facts), el('p', {}, meta.description),
    el('div', { className: 'actions' }, !isShow && button('Watch', () => show((a) => streamsPage(a, small(meta), meta.defaultVideo || meta.episodes[0]?.id || meta.id, meta.name)), 'main'), save));
  box.replaceChildren(el('div', { className: 'detail', style: 'margin-top:18px' }, image(meta.poster), right));
  if (!isShow) return;
  const seasons = [...new Set(meta.episodes.map((e) => e.season))].sort((a, b) => (a || 999) - (b || 999)); // Specials last.
  const episodes = el('div');
  const pick = el('select', { 'aria-label': 'Season', onchange: () => draw() }, seasons.map((s) => el('option', { value: s }, s ? `Season ${s}` : 'Specials')));
  const draw = () => episodes.replaceChildren(...meta.episodes.filter((e) => e.season === Number(pick.value)).map((e) => {
    const later = e.released > Date.now();
    const name = `${meta.name} S${e.season} E${e.episode}`;
    return el('button', { className: 'item', disabled: later, onclick: () => show((a) => streamsPage(a, small(meta), e.id, name)) },
      el('div', {}, `${e.episode}. ${e.name || 'Episode'}`), later && el('span', { className: 'soft' }, new Date(e.released).toLocaleDateString()));
  }));
  right.append(pick, el('div', { style: 'height:12px' }), episodes);
  draw();
}

async function streamsPage(active, item, videoId, label) {
  const results = el('div');
  const note = el('p', { className: 'soft' }, 'Looking for sources…');
  page.append(backButton(), el('h1', { style: 'margin-top:18px' }, label), note, results);
  await loadManifests();
  const sources = ready().filter((a) => Data.supports(a.manifest, 'stream', item.type, videoId));
  if (!sources.length) {
    note.textContent = 'None of your add-ons play this title. The built-in ones only supply information and subtitles.';
    results.append(button('Manage add-ons', () => show(addonsPage, 'addons'), 'main'));
    return;
  }
  let count = 0;
  let torrents = 0;
  await Promise.all(sources.map(async (addon) => {
    try {
      const streams = Data.parseStreams(await getJson(Data.resourceUrl(addon.url, 'stream', item.type, videoId)), addon.manifest.name);
      if (!active()) return;
      torrents += streams.filter((s) => s.kind === 'torrent').length;
      for (const s of streams.filter((x) => x.kind !== 'torrent')) {
        count += 1;
        results.append(el('button', { className: 'item', onclick: () => (s.kind === 'link' ? desktop.openLink(s.url) : play({ ...s, title: label, item, video: videoId })) },
          el('div', {}, el('strong', {}, s.title), s.detail ? `\n${s.detail}` : ''), el('span', { className: 'soft' }, s.kind === 'link' ? 'Opens in browser' : addon.manifest.name)));
      }
    } catch (error) { if (active()) results.append(el('p', { className: 'error' }, `${addon.manifest.name}: ${error.message}`)); }
  }));
  const skipped = torrents ? ` ${torrents} torrent source${torrents === 1 ? '' : 's'} left out, because the Windows app does not play torrents.` : '';
  note.textContent = (count ? 'Pick a source.' : 'No sources found.') + skipped;
}

// ---- Add-ons ----
async function addonsPage(active) {
  const input = el('input', { placeholder: 'https://addon.example.com/manifest.json', 'aria-label': 'Add-on link', spellcheck: false });
  const status = el('p', { role: 'status' });
  const add = el('button', { className: 'main', type: 'submit' }, 'Install add-on');
  const list = el('div');
  const form = el('form', { className: 'inline', onsubmit: async (event) => {
    event.preventDefault();
    add.disabled = true;
    status.className = 'soft';
    status.textContent = 'Installing…';
    try {
      const url = Data.manifestUrl(input.value);
      if (addons.some((a) => a.url === url)) throw new Error('That add-on is already installed.');
      const manifest = Data.parseManifest(await getJson(url));
      if (manifest.needsSetup) throw new Error(`${manifest.name} must be set up on its own web page first. Then paste the link it gives you.`);
      addons.push({ url, manifest });
      saveAddons();
      input.value = '';
      status.textContent = `${manifest.name} is installed.`;
      draw();
    } catch (error) { status.className = 'error'; status.textContent = error.message; }
    add.disabled = false;
  } }, input, add);
  const draw = () => list.replaceChildren(...addons.map((a) => el('div', { className: 'item' }, image(a.manifest?.logo),
    el('div', {}, el('strong', {}, a.manifest?.name || a.url), el('div', { className: a.error ? 'error' : 'soft' }, a.manifest ? a.manifest.description : a.error || 'Loading…')),
    button('Remove', () => { addons = addons.filter((o) => o !== a); saveAddons(); draw(); }))));
  page.append(el('h1', {}, 'Add-ons'), el('p', { className: 'soft' }, 'Paste an add-on’s link to install it. Only add ones you trust and have the right to watch.'), form, status, el('h2', {}, 'Installed'), list);
  draw();
  await loadManifests();
  if (active()) draw();
}

function openPage() {
  const input = el('input', { placeholder: 'https://example.com/video.m3u8', 'aria-label': 'Video link', spellcheck: false });
  const status = el('p', { className: 'error', role: 'alert' });
  page.append(el('h1', {}, 'Open video'), el('p', { className: 'soft' }, 'Play a file on this PC or a direct video link.'),
    el('div', { className: 'actions' }, button('Choose a file', async () => { const file = await desktop.pickVideo(); if (file) play({ url: file.url, title: file.name }); }, 'main')),
    el('form', { className: 'inline', onsubmit: (event) => {
      event.preventDefault();
      const url = input.value.trim();
      status.textContent = /^https?:\/\/./i.test(url) ? '' : 'Enter a link that starts with https:// or http://';
      if (!status.textContent) play({ url, title: url });
    } }, input, el('button', { type: 'submit' }, 'Play link')), status);
}

// ---- Account ----
const SERVICES = {
  google: {
    name: 'Google', about: 'Keeps My List and Continue watching the same on every PC and Android device where you sign in to 2%TV.',
    fields: ['Supabase project URL', 'Supabase publishable or anon key'],
    help: 'Google sign-in needs the Supabase project that 2%TV uses for cloud sync. Both values are in Supabase under Project Settings, API. Also add http://127.0.0.1:47825/signed-in under Authentication, URL Configuration, Redirect URLs.'
  },
  trakt: {
    name: 'Trakt', about: 'Shares My List with your Trakt watchlist, and records what you watch.',
    fields: ['Trakt Client ID', 'Trakt Client secret'],
    help: 'Create a free app at trakt.tv/oauth/applications. For the redirect address, enter urn:ietf:wg:oauth:2.0:oob. Then copy its Client ID and Client secret here.'
  }
};
async function accountPage(active) {
  const boxes = { google: el('section', { className: 'service', 'aria-label': 'Google' }), trakt: el('section', { className: 'service', 'aria-label': 'Trakt' }) };
  const note = el('p', { role: 'status', className: 'soft' });
  page.append(el('h1', {}, 'Account'), boxes.google, boxes.trakt, note);
  leave.push(() => desktop.cancelSignIn());
  const showNote = () => { note.className = syncProblem ? 'error' : 'soft'; note.textContent = syncProblem || (account.google || account.trakt ? 'Everything is up to date.' : ''); };
  const syncHere = async () => { note.className = 'soft'; note.textContent = 'Syncing…'; await syncNow(); if (active()) { drawAll(); showNote(); } };

  function draw(service, error = '') {
    const { name, about, fields, help } = SERVICES[service];
    const signedIn = account[service];
    const parts = [el('h2', {}, name)];
    if (signedIn) {
      parts.push(el('p', {}, `Signed in as ${signedIn.name}${signedIn.email && signedIn.email !== signedIn.name ? ` (${signedIn.email})` : ''}`), el('div', { className: 'actions' }, button('Sync now', syncHere), button('Sign out', async () => {
        const answer = await desktop.signOut(service);
        if (answer.value) account = answer.value;
        syncProblem = '';
        if (active()) { drawAll(); showNote(); }
      })), el('p', { className: 'soft' }, 'Signing out leaves your saved titles on this PC.'));
    } else {
      const isReady = account[`${service}Ready`];
      const inputs = fields.map((label, i) => el('input', { type: i ? 'password' : 'text', spellcheck: false, autocomplete: 'off', 'aria-label': label }));
      const setup = el('form', { className: 'setup', onsubmit: async (event) => {
        event.preventDefault();
        const answer = await desktop.setUpSignIn(service, inputs[0].value, inputs[1].value);
        if (answer.value) account = answer.value;
        if (active()) draw(service, answer.error);
      } }, el('p', { className: 'soft' }, help), inputs.map((input, i) => el('label', {}, fields[i], input)), el('button', { type: 'submit' }, 'Save'));
      parts.push(el('p', { className: 'soft' }, about));
      if (isReady) parts.push(el('div', { className: 'actions' }, button(`Sign in with ${name}`, () => signIn(service), 'main')));
      parts.push(el('details', { open: !isReady }, el('summary', {}, isReady ? 'Use different settings' : `Set up ${name} sign-in first`), setup));
    }
    if (error) parts.push(el('p', { className: 'error', role: 'alert' }, error));
    boxes[service].replaceChildren(...parts);
  }
  const drawAll = () => { draw('google'); draw('trakt'); };

  async function signIn(service) {
    drawAll(); // Only one sign-in runs at a time.
    boxes[service].replaceChildren(el('h2', {}, SERVICES[service].name), el('p', { className: 'soft' }, 'Starting…'));
    const begun = await desktop.startSignIn(service);
    if (!active()) return;
    if (begun.error) return draw(service, begun.error);
    boxes[service].replaceChildren(...[el('h2', {}, SERVICES[service].name),
      service === 'google' ? el('p', {}, 'Your browser has opened. Sign in there, then come back here.') : el('p', {}, `Your browser has opened ${begun.value.url}. Enter this code there:`),
      service === 'trakt' && el('div', { className: 'code' }, begun.value.code),
      el('div', { className: 'actions' }, button('Open the page again', () => desktop.openLink(begun.value.url)), button('Cancel', () => desktop.cancelSignIn()))].filter(Boolean));
    const done = await desktop.waitForSignIn();
    if (done.value) account = done.value;
    if (!active()) { if (done.value) syncNow(); return; }
    draw(service, done.error === 'Sign-in cancelled.' ? '' : done.error);
    if (done.value) syncHere();
  }
  account = await desktop.accountStatus();
  if (active()) { drawAll(); showNote(); }
}

// ---- Player ----
/** Shows or hides the player, and keeps the keyboard out of the page behind it. */
function showPlayer(visible) {
  $('#player').hidden = !visible;
  page.inert = visible;
  $('header').inert = visible;
}
let hls = null;
let playing = null;
let subtitleUrls = [];
async function play(source) {
  stopVideo();
  const mine = playing = source;
  showPlayer(true);
  $('#playerTitle').textContent = source.title;
  $('#playerError').hidden = true;
  $('#closePlayer').focus();
  await desktop.setPlaybackHeaders(source.headers || null);
  if (playing !== mine) return;
  const last = source.item && library.watch[source.item.id];
  video.addEventListener('loadedmetadata', () => {
    if (playing !== mine || !last || last.gone || last.video !== source.video || !Number.isFinite(video.duration)) return;
    video.currentTime = last.time || (video.duration * (last.percent || 0)) / 100; // Trakt knows only the percentage.
  }, { once: true });
  if (/\.m3u8?($|[?#])/i.test(source.url)) startHls(); else video.src = source.url;
  loadSubtitles(mine);
}
function startHls() {
  hls = new Hls({ enableWorker: true });
  let retried = false;
  hls.on(Hls.Events.ERROR, (_, data) => {
    if (!data.fatal) return;
    if (data.type === Hls.ErrorTypes.MEDIA_ERROR && !retried) { retried = true; hls.recoverMediaError(); return; }
    hls.destroy();
    hls = null;
    playerFailed();
  });
  hls.loadSource(playing.url);
  hls.attachMedia(video);
}
async function playerFailed() {
  const source = playing;
  const vlc = await desktop.hasVlc();
  if (playing !== source || !source) return;
  $('#playerError').replaceChildren(el('h2', {}, 'This video can’t be played here'),
    el('p', {}, vlc ? 'The source may be offline, or in a format this app can’t play. VLC plays more formats.' : 'The source may be offline, or in a format this app can’t play. If you install VLC, you can open it there instead.'),
    el('div', { className: 'actions' }, vlc && button('Open in VLC', () => { desktop.openInVlc(source.url, source.headers); closePlayer(); }, 'main'), button('Back', closePlayer)));
  $('#playerError').hidden = false;
}
video.addEventListener('error', () => {
  if (!playing || hls || !video.getAttribute('src')) return;
  // Some live links hide that they are HLS, so try that once before giving up.
  if (/^http/.test(playing.url) && !playing.triedHls) { playing.triedHls = true; video.removeAttribute('src'); startHls(); } else playerFailed();
});

async function loadSubtitles(source) {
  const menu = $('#subtitles');
  menu.hidden = true;
  const found = [...(source.subtitles || [])];
  if (source.item) {
    await Promise.all(ready().filter((a) => Data.supports(a.manifest, 'subtitles', source.item.type, source.video)).map(async (a) => {
      try { found.push(...Data.parseSubtitles(await getJson(Data.resourceUrl(a.url, 'subtitles', source.item.type, source.video)))); } catch { /* Subtitles are optional. */ }
    }));
  }
  if (playing !== source || !found.length) return;
  const english = (s) => /^en/i.test(s.lang);
  found.sort((a, b) => english(b) - english(a) || a.lang.localeCompare(b.lang));
  menu.replaceChildren(el('option', { value: '' }, 'Subtitles off'), ...found.slice(0, 80).map((s, i) => el('option', { value: i }, `${s.lang.toUpperCase()} ${i + 1}`)));
  menu.hidden = false;
  menu.onchange = async () => {
    video.querySelectorAll('track').forEach((t) => t.remove());
    if (menu.value === '') return;
    const choice = menu.value;
    try {
      const body = Data.toVtt(await getText(found[Number(choice)].url));
      if (playing !== source || menu.value !== choice) return;
      const url = URL.createObjectURL(new Blob([body], { type: 'text/vtt' }));
      subtitleUrls.push(url);
      const track = el('track', { kind: 'subtitles', src: url, label: 'Subtitles' });
      video.append(track);
      track.track.mode = 'showing';
    } catch { if (menu.value === choice) menu.selectedOptions[0].textContent += ' (failed)'; }
  };
}

function saveProgress() {
  if (!playing?.item || !Number.isFinite(video.duration) || video.currentTime < 30) return;
  const last = library.watch[playing.item.id];
  if (last && last.video === playing.video && Math.abs(last.time - video.currentTime) < 1) return; // Paused.
  library.watch[playing.item.id] = {
    item: playing.item, video: playing.video, label: playing.title, time: video.currentTime, duration: video.duration, at: Date.now(), gone: video.currentTime >= video.duration * 0.93
  };
  saveLibrary(false);
}
const scrobble = (action) => {
  if (account.trakt && playing?.item && video.duration > 0 && Number.isFinite(video.duration)) desktop.scrobble(action, playing.video, (video.currentTime / video.duration) * 100);
};
video.addEventListener('playing', () => scrobble('start'));
video.addEventListener('pause', () => { if (!video.ended) scrobble('pause'); });
function stopVideo() {
  saveProgress();
  scrobble('stop');
  playing = null;
  hls?.destroy();
  hls = null;
  video.pause();
  video.querySelectorAll('track').forEach((t) => t.remove());
  subtitleUrls.forEach((url) => URL.revokeObjectURL(url));
  subtitleUrls = [];
  video.removeAttribute('src');
  video.load();
}
function closePlayer() {
  if (document.fullscreenElement) document.exitFullscreen();
  stopVideo();
  desktop.setPlaybackHeaders(null);
  showPlayer(false);
  saveLibrary();
  if (current.name === 'home') refresh(); else page.focus({ preventScroll: true });
}
setInterval(saveProgress, 10_000);
addEventListener('beforeunload', saveProgress);

// ---- Controls ----
$('#closePlayer').onclick = closePlayer;
const pages = { home: homePage, sports: sportsPage, list: listPage, addons: addonsPage, open: openPage, account: accountPage };
for (const tab of document.querySelectorAll('[data-page]')) tab.onclick = () => show(pages[tab.dataset.page], tab.dataset.page);
$('#search').onsubmit = (event) => {
  event.preventDefault();
  const query = $('#search input').value.trim();
  if (query) show((active) => searchPage(active, query));
};
addEventListener('keydown', (event) => {
  const open = !$('#player').hidden;
  if (event.key === 'Escape' || (event.altKey && event.key === 'ArrowLeft')) { if (open) closePlayer(); else goBack(); return; }
  if (!open || event.ctrlKey || event.altKey || /SELECT|BUTTON/.test(event.target.tagName) && event.key === ' ') return;
  if (event.key === 'f') { if (document.fullscreenElement) document.exitFullscreen(); else video.requestFullscreen(); }
  if (event.target === video || event.target.tagName === 'SELECT') return; // The video has its own keys.
  if (event.key === ' ') { event.preventDefault(); if (video.paused) video.play(); else video.pause(); }
  if (event.key === 'ArrowLeft') video.currentTime -= 10;
  if (event.key === 'ArrowRight') video.currentTime += 10;
});
show(homePage, 'home');
(async () => {
  store.set('library', library);
  account = await desktop.accountStatus();
  if (!account.google && !account.trakt) return;
  const before = JSON.stringify(Data.shown(library.watch));
  await syncNow();
  if (current.name === 'home' && $('#player').hidden && JSON.stringify(Data.shown(library.watch)) !== before) refresh();
})();
setInterval(syncNow, 15 * 60_000);
