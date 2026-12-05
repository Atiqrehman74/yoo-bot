// The "liquid" pointer effect: a small GPU simulation that pushes the points around the cursor,
// swirls them with curl noise, leaves a fading "ink" trail that tints them, and springs them home.
// Created lazily on the first real pointer move or touch, so a visitor who never touches it never pays for it.
import * as THREE from 'three';
import { GPUComputationRenderer } from 'three/addons/misc/GPUComputationRenderer.js';

// Extra room around the bust (model units) where the wake field still reaches.
const MARGIN = 0.15;
// How quickly the eased pointer follows the real one (share per 60 fps frame).
const FOLLOW = 0.22;
// Presence fades in at this rate and out at the slower one (per 60 fps frame).
const PRESENCE_IN = 0.1;
const PRESENCE_OUT = 0.035;
// A pointer that hasn't moved for this long counts as gone.
const IDLE_MS = 1500;
// Frames the simulation keeps running after the pointer is gone, so points settle home.
const TAIL_FRAMES = 270;

const FLOW = /* glsl */`
  uniform vec2 uMouse;
  uniform vec2 uVel;
  uniform vec2 uOrigin;
  uniform vec2 uSpan;
  uniform float uPresence;
  uniform float uUnits;
  uniform float uDecay;
  uniform float uInkDecay;
  uniform float uRadius;
  uniform float uInkRadius;

  void main() {
    vec2 uv = gl_FragCoord.xy / resolution.xy;
    vec2 texel = 1. / resolution.xy;
    vec2 suv = uv - texture2D(flow, uv).xy * texel * 2.5;
    vec4 c = texture2D(flow, suv) * .52 + .12 * (
      texture2D(flow, suv + vec2(texel.x, 0.)) + texture2D(flow, suv - vec2(texel.x, 0.)) +
      texture2D(flow, suv + vec2(0., texel.y)) + texture2D(flow, suv - vec2(0., texel.y)));
    vec2 v = c.xy;
    float p = c.z;
    vec2 d = (uOrigin + uv * uSpan - uMouse) / uUnits;
    float f = exp(-dot(d, d) / (uRadius * uRadius)) * uPresence;
    v += uVel * f * .22;
    p = max(p, f * clamp(length(uVel) * 2.5, 0., 1.));
    v *= uDecay; p *= uDecay;
    v = sign(v) * max(abs(v) - 1.2 / 127., 0.);
    p = max(p - 1.2 / 255., 0.);
    float ink = max(max(c.w * uInkDecay - .002, 0.), exp(-dot(d, d) / (uInkRadius * uInkRadius)) * uPresence);
    gl_FragColor = vec4(clamp(v, -1., 1.), p, ink);
  }
`;

const SIM = /* glsl */`
  uniform sampler2D home;
  uniform vec2 uMouse;
  uniform vec2 uOrigin;
  uniform vec2 uSpan;
  uniform float uPresence;
  uniform float uUnits;
  uniform float uDt;
  uniform float uTime;
  uniform float uRadius;
  uniform float uStrength;
  uniform float uSpread;
  uniform float uTurb;
  uniform float uReturn;

  float hash(vec2 p) { p = fract(p * vec2(123.34, 456.21)); p += dot(p, p + 45.32); return fract(p.x * p.y); }
  float noise(vec2 p) {
    vec2 i = floor(p); vec2 f = fract(p);
    vec2 u = f * f * f * (f * (f * 6. - 15.) + 10.);
    float a = hash(i), b = hash(i + vec2(1., 0.)), c = hash(i + vec2(0., 1.)), d = hash(i + vec2(1., 1.));
    return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
  }
  vec2 curl(vec2 p) {
    float e = .35;
    float n1 = noise(p + vec2(0., e)), n2 = noise(p - vec2(0., e));
    float n3 = noise(p + vec2(e, 0.)), n4 = noise(p - vec2(e, 0.));
    return vec2(n1 - n2, -(n3 - n4)) / (2. * e);
  }

  void main() {
    vec2 uv = gl_FragCoord.xy / resolution.xy;
    vec4 hm = texture2D(home, uv);
    if (hm.w <= 0.) { gl_FragColor = vec4(0.); return; }
    vec4 s = texture2D(state, uv);
    vec2 off = s.xy;
    vec2 vel = s.zw;
    float sd = hm.z;
    float light = .45 + sd * 1.1;

    vec2 p = hm.xy / uUnits + off;
    vec4 fl = texture2D(flow, clamp((hm.xy + off * uUnits - uOrigin) / uSpan, 0., 1.));
    vec2 toM = p - uMouse / uUnits;
    float r2 = dot(toM, toM);
    float f = exp(-r2 / (uRadius * uRadius)) * uPresence;
    vec2 n = toM * inversesqrt(r2 + 1.);
    float e = clamp(fl.z * 2. + f, 0., 1.);
    vec2 acc = n * f * 1.25 * uStrength * uSpread * light;
    acc += vec2(-n.y, n.x) * f * 1.45 * uStrength * uSpread * (.4 + sd);
    acc += (fl.xy * 42. * uSpread * light - vel) * e * .08;
    vec2 q = p * .0095 + vec2(uTime * .35, -uTime * .2);
    acc += (curl(q) + .5 * curl(q * 2.3 + 7.1)) * e * 1.2 * uSpread * uTurb * light;
    acc -= off * (.006 + .02 * uReturn) * (.65 + sd * .7);
    vel += acc * uDt;
    vel *= pow(mix(.93, .955, e), uDt);
    off += vel * uDt;
    if (dot(off, off) < .0004 && dot(vel, vel) < .0004) { off = vec2(0.); vel = vec2(0.); }
    gl_FragColor = vec4(off, vel);
  }
`;

