import { Drive } from './lib/drive.js';
import { fillPage } from './lib/fill.js';
import { google, NeedsSignIn } from './lib/google.js';
import { Link } from './lib/link.js';
import qrcode from './lib/qrcode.mjs';
import { canFill, hostOf, sameSite } from './lib/site.js';
import { store } from './lib/store.js';

const POLL_MILLIS = 3000;
const link = new Link(store, new Drive(google));
const root = document.getElementById('app');
const t = (key, ...values) => chrome.i18n.getMessage(key, values.map(String));

// Em uma aba, a janela do Google pode abrir. No popup, ela tiraria o foco e o popup fecharia no meio.
const inTab = location.hash === '#tab';
document.body.classList.toggle('tab', inTab);
document.documentElement.lang = chrome.i18n.getUILanguage();

/** O que `Link.load` devolveu por último e onde a pessoa está. */
let view = { status: 'none' };
let page = { name: 'home' };
let query = '';
let notice = null;
/** A aba em que o popup foi aberto. */
let tab = null;

// --- Peças ---

/** Textos entram sempre como texto, nunca como HTML: nomes de sites vêm de fora. */
function h(tag, props = {}, ...children) {
  const element = Object.assign(document.createElement(tag), props);
  element.append(...children.flat().filter((child) => child != null && child !== false));
  return element;
}

const ICONS = {
  back: 'M5 12l14 0M5 12l6 6M5 12l6 -6',
  copy: 'M7 9.667a2.667 2.667 0 0 1 2.667 -2.667h8.666a2.667 2.667 0 0 1 2.667 2.667v8.666a2.667 2.667 0 0 1 -2.667 2.667h-8.666a2.667 2.667 0 0 1 -2.667 -2.667zM4.012 16.737a2.005 2.005 0 0 1 -1.012 -1.737v-10c0 -1.1 .9 -2 2 -2h10c.75 0 1.158 .385 1.5 1',
  show: 'M10 12a2 2 0 1 0 4 0a2 2 0 0 0 -4 0M21 12c-2.4 4 -5.4 6 -9 6c-3.6 0 -6.6 -2 -9 -6c2.4 -4 5.4 -6 9 -6c3.6 0 6.6 2 9 6',
  add: 'M12 5l0 14M5 12l14 0',
  edit: 'M4 20h4l10.5 -10.5a2.828 2.828 0 1 0 -4 -4l-10.5 10.5v4M13.5 6.5l4 4',
  more: 'M4 6l16 0M4 12l16 0M4 18l16 0',
};

function svg(path, viewBox, className) {
  const image = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
  image.setAttribute('viewBox', viewBox);
  if (className) image.setAttribute('class', className);
  const shape = document.createElementNS('http://www.w3.org/2000/svg', 'path');
  shape.setAttribute('d', path);
  image.append(shape);
  return image;
}

function iconButton(icon, label, onclick, main = false) {
  const image = svg(ICONS[icon], '0 0 24 24');
  for (const [name, value] of Object.entries({ width: 20, height: 20, fill: 'none', stroke: 'currentColor', 'stroke-width': 2, 'stroke-linecap': 'round', 'stroke-linejoin': 'round' })) {
    image.setAttribute(name, value);
  }
  return h('button', { className: `icon${main ? ' main' : ''}`, title: label, ariaLabel: label, onclick }, image);
}

const button = (text, onclick, className = '') => h('button', { onclick, className }, text);
const muted = (text) => h('p', { className: 'muted' }, text);
const note = (text, kind = '') => h('p', { className: `note ${kind}`, role: 'status' }, text);

function qrImage(text) {
  const code = qrcode(0, 'M');
  code.addData(text);
  code.make();
  const size = code.getModuleCount();
  let path = '';
  for (let y = 0; y < size; y++) for (let x = 0; x < size; x++) if (code.isDark(y, x)) path += `M${x} ${y}h1v1h-1z`;
  return svg(path, `0 0 ${size} ${size}`, 'qr');
}

// --- Ações ---

/** Mostra o que deu errado em vez de deixar o botão mudo. */
const act = (action) => async (event) => {
  const source = event?.currentTarget;
  if (source) source.disabled = true;
  try {
    notice = null;
    await action(event);
  } catch (error) {
    notice = { kind: 'error', text: problem(error) };
  }
  await refresh();
};

function problem(error) {
  if (error instanceof NeedsSignIn) return t('needsSignIn');
  if (error.status) return t('driveFailed', error.status);
  if (error instanceof TypeError || !navigator.onLine) return t('offline');
  return t('failed', error.message);
}

const openTab = () => chrome.tabs.create({ url: 'app.html#tab' }).then(() => window.close());

function computerName() {
  const system = navigator.userAgentData?.platform;
  return system ? `Chrome · ${system}` : 'Chrome';
}

const connect = act(async () => {
  if (!inTab) return openTab();
  await google.token(true);
  await link.pair(computerName());
});

const signIn = act(async () => {
  if (!inTab) return openTab();
  await google.token(true);
});

