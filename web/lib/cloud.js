// The point-cloud bust behind the page: about 60 000 points drawn as tiny streaking quads with three.js,
// on a see-through canvas fixed behind everything. Other modules move it (place), stir it (liquid)
// and burst it into dust (uScatter). Nothing here runs a loop of its own; callers ask for render().
import * as THREE from 'three';
import { PCDLoader } from 'three/addons/loaders/PCDLoader.js';
import { EffectComposer } from 'three/addons/postprocessing/EffectComposer.js';
import { RenderPass } from 'three/addons/postprocessing/RenderPass.js';
import { UnrealBloomPass } from 'three/addons/postprocessing/UnrealBloomPass.js';
import { OutputPass } from 'three/addons/postprocessing/OutputPass.js';

// The bust model: a binary PCD with x y z only.
const MODEL_URL = 'https://raw.githubusercontent.com/mrdoob/three.js/r186/examples/models/pcd/binary/Zaghetto.pcd';
// Small turns so the face looks straight at the camera.
const FACE_YAW = 0.05;
const FACE_PITCH = 0.19;
// Camera field of view in degrees.
const FOV = 30;
// Bust height as a share of the window height.
const SIZE = 0.78;
// Share of the bust's height that sinks below the bottom edge.
const BLEED = 0.07;
// The bust may be at most this many window widths wide.
const WIDE = 1.3;
// Point size in model units.
const POINT_SIZE = 0.005;
// Head centre, above the bust centre, in model units.
const HEAD_Y = 0.10;

// Colour stops by distance from the gradient centre (0 = centre, 1 = uRadius away).
// "touched" are the full design colours; "ramp" is the same with chroma softened to 60 % (OKLCH).
const TOUCHED = [[0, '#FFFFFF'], [0.32, '#C8A9EB'], [1, '#E2E626']];
const RAMP = [[0, '#FFFFFF'], [0.32, '#C2B0D7'], [1, '#DFE389']];

function glslColor(hex) {
  const c = new THREE.Color(hex); // sRGB numbers, kept as they are; the shader converts at the end
  return `vec3(${c.r.toFixed(4)}, ${c.g.toFixed(4)}, ${c.b.toFixed(4)})`;
}

// Builds a CSS-like gradient lookup: flat outside the stops, linear between them.
function glslRamp(name, stops) {
  let body = `vec3 c = ${glslColor(stops[0][1])};\n`;
  for (let i = 1; i < stops.length; i++) {
    const [pos, hex] = stops[i];
    const prev = stops[i - 1][0];
    body += `  c = mix(c, ${glslColor(hex)}, clamp((t - ${prev.toFixed(4)}) / ${(pos - prev).toFixed(4)}, 0., 1.));\n`;
  }
  return `vec3 ${name}(float t) {\n  ${body}  return c;\n}`;
}

