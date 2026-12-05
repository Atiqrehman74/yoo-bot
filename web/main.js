// yoo.bot site: wires the header, the reveal cascade, the OS zoom-out and the 3D bust together, plus the
// sign-in dialog. The 3D parts load on their own (dynamic import), so the page still works, minus the bust,
// if WebGL or the CDN isn't available.
import { initHeader } from './lib/header.js';
import { squircles } from './lib/squircle.js';
import { initReveal } from './lib/reveal.js';
import { addVeil } from './lib/veil.js';
import { initScroll } from './lib/scroll.js';
import { initFrame } from './lib/frame.js';

const html = document.documentElement;
const $ = (s) => document.querySelector(s);

// 1. Chrome and text screens.
const header = initHeader('[data-header]');
squircles();
initReveal();

// 2. The stage and the bottom veil.
const stage = $('[data-stage]');
const title = $('.hero__title');
addVeil(document.body);

// 3. Scroll choreography of the bust.
const os = $('[data-screen="os"]');
const scroll = initScroll({ os, memory: $('[data-screen="memory"]'), agents: $('[data-screen="agents"]') });

// 4. The OS zoom-out. It talks to the bust through this bridge, because the bust may load later (or never).
let cloud = null;
let cursor = null;
let box = { s: 1, tx: 0, ty: 0 };
let framed = false;
const bridge = {
  get stageBox() { return box; },
  set stageBox(v) { box = v; if (cloud) cloud.stageBox = v; },
  get framed() { return framed; },
  set framed(v) { framed = v; if (cloud) cloud.framed = v; },
  // One render per frame: once the bust's own loop exists, just wake it.
  render() { if (cursor) cursor.wake(); else cloud?.render(); },
};
initFrame({ section: os, stage, cloud: bridge, head: '[data-frame-head]', header });

// 6. The hero title: sized so its ink spans the window 24px off each edge, with a soft window cut where the head stands.
const FIT_PX = 100;
// On phones the title's font size is also capped by the window height (each line is .86 of it).
const TITLE_VH = 0.105;
let titleBox = { left: 0, top: 0, height: 0 };
let lastMask = '';
function fitTitle() {
  if (!title) return;
  const phone = matchMedia('(max-width: 767px)').matches;
  const lines = phone ? [...title.children].map((s) => s.textContent) : [title.textContent.replace(/\s+/g, ' ')];
  const ctx = document.createElement('canvas').getContext('2d');
  ctx.font = `400 ${FIT_PX}px "Geist Pixel Square"`;
  const widest = Math.max(...lines.map((l) => ctx.measureText(l.trim().toUpperCase()).width));
  let fs = widest > 0 ? (FIT_PX * (innerWidth - 48)) / widest : 0;
  if (phone) fs = Math.min(fs, innerHeight * TITLE_VH);
  if (fs > 0) title.style.setProperty('--hero-fs', `${fs.toFixed(2)}px`);
  measureTitle();
}
function measureTitle() {
  if (!title) return;
  titleBox = { left: title.offsetLeft, top: title.offsetTop, height: title.offsetHeight };
  placeMask();
}
function placeMask() {
  if (!cloud?.points || !title || html.classList.contains('is-hero-out')) return;
  const ndc = cloud.headNdc;
  const x = Math.round(((ndc.x + 1) / 2) * innerWidth - titleBox.left);
  const y = Math.round(((1 - ndc.y) / 2) * innerHeight - (titleBox.top - titleBox.height / 2));
  const rx = Math.round((cloud.headPx.x * 0.5) / 0.64);
  const ry = Math.round((cloud.headPx.y * 0.5 * 1.08) / 0.64);
  const key = `${x}|${y}|${rx}|${ry}`;
  if (key === lastMask) return;
  lastMask = key;
  title.style.setProperty('--hx', `${x}px`);
  title.style.setProperty('--hy', `${y}px`);
  title.style.setProperty('--hrx', `${rx}px`);
  title.style.setProperty('--hry', `${ry}px`);
}
document.fonts?.load(`400 ${FIT_PX}px "Geist Pixel Square"`).then(() => { fitTitle(); refit(); }, fitTitle);
fitTitle();
new ResizeObserver(() => { fitTitle(); refit(); }).observe(document.body);

