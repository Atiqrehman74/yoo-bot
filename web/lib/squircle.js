// Smooth "squircle" corners, like Figma's corner smoothing at 60 %.
// Every element with data-sq gets a clip-path built from its own border-radius and size,
// rebuilt whenever it resizes. Plain CSS border-radius stays as the fallback without JS.
// The path follows the figma-squircle construction: per corner a cubic, an arc, and a cubic.

// How much the corners are smoothed (0 = plain rounded corner, 1 = maximum).
const SMOOTHING = 0.6;

const rad = (deg) => (deg * Math.PI) / 180;

function cornerParams(r, budget) {
  r = Math.min(r, budget);
  const smoothing = Math.max(0, Math.min(SMOOTHING, budget / r - 1));
  const p = Math.min((1 + smoothing) * r, budget);
  const arcMeasure = 90 * (1 - smoothing);
  const arc = Math.sin(rad(arcMeasure / 2)) * r * Math.SQRT2;
  const alpha = (90 - arcMeasure) / 2;
  const p3p4 = r * Math.tan(rad(alpha / 2));
  const beta = 45 * smoothing;
  const c = p3p4 * Math.cos(rad(beta));
  const d = c * Math.tan(rad(beta));
  const b = (p - arc - c - d) / 3;
  const a = 2 * b;
  return { a, b, c, d, p, arc, r };
}

const f = (n) => Math.round(n * 100) / 100;

export function squirclePath(w, h, radius) {
  if (radius <= 0 || w <= 0 || h <= 0) return `M0 0H${f(w)}V${f(h)}H0Z`;
  const { a, b, c, d, p, arc, r } = cornerParams(radius, Math.min(w, h) / 2);
  const R = f(r);
  return [
    `M${f(w - p)} 0`,
    `c${f(a)} 0 ${f(a + b)} 0 ${f(a + b + c)} ${f(d)}`,
    `a${R} ${R} 0 0 1 ${f(arc)} ${f(arc)}`,
    `c${f(d)} ${f(c)} ${f(d)} ${f(b + c)} ${f(d)} ${f(a + b + c)}`,
    `L${f(w)} ${f(h - p)}`,
    `c0 ${f(a)} 0 ${f(a + b)} ${f(-d)} ${f(a + b + c)}`,
    `a${R} ${R} 0 0 1 ${f(-arc)} ${f(arc)}`,
    `c${f(-c)} ${f(d)} ${f(-(b + c))} ${f(d)} ${f(-(a + b + c))} ${f(d)}`,
    `L${f(p)} ${f(h)}`,
    `c${f(-a)} 0 ${f(-(a + b))} 0 ${f(-(a + b + c))} ${f(-d)}`,
    `a${R} ${R} 0 0 1 ${f(-arc)} ${f(-arc)}`,
    `c${f(-d)} ${f(-c)} ${f(-d)} ${f(-(b + c))} ${f(-d)} ${f(-(a + b + c))}`,
    `L0 ${f(p)}`,
    `c0 ${f(-a)} 0 ${f(-(a + b))} ${f(d)} ${f(-(a + b + c))}`,
    `a${R} ${R} 0 0 1 ${f(arc)} ${f(-arc)}`,
    `c${f(c)} ${f(-d)} ${f(b + c)} ${f(-d)} ${f(a + b + c)} ${f(-d)}`,
    'Z',
  ].join('');
}

function apply(el, w, h) {
  const r = parseFloat(getComputedStyle(el).borderTopLeftRadius) || 0;
  if (r <= 0 || w <= 0 || h <= 0) { el.style.clipPath = ''; return; }
  el.style.clipPath = `path("${squirclePath(w, h, r)}")`;
}

export function squircles(root = document) {
  const ro = new ResizeObserver((entries) => {
    for (const e of entries) {
      const box = e.borderBoxSize?.[0];
      const w = box ? box.inlineSize : e.target.offsetWidth;
      const h = box ? box.blockSize : e.target.offsetHeight;
      apply(e.target, w, h);
    }
  });
  root.querySelectorAll('[data-sq]').forEach((el) => ro.observe(el, { box: 'border-box' }));
  return ro;
}
