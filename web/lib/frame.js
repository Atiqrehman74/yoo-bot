// The OS section: while it's pinned, the whole dark screen zooms out into a rounded frame on a lavender
// ground, seven glass widgets fly in from "the camera", hold, then fly back out as the frame zooms back
// to full screen. Scrolling back plays it in reverse.
import { Spring, reducedMotion, finePointer } from './spring.js';

// Scroll lengths in window heights: zoom-in, hold, zoom-out, and the end of the effect.
const PIN_VH = 1.7;
const HOLD = 0.5;
const OUT_VH = 1;
const END = 3.2;
// The frame's final scale and corner radius (px as seen).
const FRAME_SCALE = 0.56;
const FRAME_RADIUS = 28;
// Widgets start this much bigger (nearer the eye), and take these shares of the zoom to land / leave.
const K0 = 3.6;
const LEN = 0.22;
const OUT_LEN = 0.45;
// Blur while flying, and how it eases with distance.
const FLY_BLUR = 44;
const BLUR_EASE = 0.55;
// Widgets turn into glass once they're nearer than this scale.
const GLASS_K = 1.5;
// Vertical share of the pointer drift for each widget, by DOM order.
const SWAY_Y = [1, 0.7, 1.15, 0.8, 1.2, 0.6, 0.9];
// Lavender ground colour of the frame, as RGB.
const GROUND = [232, 229, 239];

const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const seg = (v, [a, b]) => clamp((v - a) / (b - a));
const inOut = (t) => (t < 0.5 ? 4 * t * t * t : 1 - (-2 * t + 2) ** 3 / 2);
const outQuart = (t) => 1 - (1 - t) ** 4;
const expo = (t) => (t >= 1 ? 1 : 1 - 2 ** (-10 * t));
const smooth = (t) => t * t * (3 - 2 * t);