const VERTEX = /* glsl */`
  uniform sampler2D uState;
  uniform sampler2D uFlow;
  uniform vec2 uOrigin;
  uniform vec2 uSpan;
  uniform float uUnits;
  uniform float uSize;
  uniform float uStreak;
  uniform vec2 uViewport;
  uniform vec2 uCenter;
  uniform float uRadius;
  uniform float uScatter;
  uniform float uTime;

  attribute vec3 aHome;
  attribute vec2 aRef;

  varying vec3 vGrad;
  varying vec3 vTouched;
  varying float vInk;
  varying float vDrop;
  varying float vFade;
  varying float vTail;
  varying vec2 vNdc;

  ${glslRamp('ramp', RAMP)}
  ${glslRamp('touched', TOUCHED)}

  void main() {
    vec4 st = texture2D(uState, aRef);

    // Dust: every point gets its own random direction for the burst.
    vec3 r = fract(sin(vec3(dot(aRef, vec2(12.9898, 78.233)), dot(aRef, vec2(39.3468, 11.135)), dot(aRef, vec2(73.156, 52.235))))
      * vec3(43758.5453, 24634.6345, 9631.7453));
    float k = uScatter * uScatter;
    vec3 fling = normalize(r - .5 + 1e-3) * (.35 + .65 * r.x) * 0.05;
    vec3 drift = vec3(sin(uTime * .7 + r.y * 6.2831853), cos(uTime * .6 + r.z * 6.2831853), 0.) * 0.01;
    vDrop = step(1. - uScatter * 0.7, r.z);
    vec3 p = aHome + vec3(st.xy * uUnits, 0.) + (fling + drift) * k;

    // Streak: stretch the quad along the point's screen velocity.
    mat4 mvp = projectionMatrix * modelViewMatrix;
    vec4 c = mvp * vec4(p, 1.);
    vec4 c2 = mvp * vec4(p + vec3(st.zw * uUnits, 0.), 1.);
    vec2 v = (c2.xy / c2.w - c.xy / c.w) * .5 * uViewport;
    float speed = length(v);
    float len = min(speed * 1.25, 18.) * uStreak;
    float h = uSize * (1. - .45 * uScatter) / (2. * c.w) * .5 * uViewport.y;
    vFade = smoothstep(0., 1.5, len);
    vec2 dir = speed > 1e-5 ? v / speed : vec2(1., 0.);
    float sx = dir.x < 0. ? -1. : 1.;
    vec2 axis = normalize(mix(vec2(1., 0.), dir * sx, vFade));
    vec2 perp = vec2(-axis.y, axis.x);
    vec2 lc = position.xy * vec2(h + len / 2., h);
    vec2 off = axis * lc.x + perp * lc.y - dir * len / 2.;
    vTail = (dot(off, -dir) - h) / max(len, 1e-3);
    c.xy += off / (.5 * uViewport) * c.w;
    gl_Position = c;
    vNdc = c.xy / c.w;

    float t = distance(aHome.xy, uCenter) / uRadius;
    vGrad = ramp(t);
    vTouched = touched(t);
    vInk = clamp(texture2D(uFlow, clamp((p.xy - uOrigin) / uSpan, 0., 1.)).w, 0., 1.);
  }
`;

const FRAGMENT = /* glsl */`
  uniform float uGrain;
  uniform float uDim;
  uniform vec2 uHead;
  uniform float uHeadR;
  uniform vec2 uViewport;

  varying vec3 vGrad;
  varying vec3 vTouched;
  varying float vInk;
  varying float vDrop;
  varying float vFade;
  varying float vTail;
  varying vec2 vNdc;

  float hash(vec2 p, vec2 k, float m) { return fract(sin(dot(p, k)) * m); }
  vec3 overlayBlend(vec3 a, vec3 b) { return mix(2. * a * b, 1. - 2. * (1. - a) * (1. - b), step(.5, a)); }
  vec3 toLinear(vec3 c) { return mix(c / 12.92, pow((c + .055) / 1.055, vec3(2.4)), step(.04045, c)); }

  void main() {
    if (vDrop > .5) discard;
    if (clamp(vTail, 0., 1.) * .55 * vFade > hash(gl_FragCoord.xy, vec2(12.9898, 78.233), 43758.5453)) discard;

    vec3 col = mix(vGrad, vTouched, vInk * 0.6);
    col = mix(col, overlayBlend(col, vec3(hash(gl_FragCoord.xy, vec2(39.3468, 11.135), 24634.6345))), uGrain);

    // Veil: on the text screens, darken away from the head and toward the text side.
    float aspect = uViewport.x / uViewport.y;
    float r = length((vNdc - uHead) * vec2(aspect, 1.)) / uHeadR;
    float edge = smoothstep(.3, 1.3, r);
    float dir = -clamp(uHead.x / .3, -1., 1.);
    float side = smoothstep(-.2, 1., dir * (vNdc.x - uHead.x));
    col *= (1. - uDim * 0.1) * (1. - uDim * 0.6 * edge) * (1. - uDim * 0.45 * side);

    gl_FragColor = vec4(toLinear(col), 1.);
    #include <colorspace_fragment>
  }
`;

