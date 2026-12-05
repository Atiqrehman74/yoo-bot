// The text screens: blocks cascade in as they enter the window (and leave in the direction you scroll),
// bar charts and tick rows grow, numbers count up, and the column drifts a little with scroll (parallax).
import { reducedMotion } from './spring.js';

// Delay steps (ms) between cascaded parts: words, chips, everything else.
const STEP_WORD = 45;
const STEP_CHIP = 60;
const STEP_PART = 90;
// Count-up timing (ms).
const COUNT_DELAY = 250;
const COUNT_DUR = 1400;
// Parts that cascade, in DOM order.
const PARTS = '.screen__eyebrow, .screen__title .w, .screen__text, .chips > li, .panel__head, .panel__text, .stat, .bars, .ticks, .track, .legend, .panel__note, .waitlist, .steps > li';

const expoOut = (t) => (t >= 1 ? 1 : 1 - 2 ** (-10 * t));

function buildBars(el, key) {
  const sets = JSON.parse(el.dataset.bars);
  const name = key || Object.keys(sets).find((k) => k === el.dataset.range) || Object.keys(sets)[0];
  const set = sets[name];
  const plot = el.querySelector('.bars__plot');
  const axis = el.querySelector('.bars__axis');
  plot.classList.remove('is-grown');
  plot.innerHTML = set.values.map((v, j) => {
    const cls = j === set.now ? 'now' : j < set.now && v > 10 ? 'on' : '';
    return `<i class="${cls}" style="--h:${v};--j:${j}"></i>`;
  }).join('');
  axis.innerHTML = set.axis.map((a) => `<span${a === 'Now' ? ' class="is-now"' : ''}>${a}</span>`).join('');
  requestAnimationFrame(() => requestAnimationFrame(() => plot.classList.add('is-grown')));
}

function buildTicks(el) {
  const n = parseInt(el.dataset.ticks, 10) || 0;
  const on = parseInt(el.dataset.on, 10) || 0;
  el.innerHTML = Array.from({ length: n }, (_, j) => `<i class="${j < on ? 'on' : 'now'}" style="--j:${j}"></i>`).join('');
}

function splitTitle(title) {
  const label = title.textContent.replace(/\s+/g, ' ').trim();
  const walk = (node) => {
    [...node.childNodes].forEach((child) => {
      if (child.nodeType === 3) {
        const frag = document.createDocumentFragment();
        child.textContent.split(/(\s+)/).forEach((part) => {
          if (!part) return;
          if (/^\s+$/.test(part)) { frag.append(part); return; }
          const w = document.createElement('span');
          w.className = 'w';
          w.setAttribute('aria-hidden', 'true');
          w.textContent = part;
          frag.append(w);
        });
        child.replaceWith(frag);
      } else if (child.nodeType === 1) {
        walk(child);
      }
    });
  };
  walk(title);
  title.setAttribute('aria-label', label);
}

function count(el) {
  const to = parseFloat(el.dataset.count) || 0;
  const hm = el.dataset.format === 'hm';
  const fmt = (v) => {
    if (hm) { const m = Math.round(v); return `${Math.floor(m / 60)} h ${m % 60} m`; }
    return Math.round(v).toLocaleString('en-US');
  };
  cancelAnimationFrame(el._raf); clearTimeout(el._t);
  if (reducedMotion()) { el.textContent = fmt(to); return; }
  el.textContent = fmt(0);
  el._t = setTimeout(() => {
    const start = performance.now();
    const tick = (now) => {
      const t = Math.min(1, (now - start) / COUNT_DUR);
      el.textContent = fmt(to * expoOut(t));
      if (t < 1) el._raf = requestAnimationFrame(tick);
    };
    el._raf = requestAnimationFrame(tick);
  }, COUNT_DELAY);
}

export function initReveal() {
  document.querySelectorAll('[data-bars]').forEach((el) => buildBars(el));
  document.querySelectorAll('[data-ticks]').forEach(buildTicks);

  // Segmented Day / Week / Month control switches the bar data.
  document.querySelectorAll('.panel').forEach((panel) => {
    const bars = panel.querySelector('[data-bars]');
    panel.querySelectorAll('.seg__btn').forEach((btn) => {
      btn.addEventListener('click', () => {
        panel.querySelectorAll('.seg__btn').forEach((b) => {
          const on = b === btn;
          b.classList.toggle('is-on', on);
          b.setAttribute('aria-selected', String(on));
        });
        if (bars) { bars.dataset.range = btn.dataset.range; buildBars(bars, btn.dataset.range); }
      });
    });
  });

  document.querySelectorAll('.screen__title').forEach(splitTitle);

  const blocks = [...document.querySelectorAll('[data-reveal]')];
  blocks.forEach((block) => {
    let d = 0;
    if (block.classList.contains('panel')) {
      block.classList.add('rv', 'rv--panel');
      block.style.setProperty('--d', '0');
      d = 160;
    }
    let lastWasWord = false;
    block.querySelectorAll(PARTS).forEach((part) => {
      const word = part.classList.contains('w');
      if (lastWasWord && !word) d += 60;
      part.classList.add('rv');
      if (word) part.classList.add('rv--word');
      if (part.matches('.chips > li')) part.classList.add('rv--chip');
      part.style.setProperty('--d', String(d));
      d += word ? STEP_WORD : part.matches('.chips > li') ? STEP_CHIP : STEP_PART;
      lastWasWord = word;
    });
  });

  const io = new IntersectionObserver((entries) => {
    for (const e of entries) {
      const el = e.target;
      if (e.isIntersecting) {
        el.classList.add('is-in');
        el.removeAttribute('data-dir');
        el.querySelectorAll('[data-count]').forEach(count);
      } else if (el.classList.contains('is-in')) {
        const rootMid = (e.rootBounds?.top ?? 0) + (e.rootBounds?.height ?? innerHeight) / 2;
        el.dataset.dir = e.boundingClientRect.top < rootMid ? 'up' : 'down';
        el.classList.remove('is-in');
      }
    }
  }, { rootMargin: '-12% 0px -20% 0px' });
  blocks.forEach((b) => io.observe(b));

  // Parallax: [data-depth] blocks drift against the scroll a little.
  const deep = [...document.querySelectorAll('[data-depth]')].map((el) => ({ el, depth: parseFloat(el.dataset.depth) || 0, mid: 0 }));
  const measure = () => {
    deep.forEach((d) => {
      d.el.style.translate = '';
      const r = d.el.getBoundingClientRect();
      d.mid = r.top + scrollY + r.height / 2;
    });
    move();
  };
  let raf = 0;
  function move() {
    raf = 0;
    if (reducedMotion()) return;
    const view = scrollY + innerHeight / 2;
    deep.forEach((d) => {
      if (Math.abs(d.mid - view) > innerHeight * 1.5) return;
      d.el.style.translate = `0 ${(-(d.mid - view) * d.depth).toFixed(1)}px`;
    });
  }
  addEventListener('scroll', () => { if (!raf) raf = requestAnimationFrame(move); }, { passive: true });
  new ResizeObserver(measure).observe(document.body);
  measure();
}