export function createLiquid(cloud) {
  const { renderer, uniforms: grains } = cloud;
  const side = cloud.side;
  const gpu = new GPUComputationRenderer(side, side, renderer);
  gpu.setDataType(THREE.HalfFloatType);

  const homeTex = new THREE.DataTexture(new Float32Array(side * side * 4), side, side, THREE.RGBAFormat, THREE.FloatType);
  const data = homeTex.image.data;
  for (let i = 0; i < cloud.count; i++) {
    data[i * 4] = cloud.home[i * 3];
    data[i * 4 + 1] = cloud.home[i * 3 + 1];
    data[i * 4 + 2] = Math.random();
    data[i * 4 + 3] = 1;
  }
  homeTex.needsUpdate = true;

  const flow = gpu.addVariable('flow', FLOW, gpu.createTexture());
  const state = gpu.addVariable('state', SIM, gpu.createTexture());
  flow.minFilter = flow.magFilter = THREE.LinearFilter;
  gpu.setVariableDependencies(flow, [flow]);
  gpu.setVariableDependencies(state, [state, flow]);

  const box = cloud.box;
  const span = Math.max(box.max.x - box.min.x, box.max.y - box.min.y) + 2 * MARGIN;
  const origin = new THREE.Vector2((box.min.x + box.max.x) / 2 - span / 2, (box.min.y + box.max.y) / 2 - span / 2);

  const shared = {
    uMouse: { value: new THREE.Vector2(1e4, 1e4) }, uOrigin: { value: origin }, uSpan: { value: new THREE.Vector2(span, span) },
    uPresence: { value: 0 }, uUnits: { value: cloud.localPerPx }, uTime: { value: 0 },
  };
  Object.assign(flow.material.uniforms, shared, {
    uVel: { value: new THREE.Vector2() }, uDecay: { value: 0.968 }, uInkDecay: { value: 0.97 },
    uRadius: { value: 150 }, uInkRadius: { value: 110 },
  });
  Object.assign(state.material.uniforms, shared, {
    home: { value: homeTex }, uDt: { value: 1 }, uRadius: { value: 150 }, uStrength: { value: 0.5 },
    uSpread: { value: 1 }, uTurb: { value: 0.6 }, uReturn: { value: 1.2 },
  });
  const err = gpu.init();
  if (err) throw new Error(err);

  grains.uOrigin.value.copy(origin);
  grains.uSpan.value.set(span, span);

  const eased = new THREE.Vector2(1e4, 1e4);
  const last = new THREE.Vector2(NaN, NaN);
  const wake = new THREE.Vector2();
  let presence = 0;
  let time = 0;
  let tail = 0;
  let lastMove = 0;

  return {
    // True while the simulation still has something to do.
    get running() { return presence > 0.001 || tail > 0; },

    // Advance one frame. `pointer` is the pointer in the points' local xy, or null when it's gone.
    step(dt, pointer) {
      const f = Math.min(Math.max(dt * 60, 0.25), 3);
      const now = performance.now();
      const live = pointer && now - lastMove < IDLE_MS;
      if (pointer) {
        if (Number.isNaN(eased.x) || eased.x > 1e3) eased.copy(pointer);
        eased.lerp(pointer, 1 - (1 - FOLLOW) ** f);
      }
      const goal = live ? 1 : 0;
      const rate = goal > presence ? PRESENCE_IN : PRESENCE_OUT;
      presence += (goal - presence) * (1 - (1 - rate) ** f);
      if (presence < 0.001 && !live) presence = 0;
      tail = presence > 0 ? TAIL_FRAMES : Math.max(0, tail - f);

      const units = cloud.localPerPx;
      const v = new THREE.Vector2();
      if (!Number.isNaN(last.x)) {
        v.subVectors(eased, last).divideScalar(units * f);
        v.clampScalar(-60, 60);
      }
      last.copy(eased);
      wake.lerp(v, 0.5);
      time += (f / 60) * (1 + presence * 1.6);

      const fu = flow.material.uniforms;
      const su = state.material.uniforms;
      fu.uMouse.value.copy(eased); su.uMouse.value.copy(eased);
      fu.uVel.value.copy(wake).divideScalar(40).clampScalar(-1, 1);
      fu.uPresence.value = su.uPresence.value = presence;
      fu.uUnits.value = su.uUnits.value = units;
      fu.uDecay.value = 0.968 ** f;
      fu.uInkDecay.value = 0.97 ** f;
      su.uDt.value = f;
      fu.uTime.value = su.uTime.value = time;

      gpu.compute();
      grains.uState.value = gpu.getCurrentRenderTarget(state).texture;
      grains.uFlow.value = gpu.getCurrentRenderTarget(flow).texture;
    },

    // Tell the simulation the pointer just moved (keeps presence up).
    touch() { lastMove = performance.now(); },
  };
}
