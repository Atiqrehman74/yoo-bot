// The soft bottom edge: a fixed strip of six stacked backdrop blurs (0.75 px up to 24 px),
// each masked to its own band, so content fades into a progressive blur as it leaves the screen.

// Blur radius of each layer, from lightest (top) to heaviest (bottom).
const BLURS = [0.75, 1.5, 3, 6, 12, 24];

export function addVeil(parent = document.body) {
  const veil = document.createElement('div');
  veil.className = 'veil';
  veil.setAttribute('aria-hidden', 'true');
  const n = BLURS.length;
  const pct = (v) => `${Math.min(100, (v / n) * 100).toFixed(2)}%`;
  BLURS.forEach((b, i) => {
    const layer = document.createElement('i');
    const end = i + 3 > n ? '#000' : 'transparent';
    const mask = `linear-gradient(to bottom, transparent ${pct(i)}, #000 ${pct(i + 1)}, #000 ${pct(i + 2)}, ${end} ${pct(i + 3)})`;
    layer.style.backdropFilter = layer.style.webkitBackdropFilter = `blur(${b}px)`;
    layer.style.maskImage = layer.style.webkitMaskImage = mask;
    veil.append(layer);
  });
  parent.append(veil);
  return veil;
}
