// The floating glass header: a live clock (to the second) and the light state used over the lavender OS frame.

// Clock format: 24-hour time with seconds, the way the design shows it.
const FORMAT = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' });

export function initHeader(selector) {
  const el = document.querySelector(selector);
  if (!el) return null;
  const clock = el.querySelector('[data-clock]');
  const hm = el.querySelector('[data-hm]');
  const sec = el.querySelector('[data-s]');
  let lastHm = '';
  let timer = 0;

  function tick() {
    const now = new Date();
    const [h, m, s] = FORMAT.format(now).split(':');
    const nextHm = `${h}:${m}`;
    if (nextHm !== lastHm) { hm.textContent = nextHm; lastHm = nextHm; }
    sec.textContent = `:${s}`;
    clock.setAttribute('datetime', now.toISOString());
    clearTimeout(timer);
    timer = setTimeout(tick, 1000 - now.getMilliseconds() + 5);
  }
  if (clock && hm && sec) {
    tick();
    document.addEventListener('visibilitychange', () => { if (!document.hidden) tick(); });
  }

  return {
    el,
    setLight(on) { el.classList.toggle('is-light', on); },
  };
}