export function initFrame({ section, stage, cloud, head, header }) {
  if (!section || !stage) return null;
  const headEl = typeof head === 'string' ? document.querySelector(head) : head;
  const html = document.documentElement;
  const widgets = [...section.querySelectorAll('.ow')].map((el, i) => ({
    el,
    at: parseFloat(el.dataset.at) || 0.4,
    drift: parseFloat(el.dataset.drift) || 10,
    sway: SWAY_Y[i % SWAY_Y.length],
    cx: 0, cy: 0, outAt: 0,
    sx: null, sy: null,
    landed: false, last: '',
  }));
  const drifts = widgets.map((w) => w.drift);
  const minD = Math.min(...drifts), maxD = Math.max(...drifts);
  widgets.forEach((w) => {
    const k = 7 + (13 * (w.drift - minD)) / Math.max(1e-6, maxD - minD);
    const c = 2 * Math.sqrt(k) * 0.95;
    w.sx = new Spring({ k, c }); w.sy = new Spring({ k, c });
  });
  // Leaving order: the latest to arrive leaves first.
  [...widgets].sort((a, b) => b.at - a.at).forEach((w, i, arr) => {
    w.outAt = arr.length > 1 ? (i * (1 - OUT_LEN)) / (arr.length - 1) : 0;
  });

  const p = new Spring({ k: 26, c: 10 });
  const fdx = new Spring({ k: 16, c: 8 });
  const fdy = new Spring({ k: 16, c: 8 });
  let top = 0;
  let raf = 0;
  let last = 0;
  let heroOut = false;
  let framed = false;
  let lastHead = '';

  function measure() {
    top = section.getBoundingClientRect().top + scrollY;
    const W = innerWidth, H = innerHeight;
    widgets.forEach((w) => {
      w.cx = w.el.offsetLeft + w.el.offsetWidth / 2 - W / 2;
      w.cy = w.el.offsetTop + w.el.offsetHeight / 2 - H / 2;
    });
  }

  const raw = () => clamp((scrollY - top) / innerHeight, 0, END);

  function typeComposer(el, on) {
    const text = el.querySelector('.composer__text');
    if (!text) return;
    const typed = text.querySelector('[data-typed]');
    clearTimeout(text._t);
    if (!on) {
      typed.textContent = typed.dataset.placeholder || typed.textContent;
      text.classList.add('is-empty');
      return;
    }
    const full = text.dataset.type || '';
    if (reducedMotion()) { typed.textContent = full; text.classList.remove('is-empty'); return; }
    let i = 0;
    const next = () => {
      i++;
      typed.textContent = full.slice(0, i);
      text.classList.remove('is-empty');
      if (i < full.length) text._t = setTimeout(next, 34);
    };
    text._t = setTimeout(next, 350);
  }

  function land(w, on) {
    if (w.landed === on) return;
    w.landed = on;
    w.el.querySelector('.minibars')?.classList.toggle('is-grown', on);
    if (w.el.classList.contains('ow--composer')) typeComposer(w.el, on);
  }

  function draw(dt) {
    const s = raw();
    const rm = reducedMotion();
    p.t = s;
    let moving = false;
    if (rm) p.snap(s); else moving = p.step(dt) || moving;
    const x = p.x;

    // Hero leaves on the first scroll and comes back near the top (with a little hysteresis).
    if (!heroOut && s > 0.05) { heroOut = true; html.classList.add('is-hero-out'); }
    else if (heroOut && s <= 0.03) { heroOut = false; html.classList.remove('is-hero-out'); }

    const q = clamp(x / PIN_VH);
    const o = clamp((x - PIN_VH - HOLD) / OUT_VH);

    // Frame zoom.
    const k = inOut(seg(q, [0.06, 0.5])) * (1 - inOut(o));
    const scale = 1 - (1 - FRAME_SCALE) * k;
    const nowFramed = q > 0 && o < 1 && k > 0;
    if (nowFramed !== framed) { framed = nowFramed; stage.classList.toggle('is-framed', framed); }
    const dx = fdx.x * -4 * k, dy = fdy.x * -4 * k;
    if (framed) {
      stage.style.transform = `translate(${dx.toFixed(2)}px, ${dy.toFixed(2)}px) scale(${scale.toFixed(5)})`;
      stage.style.borderRadius = `${((FRAME_RADIUS * k) / scale).toFixed(2)}px`;
    } else {
      stage.style.transform = '';
      stage.style.borderRadius = '';
    }
    cloud.stageBox = framed ? { s: scale, tx: dx, ty: dy } : { s: 1, tx: 0, ty: 0 };
    cloud.framed = framed;

    // Lavender ground behind the frame.
    const g = seg(q, [0.1, 0.42]) * (1 - seg(o, [0.3, 0.9]));
    html.style.backgroundColor = g > 0 ? `rgb(${GROUND.map((c) => Math.round(c * g)).join(',')})` : '';
    header?.setLight(g > 0.5);

    // Headline inside the frame.
    if (headEl) {
      const e = outQuart(seg(q, [0.2, 0.44])) * (1 - smooth(seg(o, [0, 0.4])));
      const css = `${e.toFixed(3)}|${((1 - e) * 24).toFixed(2)}|${e > 0 && e < 1 ? ((1 - e) * 10).toFixed(2) : 0}`;
      if (css !== lastHead) {
        lastHead = css;
        headEl.style.opacity = e.toFixed(3);
        headEl.style.transform = `translateY(${((1 - e) * 24).toFixed(2)}px) scale(${(1 / FRAME_SCALE).toFixed(4)})`;
        headEl.style.filter = e > 0 && e < 1 ? `blur(${((1 - e) * 10).toFixed(2)}px)` : '';
      }
    }

    // Widgets.
    for (const w of widgets) {
      const t = seg(q, [w.at, w.at + LEN]);
      const tOut = seg(o, [w.outAt, w.outAt + OUT_LEN]);
      let e = expo(t), eOut = tOut ** 2.2;
      let opacity = smooth(clamp(t / 0.45)) * (1 - smooth(clamp((tOut - 0.3) / 0.7)));
      if (rm) { e = t > 0 ? 1 : 0; eOut = tOut >= 1 ? 1 : 0; opacity = t > 0 && tOut < 1 ? 1 : 0; }
      const kk = 1 + (K0 - 1) * ((1 - e) + eOut);
      const here = e * (1 - tOut);
      if (!rm) { moving = w.sx.step(dt) || moving; moving = w.sy.step(dt) || moving; }
      const X = w.cx * (kk - 1) + w.sx.x * w.drift * here;
      const Y = w.cy * (kk - 1) + w.sy.x * w.drift * w.sway * here;
      const flying = (t > 0 && t < 1) || (tOut > 0 && tOut < 1);
      const blur = flying && !rm ? FLY_BLUR * ((kk - 1) / (K0 - 1)) ** BLUR_EASE : 0;
      const glass = rm ? 1 : clamp((GLASS_K - kk) / (GLASS_K - 1));
      const css = `${opacity.toFixed(3)}|${X.toFixed(1)}|${Y.toFixed(1)}|${kk.toFixed(4)}|${blur.toFixed(1)}|${glass.toFixed(3)}`;
      if (css !== w.last) {
        w.last = css;
        const st = w.el.style;
        st.opacity = opacity.toFixed(3);
        st.transform = `translate(${X.toFixed(1)}px, ${Y.toFixed(1)}px) scale(${kk.toFixed(4)})`;
        st.filter = blur > 0.05 ? `blur(${blur.toFixed(1)}px)` : '';
        st.setProperty('--glass', glass.toFixed(3));
        st.setProperty('--solid', (1 - glass).toFixed(3));
        w.el.classList.toggle('has-glass', glass > 0);
      }
      land(w, t >= 1);
    }

    if (!rm) { moving = fdx.step(dt) || moving; moving = fdy.step(dt) || moving; }
    return moving;
  }

  function frame(now) {
    raf = 0;
    const dt = last ? Math.min((now - last) / 1000, 0.25) : 1 / 60;
    last = now;
    const moving = draw(dt);
    cloud.render?.();
    if (moving) wake(); else last = 0;
  }

  function wake() {
    if (!raf && !document.hidden) raf = requestAnimationFrame(frame);
  }

  addEventListener('scroll', wake, { passive: true });
  addEventListener('resize', () => { measure(); wake(); });
  new ResizeObserver(() => { measure(); wake(); }).observe(document.body);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) { last = 0; wake(); } });
  addEventListener('pointermove', (e) => {
    if (e.pointerType === 'touch' || reducedMotion() || !finePointer() || p.x <= 0) return;
    const nx = clamp((e.clientX / innerWidth) * 2 - 1, -1, 1);
    const ny = clamp((e.clientY / innerHeight) * 2 - 1, -1, 1);
    fdx.t = nx; fdy.t = ny;
    widgets.forEach((w) => { w.sx.t = nx; w.sy.t = ny; });
    wake();
  }, { passive: true });

  // Remember each typed line's placeholder so it can go back to it.
  section.querySelectorAll('[data-typed]').forEach((el) => { el.dataset.placeholder = el.textContent; });

  measure();
  p.snap(raw());
  draw(0);
  wake();
  return { wake, measure };
}