const askAgain = act(() => link.ask());

const copy = (text, message) => act(async () => {
  await navigator.clipboard.writeText(text);
  notice = { text: message };
});

const fill = (entry) => act(async () => {
  // A aba pode ter mudado de site desde que o popup abriu.
  const current = await chrome.tabs.get(tab.id);
  if (!canFill(current.url) || !sameSite(entry.site, current.url)) throw new Error(t('pageChanged'));
  const [{ result }] = await chrome.scripting.executeScript({
    target: { tabId: tab.id }, func: fillPage, args: [new URL(current.url).origin, entry.username, entry.password],
  });
  if (result === 'ok') return window.close();
  notice = { kind: 'warning', text: t(result === 'moved' ? 'pageChanged' : 'noLogin') };
});

const propose = (change) => act(async () => {
  page = { name: 'home' };
  await link.propose(change);
});

// --- Telas ---

function go(name, props = {}) {
  page = { name, ...props };
  notice = null;
  render();
  root.scrollTop = 0;
}

const header = (title, ...actions) => h('div', { className: 'row' }, h('h1', {}, title), ...actions);
const headerWithBack = (title, back, ...actions) =>
  h('div', { className: 'row' }, iconButton('back', t('back'), back), h('h1', {}, title), ...actions);

const screens = {
  none: () => [
    header('Guarda Senhas'),
    h('div', { className: 'center' }, h('p', {}, t('connectBody')), button(t('connect'), connect), muted(t('connectNeeds'))),
  ],
  pairing: () => [
    header(t('connect')),
    h('div', { className: 'center' },
      h('p', {}, t('scan')), qrImage(view.qr), h('p', {}, t('typeNumber')), h('div', { className: 'number' }, view.number),
      muted(t('waiting')), button(t('newCode'), connect, 'secondary')),
  ],
  asking: () => [
    header('Guarda Senhas'),
    h('div', { className: 'center' },
      h('p', {}, t('approve')), h('div', { className: 'number' }, view.number), muted(t('waiting')),
      button(t('askAgain'), askAgain, 'secondary'), button(t('connectAgain'), connect, 'secondary')),
  ],
  locked: () => [
    header('Guarda Senhas'),
    h('div', { className: 'center' },
      view.refused && note(t('refused'), 'warning'), h('p', {}, t('locked')), button(t('ask'), askAgain),
      button(t('connectAgain'), connect, 'secondary')),
  ],
  open: () => (pages[page.name] ?? pages.home)(),
};

const waitingFor = (entry) => view.changes.some((change) => (change.entry?.id ?? change.delete) === entry.id);
const matching = () => (tab && canFill(tab.url) ? view.entries.filter((entry) => sameSite(entry.site, tab.url)) : []);

function entryRow(entry, here) {
  const user = entry.username || hostOf(entry.site) || '';
  return h('div', { className: 'item' },
    h('button', { className: 'entry grow', onclick: () => go('details', { id: entry.id }) },
      h('span', { className: 'tile', ariaHidden: 'true' }, [...entry.title.trim()][0]?.toUpperCase() ?? '?'),
      h('span', { className: 'grow' }, h('div', { className: 'cut' }, entry.title), h('div', { className: 'cut muted' }, user))),
    here ? button(t('fill'), fill(entry)) : iconButton('copy', t('copyPassword'), copy(entry.password, t('passwordCopied'))));
}

function entryList() {
  const text = query.trim().toLowerCase();
  // Só pelo site, como no app: o mesmo e-mail costuma estar em quase todas as senhas.
  const found = view.entries
    .filter((entry) => [entry.title, hostOf(entry.site) ?? ''].some((field) => field.toLowerCase().includes(text)))
    .sort((a, b) => a.title.localeCompare(b.title) || a.username.localeCompare(b.username));
  const here = text ? [] : matching();
  return [
    here.length > 0 && h('p', { className: 'heading' }, t('thisSite')),
    h('div', {}, here.map((entry) => entryRow(entry, true))),
    here.length > 0 && h('p', { className: 'heading' }, t('all')),
    found.length ? h('div', {}, found.map((entry) => entryRow(entry, false))) : muted(t(view.entries.length ? 'nothingFound' : 'empty')),
  ].filter(Boolean);
}