async function loadPCD(url) {
  const points = await new PCDLoader().loadAsync(url);
  const g = points.geometry;
  g.rotateX(Math.PI);
  g.rotateY(FACE_YAW);
  g.rotateX(FACE_PITCH);
  g.computeBoundingBox();
  const box = g.boundingBox;
  const pos = g.attributes.position.array;
  const n = pos.length / 3;

  // Centre x on the head line (median of row centres across the top 45 %), so the face is centred,
  // not the shoulders.
  const ROWS = 48;
  const top = box.max.y;
  const band = (box.max.y - box.min.y) * 0.45;
  const mins = new Float32Array(ROWS).fill(Infinity);
  const maxs = new Float32Array(ROWS).fill(-Infinity);
  for (let i = 0; i < n; i++) {
    const y = pos[i * 3 + 1];
    if (y < top - band) continue;
    const row = Math.min(ROWS - 1, Math.floor(((top - y) / band) * ROWS));
    const x = pos[i * 3];
    if (x < mins[row]) mins[row] = x;
    if (x > maxs[row]) maxs[row] = x;
  }
  const centres = [];
  for (let r = 0; r < ROWS; r++) if (Number.isFinite(mins[r])) centres.push((mins[r] + maxs[r]) / 2);
  centres.sort((a, b) => a - b);
  const cx = centres.length ? centres[centres.length >> 1] : (box.min.x + box.max.x) / 2;
  const cy = (box.min.y + box.max.y) / 2;
  const cz = (box.min.z + box.max.z) / 2;

  const out = new Float32Array(pos.length);
  for (let i = 0; i < n; i++) {
    out[i * 3] = pos[i * 3] - cx;
    out[i * 3 + 1] = pos[i * 3 + 1] - cy;
    out[i * 3 + 2] = pos[i * 3 + 2] - cz;
  }
  g.dispose();
  return out;
}

// Bloom tweaks: neutral (hue-keeping) bloom, blurred at CSS resolution, and an alpha that lets the
// faint haze show over the page.
function patchBloom(bloom, ratio) {
  const comp = bloom.compositeMaterial;
  comp.fragmentShader = comp.fragmentShader
    .replace('vec3 bloom = 3.0 * bloomStrength * (', 'vec3 bloom = 3.0 * (')
    .replace('float bloomAlpha', 'float lum = max(dot(bloom, vec3(.2126, .7152, .0722)), 1e-5);\n bloom = bloomStrength * bloom * (pow(lum, 0.60) / lum);\n float bloomAlpha');
  comp.needsUpdate = true;

  bloom.separableBlurMaterials.forEach((m) => m.dispose());
  bloom.separableBlurMaterials = [3, 5, 7, 9, 11].map((k) => bloom._getSeparableBlurMaterial(k));

  const hp = bloom.materialHighPassFilter;
  hp.uniforms.uSrc = { value: new THREE.Vector2() };
  hp.fragmentShader = hp.fragmentShader
    .replace('uniform sampler2D tDiffuse;', 'uniform sampler2D tDiffuse;\n uniform vec2 uSrc;')
    .replace('vec4 texel = texture2D( tDiffuse, vUv );',
      'vec4 texel = .25 * (texture2D(tDiffuse, vUv + uSrc) + texture2D(tDiffuse, vUv - uSrc) +' +
      ' texture2D(tDiffuse, vUv + vec2(uSrc.x, -uSrc.y)) + texture2D(tDiffuse, vUv + vec2(-uSrc.x, uSrc.y)));');
  hp.needsUpdate = true;

  const setSize = bloom.setSize.bind(bloom);
  bloom.setSize = (w, h) => {
    hp.uniforms.uSrc.value.set(ratio / 2 / w, ratio / 2 / h);
    setSize(Math.max(1, Math.round(w / ratio)), Math.max(1, Math.round(h / ratio)));
  };
}

