// Turns the scroll position into a pose for the bust: centred in the hero and the OS frame,
// glides to the top-left for the privacy screen, bursts into dust and re-forms top-right for agents.

// Pose on the left screen (head target in NDC, scale, turns in radians).
const LEFT = { x: -0.66, y: 0.64, scale: 3.3, yaw: 0.48, pitch: 0.03, roll: -0.28 };
// Pose on the right screen: the mirror image.
const RIGHT = { x: 0.66, y: 0.64, scale: 3.3, yaw: -0.48, pitch: 0.03, roll: 0.28 };
// How far the bust sinks while the OS frame is showing (NDC).
const CENTER_DROP = 0.08;
// Scroll windows, in window heights around each section's top.
const OS_IN = [0.12, 0.8];
const OS_OUT = [2.2, 3.2];
const TO_LEFT = [-1, -0.2];
const WINDOW = [-0.6, 0.1];
// How much the cloud shrinks while it travels as dust.
const CONDENSE = 0.42;

const KEYS = ['x', 'y', 'scale', 'yaw', 'pitch', 'roll'];
const clamp = (v, a = 0, b = 1) => Math.min(b, Math.max(a, v));
const smooth = (a, b, v) => { const t = clamp((v - a) / (b - a)); return t * t * (3 - 2 * t); };

export function initScroll({ os, memory, agents }) {
  let tops = { os: 0, memory: 0, agents: 0 };
  let vh = innerHeight;

  function measure() {
    vh = innerHeight;
    const top = (el) => (el ? el.getBoundingClientRect().top + scrollY : 0);
    tops = { os: top(os), memory: top(memory), agents: top(agents) };
  }
  measure();
  new ResizeObserver(measure).observe(document.body);
  addEventListener('resize', measure);

  return {
    measure,
    get tops() { return tops; },
    at(y, heroY) {
      const around = (top, [a, b]) => smooth(top + a * vh, top + b * vh, y);
      const inOS = around(tops.os, OS_IN);
      const outOS = around(tops.os, OS_OUT);
      const toLeft = around(tops.memory, TO_LEFT);
      const u = clamp((y - (tops.agents + WINDOW[0] * vh)) / ((WINDOW[1] - WINDOW[0]) * vh));
      const side = smooth(0.3, 0.7, u);
      const scatter = smooth(0, 0.4, u) * (1 - smooth(0.6, 1, u));
      const centre = { x: 0, y: heroY - CENTER_DROP * inOS * (1 - outOS), scale: 1, yaw: 0, pitch: 0, roll: 0 };
      const pose = {};
      for (const k of KEYS) {
        const screen = LEFT[k] + (RIGHT[k] - LEFT[k]) * side;
        pose[k] = centre[k] + (screen - centre[k]) * toLeft;
      }
      pose.scale *= 1 - CONDENSE * scatter;
      return { pose, scatter, hero: 1 - inOS, dim: toLeft };
    },
  };
}