const pages = {
  home() {
    const list = h('div', { className: 'list' }, entryList());
    const search = h('input', {
      type: 'search', placeholder: t('search'), ariaLabel: t('search'), value: query, id: 'search',
      oninput: () => {
        query = search.value;
        list.replaceChildren(...entryList());
      },
    });
    return [
      header(t('vault'), iconButton('add', t('add'), () => go('edit'), true), iconButton('more', t('thisPc'), () => go('settings'))),
      view.changes.length > 0 && note(t('changesWaiting', view.changes.length), 'warning'),
      search, list,
    ];
  },

  details() {
    const entry = view.entries.find(({ id }) => id === page.id);
    if (!entry) return pages.home();
    const secret = h('span', { className: 'grow secret' }, page.shown ? entry.password : '••••••••');
    const waiting = waitingFor(entry);
    return [
      headerWithBack(entry.title, () => go('home'), !waiting && iconButton('edit', t('edit'), () => go('edit', { entry }))),
      waiting && note(t('changeWaiting'), 'warning'),
      h('div', { className: 'panel' },
        h('div', { className: 'row' },
          h('div', { className: 'grow' }, muted(t('username')), h('div', { className: 'cut' }, entry.username || '—')),
          iconButton('copy', t('copyUsername'), copy(entry.username, t('usernameCopied')))),
        h('div', { className: 'row' },
          h('div', { className: 'grow' }, muted(t('password')), secret),
          iconButton('show', t('showPassword'), () => {
            page.shown = !page.shown;
            render();
          }),
          iconButton('copy', t('copyPassword'), copy(entry.password, t('passwordCopied'))))),
      entry.site && h('div', { className: 'panel' }, h('div', {}, muted(t('site')), h('div', { className: 'cut' }, entry.site))),
      entry.notes && h('div', { className: 'panel' }, h('div', {}, muted(t('notes')), h('div', { style: 'white-space: pre-wrap' }, entry.notes))),
      matching().includes(entry) && button(t('fill'), fill(entry)),
      !waiting && button(t('delete'), () => go('delete', { entry }), 'danger'),
    ];
  },

  edit() {
    const { entry } = page;
    const field = (name, label, type = 'text') => {
      const input = h(type === 'area' ? 'textarea' : 'input', { name, value: entry?.[name] ?? '', autocomplete: 'off', spellcheck: false });
      if (type !== 'area') input.type = type;
      return h('label', {}, label, input);
    };
    const form = h('form', {
      style: 'display: contents',
      onsubmit: (event) => {
        event.preventDefault();
        const typed = Object.fromEntries(new FormData(form));
        const now = Date.now();
        propose({
          entry: {
            id: entry?.id ?? crypto.randomUUID(), createdAt: entry?.createdAt ?? now, updatedAt: now, ...typed,
            title: typed.title.trim() || hostOf(typed.site) || typed.username,
          },
        })();
      },
    },
    field('title', t('name')), field('site', t('site')), field('username', t('username')), field('password', t('password'), 'password'),
    field('notes', t('notes'), 'area'), muted(t('needsApproval')), h('button', {}, t('sendToPhone')));
    if (!entry && tab && canFill(tab.url)) form.elements.site.value = new URL(tab.url).origin;
    form.elements.password.required = true;
    return [headerWithBack(t(entry ? 'edit' : 'add'), () => (entry ? go('details', { id: entry.id }) : go('home'))), form];
  },

  delete: () => [
    headerWithBack(t('deleteTitle', page.entry.title), () => go('details', { id: page.entry.id })),
    h('p', {}, t('needsApproval')), button(t('delete'), propose({ delete: page.entry.id }), 'danger'),
  ],

  settings: () => [
    headerWithBack(t('thisPc'), () => go('home')),
    h('p', {}, t('trustedUntil', new Date(view.expiresAt).toLocaleDateString(chrome.i18n.getUILanguage(), { dateStyle: 'long' }))),
    muted(t('thisPcBody')),
    button(t('disconnect'), act(async () => {
      page = { name: 'home' };
      await link.disconnect();
    }), 'danger'),
  ],
};

function render() {
  const content = [
    notice && note(notice.text, notice.kind),
    notice?.signIn && button(t('signIn'), signIn),
    ...screens[view.status](),
  ].filter(Boolean);
  // Uma atualização não pode tirar a pessoa do campo de busca.
  const searching = document.activeElement?.id === 'search';
  const { scrollTop } = root;
  root.replaceChildren(...content);
  root.scrollTop = scrollTop;
  if (searching || (!inTab && view.status === 'open' && page.name === 'home')) document.getElementById('search')?.focus();
}

async function refresh() {
  view = await link.load();
  render();
}

/** O celular não tem como chamar a extensão: ela olha o Drive enquanto está aberta. */
async function poll() {
  const before = JSON.stringify(view);
  try {
    const { removed, refusedChanges } = await link.poll();
    if (notice?.fromPoll) notice = null;
    if (removed) notice = { kind: 'warning', text: t('removed') };
    if (refusedChanges) notice = { kind: 'warning', text: t('changesRefused', refusedChanges) };
  } catch (error) {
    notice = { kind: 'error', text: problem(error), signIn: error instanceof NeedsSignIn, fromPoll: true };
  }
  view = await link.load();
  // Quem está no meio de uma edição não pode perder o que digitou.
  const isEditing = view.status === 'open' && page.name === 'edit';
  if (!isEditing && (notice || JSON.stringify(view) !== before)) render();
  setTimeout(poll, POLL_MILLIS);
}

if (!inTab) [tab] = await chrome.tabs.query({ active: true, currentWindow: true });
await refresh();
poll();