function patchOutput(pass) {
  pass.material.fragmentShader = pass.material.fragmentShader.replace(
    /(#ifdef SRGB_TRANSFER[\s\S]*?#endif)/,
    '$1\n\t\t\tgl_FragColor.a = max(gl_FragColor.a, max(gl_FragColor.r, max(gl_FragColor.g, gl_FragColor.b)));',
  );
  pass.material.needsUpdate = true;
}

export function initCloud(selector) {
  const host = document.querySelector(selector);
  const renderer = new THREE.WebGLRenderer({ antialias: false, alpha: true, powerPreference: 'high-performance' });
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  renderer.setPixelRatio(ratio);
  renderer.setClearColor(0x000000, 0);
  renderer.domElement.className = 'stage__canvas';
  host.append(renderer.domElement);

  const scene = new THREE.Scene();
  const camera = new THREE.PerspectiveCamera(FOV, 1, 0.01, 40);
  const target = new THREE.WebGLRenderTarget(1, 1, { type: THREE.HalfFloatType });
  const composer = new EffectComposer(renderer, target);
  composer.addPass(new RenderPass(scene, camera));
  const bloom = new UnrealBloomPass(new THREE.Vector2(256, 256), 0.020, 0.9, 0);
  patchBloom(bloom, ratio);
  composer.addPass(bloom);
  const output = new OutputPass();
  patchOutput(output);
  composer.addPass(output);

  const zero = new THREE.DataTexture(new Float32Array(4), 1, 1, THREE.RGBAFormat, THREE.FloatType);
  zero.needsUpdate = true;

  const uniforms = {
    uState: { value: zero }, uFlow: { value: zero },
    uOrigin: { value: new THREE.Vector2() }, uSpan: { value: new THREE.Vector2(1, 1) },
    uUnits: { value: 0.001 }, uSize: { value: POINT_SIZE }, uStreak: { value: 0.8 },
    uViewport: { value: new THREE.Vector2(1, 1) }, uCenter: { value: new THREE.Vector2(0, HEAD_Y) },
    uRadius: { value: 0.40 }, uGrain: { value: 0.335 }, uScatter: { value: 0 }, uDim: { value: 0 },
    uHead: { value: new THREE.Vector2() }, uHeadR: { value: 0.2 }, uTime: { value: 0 },
  };

  const rig = new THREE.Group();
  rig.rotation.order = 'YXZ';
  scene.add(rig);

  const cloud = {
    host, renderer, camera, scene, rig, uniforms,
    points: null, home: null, count: 0, side: 1,
    box: new THREE.Box3(), size: new THREE.Vector3(),
    head: new THREE.Vector3(0, HEAD_Y, 0), headSize: new THREE.Vector2(),
    headNdc: new THREE.Vector2(), headPx: new THREE.Vector2(),
    view: 1, unitsPerPx: 0.001, localPerPx: 0.001, heroY: -0.5,
    stageBox: { s: 1, tx: 0, ty: 0 }, framed: false,
    onPlace: null, onResize: null, heroSlot: null, lift: 0,
    lastPose: { x: 0, y: -0.5, scale: 1, yaw: 0, pitch: 0, roll: 0 }, lastGaze: [0, 0, 0], lastAnchor: 0,
    ready: null,
  };

  const headInRig = new THREE.Vector3();
  const tmpV = new THREE.Vector3();
  const tmpE = new THREE.Euler(0, 0, 0, 'YXZ');

  function fit() {
    if (!cloud.points) return;
    const w = host.clientWidth || innerWidth;
    const h = host.clientHeight || innerHeight;
    const aspect = w / h;
    const size = cloud.size;
    // The page may hand over a slot for the resting bust (on phones: between the title and the note card).
    // Then the bust is sized to fill the slot, its cut-off base tucked at the slot's bottom.
    const slot = cloud.heroSlot?.({ w, h }) || null;
    const wide = (slot && slot.wide) || WIDE;
    cloud.view = Math.max(size.y / SIZE, size.x / (wide * aspect));
    let lift = 0;
    if (slot) {
      const span = Math.max(h * 0.2, slot.bottom - slot.top);
      cloud.view = Math.max((size.y * h) / span, size.x / (wide * aspect));
      lift = h * (1 + BLEED) - slot.bottom;
    }
    camera.position.set(0, 0, cloud.view / 2 / Math.tan(THREE.MathUtils.degToRad(FOV / 2)));
    camera.lookAt(0, 0, 0);
    camera.updateProjectionMatrix();
    headInRig.set(0, HEAD_Y - cloud.box.min.y, 0);
    const headTop = (1 + BLEED - size.y / cloud.view) * h;
    cloud.lift = lift;
    cloud.heroY = (-cloud.view / 2 - BLEED * cloud.view + headInRig.y) / (cloud.view / 2) + lift / (h / 2);
    cloud.unitsPerPx = cloud.view / h;
    document.documentElement.style.setProperty('--bust-top', `${(((headTop - lift) / h) * 100).toFixed(2)}%`);
    place(cloud.lastPose, cloud.lastGaze, cloud.lastAnchor);
  }

  function place(pose, gaze = [0, 0, 0], anchor = 0) {
    cloud.lastPose = pose; cloud.lastGaze = gaze; cloud.lastAnchor = anchor;
    if (!cloud.points) return;
    const w = host.clientWidth || innerWidth;
    const h = host.clientHeight || innerHeight;
    const aspect = w / h;
    const s = pose.scale;
    rig.scale.setScalar(s);
    tmpE.set(pose.pitch + gaze[0] * anchor, pose.yaw + gaze[1] * anchor, pose.roll + gaze[2] * anchor, 'YXZ');
    tmpV.copy(headInRig).multiplyScalar(s).applyEuler(tmpE);
    const half = (camera.position.z - tmpV.z) * Math.tan(THREE.MathUtils.degToRad(FOV / 2));
    rig.position.set(pose.x * half * aspect - tmpV.x, pose.y * half - tmpV.y, 0);
    rig.rotation.set(pose.pitch + gaze[0], pose.yaw + gaze[1], pose.roll + gaze[2], 'YXZ');
    rig.updateMatrixWorld(true);

    cloud.localPerPx = cloud.unitsPerPx / s;
    uniforms.uUnits.value = cloud.localPerPx;
    uniforms.uSize.value = POINT_SIZE * s;

    tmpV.copy(cloud.head);
    cloud.points.localToWorld(tmpV);
    tmpV.project(camera);
    cloud.headNdc.set(tmpV.x, tmpV.y);
    cloud.headPx.set(cloud.headSize.x * s / cloud.unitsPerPx, cloud.headSize.y * s / cloud.unitsPerPx);
    uniforms.uHead.value.copy(cloud.headNdc);
    uniforms.uHeadR.value = Math.max(cloud.headPx.y / h, 1e-3);
    cloud.onPlace?.();
  }

  function resize() {
    const w = host.clientWidth || innerWidth;
    const h = host.clientHeight || innerHeight;
    renderer.setSize(w, h, false);
    composer.setPixelRatio(ratio);
    composer.setSize(w, h);
    camera.aspect = w / h;
    camera.updateProjectionMatrix();
    uniforms.uViewport.value.set(w, h);
    fit();
    cloud.onResize?.();
    render();
  }

  function render() {
    if (!cloud.points) return;
    composer.render();
  }

  cloud.place = place;
  cloud.render = render;
  cloud.fit = fit;

  cloud.ready = loadPCD(MODEL_URL).then((pos) => {
    const n = pos.length / 3;
    const side = 2 ** Math.ceil(Math.log2(Math.sqrt(n)));
    const refs = new Float32Array(n * 2);
    for (let i = 0; i < n; i++) {
      refs[i * 2] = ((i % side) + 0.5) / side;
      refs[i * 2 + 1] = (Math.floor(i / side) + 0.5) / side;
    }
    const geo = new THREE.InstancedBufferGeometry();
    geo.setAttribute('position', new THREE.Float32BufferAttribute([-1, -1, 0, 1, -1, 0, -1, 1, 0, 1, 1, 0], 3));
    geo.setIndex([0, 1, 2, 2, 1, 3]);
    geo.setAttribute('aHome', new THREE.InstancedBufferAttribute(pos, 3));
    geo.setAttribute('aRef', new THREE.InstancedBufferAttribute(refs, 2));
    geo.instanceCount = n;

    const mat = new THREE.ShaderMaterial({
      uniforms, vertexShader: VERTEX, fragmentShader: FRAGMENT,
      side: THREE.DoubleSide, transparent: false, depthTest: true, depthWrite: true,
    });
    const mesh = new THREE.Mesh(geo, mat);
    mesh.frustumCulled = false;

    // Bounds and the head's size (points above HEAD_Y minus the head's half height).
    const box = cloud.box.makeEmpty();
    for (let i = 0; i < n; i++) box.expandByPoint(tmpV.set(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2]));
    box.getSize(cloud.size);
    const floor = HEAD_Y - (box.max.y - HEAD_Y);
    let hx0 = Infinity, hx1 = -Infinity;
    for (let i = 0; i < n; i++) {
      if (pos[i * 3 + 1] < floor) continue;
      hx0 = Math.min(hx0, pos[i * 3]); hx1 = Math.max(hx1, pos[i * 3]);
    }
    cloud.headSize.set(hx1 - hx0, box.max.y - floor);

    mesh.position.y = -box.min.y;
    rig.add(mesh);
    cloud.points = mesh;
    cloud.home = pos;
    cloud.count = n;
    cloud.side = side;
    resize();
    return cloud;
  });

  new ResizeObserver(resize).observe(host);
  return cloud;
}
