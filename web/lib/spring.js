// A tiny damped spring used by every animated value on the page.
// Unit mass, stiffness k, damping c, semi-implicit Euler in substeps of at most 1/240 s,
// so the motion is the same at any frame rate.

// Largest physics substep, in seconds; smaller steps keep stiff springs stable.
const MAX_STEP = 1 / 240;

export class Spring {
  constructor({ k, c, eps = 1e-4 }, value = 0) {
    this.k = k; this.c = c; this.eps = eps;
    this.x = value; this.v = 0; this.t = value;
    this.still = true;
  }

  // Jump straight to a value, with no motion left over.
  snap(value = this.t) {
    this.x = this.t = value; this.v = 0; this.still = true;
  }

  // Advance by dt seconds toward the target. Returns true while still moving.
  step(dt) {
    dt = Math.min(Math.max(dt, 0), 0.25);
    if (this.still && this.x === this.t) return false;
    let left = dt;
    while (left > 0) {
      const h = Math.min(left, MAX_STEP);
      this.v += (this.k * (this.t - this.x) - this.c * this.v) * h;
      this.x += this.v * h;
      left -= h;
    }
    if (Math.abs(this.t - this.x) < this.eps && Math.abs(this.v) < this.eps * 10) {
      this.x = this.t; this.v = 0; this.still = true;
      return false;
    }
    this.still = false;
    return true;
  }
}

// True when the visitor asked the system for less motion.
export const reducedMotion = () => matchMedia('(prefers-reduced-motion: reduce)').matches;

// True for a real mouse or trackpad (not touch), where hover effects make sense.
export const finePointer = () => matchMedia('(hover: hover) and (pointer: fine)').matches;