// On phones the bust would sink behind the note card, so it gets its own slot: from just under the two title
// lines (which sit under the header) down to the card, where its cut-off base tucks behind the glass. The
// shoulders may run off the sides so the head isn't tiny on a narrow screen.
const NOTE_OVERLAP = 36; // px of the bust's base hidden behind the card
const TITLE_GAP = 20;    // px between the header and the title
const PHONE_WIDE = 1.75;
const phone = () => matchMedia('(max-width: 767px)').matches;
function heroSlot() {
  const note = $('.hero__note');
  if (!phone() || !note || !title) return null;
  const hd = header?.el;
  const hdBottom = hd ? hd.offsetTop + hd.offsetHeight : 0;
  return {
    top: hdBottom + TITLE_GAP + title.offsetHeight + 4,
    bottom: note.offsetTop + NOTE_OVERLAP,
    wide: PHONE_WIDE,
  };
}
function refit() {
  if (!cloud?.points) return;
  cloud.fit();
  cursor?.wake();
}

// 5. The bust itself, then the pointer and scroll loop once the model is in.
async function start3D() {
  try {
    const [{ initCloud }, { initCursor }] = await Promise.all([import('./lib/cloud.js'), import('./lib/cursor.js')]);
    cloud = initCloud('[data-stage]');
    cloud.stageBox = box;
    cloud.framed = framed;
    cloud.onPlace = placeMask;
    cloud.onResize = measureTitle;
    cloud.heroSlot = heroSlot;
    await cloud.ready;
    cursor = initCursor(cloud, scroll);
    html.classList.add('has-bust');
    window.__site.cloud = cloud;
  } catch (err) {
    console.warn('yoo.bot: 3D bust is off.', err?.message || err);
    html.classList.add('no-webgl');
    cloud?.renderer?.domElement?.remove();
    cloud = null;
  }
}
start3D();

// 7. Handy for debugging, and ?at=0.5 jumps to that share of the page on load.
window.__site = { cloud, header };
const at = parseFloat(new URLSearchParams(location.search).get('at'));
if (!Number.isNaN(at)) {
  history.scrollRestoration = 'manual';
  requestAnimationFrame(() => scrollTo({ top: at * (document.documentElement.scrollHeight - innerHeight), behavior: 'instant' }));
}

// ---------- Sign-in dialog ----------
const modal = $('#loginModal');
let opener = null;
function openLogin() {
  if (!modal) return;
  opener = document.activeElement;
  modal.hidden = false;
  document.body.classList.add('is-modal');
  // Only jump into the email field with a mouse; on a phone that would pop the keyboard over the dialog.
  if (matchMedia('(hover: hover) and (pointer: fine)').matches) modal.querySelector('input[name=email]')?.focus({ preventScroll: true });
  else modal.querySelector('.modal__card')?.focus?.({ preventScroll: true });
}
function closeLogin() {
  if (!modal || modal.hidden) return;
  modal.hidden = true;
  document.body.classList.remove('is-modal');
  opener?.focus?.({ preventScroll: true });
}
$('#openLogin')?.addEventListener('click', openLogin);
modal?.querySelectorAll('[data-close]').forEach((el) => el.addEventListener('click', closeLogin));
document.addEventListener('keydown', (e) => { if (e.key === 'Escape') closeLogin(); });

document.querySelectorAll('.pw-toggle').forEach((btn) => {
  btn.addEventListener('click', () => {
    const input = btn.previousElementSibling;
    const show = input.type === 'password';
    input.type = show ? 'text' : 'password';
    btn.textContent = show ? 'Hide' : 'Show';
    btn.setAttribute('aria-label', show ? 'Hide password' : 'Show password');
  });
});

const year = $('#year');
if (year) year.textContent = String(new Date().getFullYear());

window.yooUI = { openLogin, closeLogin };
