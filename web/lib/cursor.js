// The bust's motion loop: springs every pose value toward the scroll target, turns the body toward the
// pointer in the hero, lets it float with the pointer on the text screens, moves the colour spot with the
// pointer, and drives the liquid. The loop only runs while something is moving.
import * as THREE from 'three';
import { Spring, reducedMotion, finePointer } from './spring.js';
import { createLiquid } from './liquid.js';

// Spring settings: pose follows scroll, dust bursts, the head turns quickly, the roll sways, the float
// drifts lazily, and the colour spot glides.
const POSE = { k: 30, c: 11 };
const DUST = { k: 26, c: 10 };
const TURN = { k: 110, c: 15 };
const SWAY = { k: 45, c: 9 };
const FLOAT = { k: 10, c: 6 };
const GLOW = { k: 18, c: 8, eps: 1e-5 };
// Distance (model units) in front of the head of the plane the eyes look at.
const D = 0.41;
// How far the gradient spot may leave the bust's box.
const GLOW_PAD = 0.1;

export function initCursor(cloud, scroll) {
  const { camera, uniforms } = cloud;
  const pose = Object.fromEntries(['x', 'y', 'scale', 'yaw', 'pitch', 'roll'].map((k) => [k, new Spring(POSE)]));
  const dust = new Spring(DUST);
  const hero = new Spring(POSE, 1);
  const dim = new Spring(POSE);
  const gYaw = new Spring(TURN);
  const gPitch = new Spring(TURN);
  const gRoll = new Spring(SWAY);
  const fx = new Spring(FLOAT);
  const fy = new Spring(FLOAT);
  const gx = new Spring(GLOW, 0);
  const gy = new Spring(GLOW, cloud.head.y);
  const all = [...Object.values(pose), dust, hero, dim, gYaw, gPitch, gRoll, fx, fy, gx, gy];

  const ray = new THREE.Raycaster();
  const ndc = new THREE.Vector2();
  const hit = new THREE.Vector3();
  const local = new THREE.Vector3();
  const planeD = new THREE.Plane(new THREE.Vector3(0, 0, -1), D);
  const inv = new THREE.Matrix4();

  let pointer = null; // { x, y } in CSS px
  let liquid = null;
  let raf = 0;
  let last = 0;
  const clock = performance.now();

  // Input counts with a mouse or trackpad, or once a finger has touched the screen (then the finger stirs
  // the points and turns the head the same way the pointer does). Never under reduced motion.
  let usedTouch = false;
  const live = () => !reducedMotion() && (usedTouch || finePointer());

  function targets() {
    const t = scroll.at(scrollY, cloud.heroY);
    for (const k in pose) pose[k].t = t.pose[k];
    dust.t = reducedMotion() ? 0 : t.scatter;
    hero.t = t.hero;
    dim.t = t.dim;
  }

  // The canvas's on-screen rectangle, taking the OS frame zoom into account (no layout reads).
  function stageRect() {
    const W = innerWidth, H = innerHeight;
    const { s, tx, ty } = cloud.stageBox;
    const width = W * s, height = H * s;
    return { left: (W - width) / 2 + tx, top: (H - height) / 2 + ty, width, height };
  }

  function pointerRay() {
    const r = stageRect();
    ndc.set(((pointer.x - r.left) / r.width) * 2 - 1, 1 - ((pointer.y - r.top) / r.height) * 2);
    ray.setFromCamera(ndc, camera);
  }

  function gazeTargets() {
    const w = hero.x;
    if (!pointer || !live()) { gYaw.t = gPitch.t = gRoll.t = 0; return; }
    pointerRay();
    if (!ray.ray.intersectPlane(planeD, hit)) return;
    const eye = local.copy(cloud.head).add(cloud.points.position).add(cloud.rig.position);
    const yaw = THREE.MathUtils.clamp(Math.atan2(hit.x - eye.x, D), -0.6, 0.6);
    const pitch = THREE.MathUtils.clamp(Math.atan2(eye.y - hit.y, D), -0.35, 0.3);
    gYaw.t = yaw * w;
    gPitch.t = pitch * w;
    gRoll.t = -yaw * 0.18 * w;
  }

  // Pointer position in the points' own space, on the plane z = 0. Null if there's no pointer.
  function pointerLocal() {
    if (!pointer) return null;
    pointerRay();
    inv.copy(cloud.points.matrixWorld).invert();
    const o = ray.ray.origin.clone().applyMatrix4(inv);
    const d = ray.ray.direction.clone().transformDirection(inv);
    if (Math.abs(d.z) < 1e-6) return null;
    const t = -o.z / d.z;
    return new THREE.Vector2(o.x + d.x * t, o.y + d.y * t);
  }

  function frame(now) {
    raf = 0;
    const dt = last ? Math.min((now - last) / 1000, 0.25) : 1 / 60;
    last = now;
    targets();
    gazeTargets();

    const f = 1 - hero.x;
    if (pointer && live()) {
      fx.t = THREE.MathUtils.clamp((pointer.x / innerWidth) * 2 - 1, -1, 1);
      fy.t = THREE.MathUtils.clamp(1 - (pointer.y / innerHeight) * 2, -1, 1);
    } else {
      fx.t = fy.t = 0;
    }

    let moving = false;
    if (reducedMotion()) {
      all.forEach((s) => s.snap());
    } else {
      for (const s of all) moving = s.step(dt) || moving;
    }

    const P = {
      x: pose.x.x + fx.x * 0.035 * f,
      y: pose.y.x + fy.x * 0.05 * f,
      scale: pose.scale.x,
      yaw: pose.yaw.x + fx.x * 0.07 * f,
      pitch: pose.pitch.x - fy.x * 0.04 * f,
      roll: pose.roll.x,
    };
    cloud.place(P, [gPitch.x, gYaw.x, gRoll.x], f);

    // Colour spot follows the pointer across the bust (after placing, so the matrices are fresh).
    const lp = live() ? pointerLocal() : null;
    const b = cloud.box;
    if (lp) {
      gx.t = THREE.MathUtils.clamp(lp.x, b.min.x - GLOW_PAD, b.max.x + GLOW_PAD);
      gy.t = THREE.MathUtils.clamp(lp.y, b.min.y - GLOW_PAD, b.max.y + GLOW_PAD);
    } else {
      gx.t = 0; gy.t = cloud.head.y;
    }
    uniforms.uCenter.value.set(gx.x, gy.x);
    uniforms.uScatter.value = dust.x;
    uniforms.uDim.value = dim.x;
    uniforms.uTime.value = (now - clock) / 1000;

    if (liquid) {
      liquid.step(dt, lp);
      moving = moving || liquid.running;
    }
    cloud.render();
    if (moving || dust.x > 1e-3) wake();
  }

  function wake() {
    if (!raf && !document.hidden) raf = requestAnimationFrame(frame);
  }

  function rest() {
    pointer = null;
    gYaw.t = gPitch.t = gRoll.t = 0;
    wake();
  }

  addEventListener('scroll', wake, { passive: true });
  addEventListener('resize', wake);
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { cancelAnimationFrame(raf); raf = 0; } else { last = 0; wake(); }
  });

  function follow(x, y) {
    pointer = { x, y };
    if (!liquid && cloud.points) {
      try { liquid = createLiquid(cloud); } catch (err) { console.warn('liquid effect off:', err); liquid = { running: false, step() {}, touch() {} }; }
    }
    liquid?.touch();
    wake();
  }

  addEventListener('pointermove', (e) => {
    if (e.pointerType === 'touch' || !live()) return;
    follow(e.clientX, e.clientY);
  }, { passive: true });
  document.documentElement.addEventListener('pointerleave', (e) => { if (e.pointerType !== 'touch') rest(); });
  addEventListener('pointerout', (e) => { if (!e.relatedTarget && e.pointerType !== 'touch') rest(); });

  // Touch: touch events keep arriving while the finger scrolls the page (pointer events stop once a scroll
  // starts), so they drive the effect on phones. When the last finger lifts, the swirl settles back.
  const onTouch = (e) => {
    if (reducedMotion()) return;
    const t = e.touches[0];
    if (!t) return;
    usedTouch = true;
    follow(t.clientX, t.clientY);
  };
  addEventListener('touchstart', onTouch, { passive: true });
  addEventListener('touchmove', onTouch, { passive: true });
  const lift = (e) => { if (!e.touches.length && usedTouch) rest(); };
  addEventListener('touchend', lift, { passive: true });
  addEventListener('touchcancel', lift, { passive: true });

  // If the visitor switches to touch or turns on reduced motion mid-visit, settle everything at once.
  const reset = () => { if (!live()) { pointer = null; all.forEach((s) => s.snap(s.t)); wake(); } };
  matchMedia('(hover: hover) and (pointer: fine)').addEventListener('change', reset);
  matchMedia('(prefers-reduced-motion: reduce)').addEventListener('change', reset);

  // Start in the pose for wherever the page is (a reload mid-page doesn't fly in).
  targets();
  for (const k in pose) pose[k].snap(pose[k].t);
  hero.snap(hero.t); dim.snap(dim.t); dust.snap(dust.t);
  wake();

  return { wake };
}
