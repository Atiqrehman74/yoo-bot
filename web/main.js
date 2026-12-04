// yoo.bot website: animated 3D dot-sphere logo + modal UI.
(() => {
  // ---------- 3D dot sphere ----------
  const canvas = document.getElementById("orb");
  if (canvas) {
    const ctx = canvas.getContext("2d");
    const N = 420;
    const pts = [];
    const golden = Math.PI * (3 - Math.sqrt(5));
    for (let i = 0; i < N; i++) {
      const y = 1 - (i / (N - 1)) * 2;
      const r = Math.sqrt(1 - y * y);
      const th = golden * i;
      pts.push({ x: Math.cos(th) * r, y, z: Math.sin(th) * r, seed: Math.random() * Math.PI * 2 });
    }

    let W = 0, H = 0, dpr = 1;
    const resize = () => {
      dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = canvas.getBoundingClientRect();
      W = rect.width; H = rect.height;
      canvas.width = W * dpr; canvas.height = H * dpr;
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    };
    resize();
    window.addEventListener("resize", resize);

    let rotY = 0.6, rotX = -0.45, velY = 0.0035, velX = 0;
    let dragging = false, lastX = 0, lastY = 0;
    let mouseX = 0, mouseY = 0;

    canvas.addEventListener("pointerdown", (e) => {
      dragging = true; lastX = e.clientX; lastY = e.clientY;
      canvas.setPointerCapture(e.pointerId);
    });
    canvas.addEventListener("pointermove", (e) => {
      const rect = canvas.getBoundingClientRect();
      mouseX = ((e.clientX - rect.left) / rect.width - 0.5) * 2;
      mouseY = ((e.clientY - rect.top) / rect.height - 0.5) * 2;
      if (!dragging) return;
      velY = (e.clientX - lastX) * 0.005;
      velX = (e.clientY - lastY) * 0.005;
      lastX = e.clientX; lastY = e.clientY;
    });
    const stop = () => { dragging = false; };
    canvas.addEventListener("pointerup", stop);
    canvas.addEventListener("pointercancel", stop);
    canvas.addEventListener("pointerleave", () => { mouseX = 0; mouseY = 0; });

    const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const lerp = (a, b, t) => a + (b - a) * t;

    const draw = (t) => {
      const time = t / 1000;
      if (!dragging) {
        velY = lerp(velY, 0.0035, 0.02);
        velX = lerp(velX, 0, 0.04);
      }
      if (!reduce) { rotY += velY; rotX += velX; }
      rotX = Math.max(-1.2, Math.min(1.2, rotX));

      ctx.clearRect(0, 0, W, H);
      const cx = W / 2, cy = H / 2;
      // "Voice" breathing: the sphere gently pulses like it's listening.
      const breathe = reduce ? 0 : Math.sin(time * 1.6) * 0.015 + Math.sin(time * 3.7) * 0.006;
      const R = Math.min(W, H) * 0.34 * (1 + breathe);
      const cY = Math.cos(rotY), sY = Math.sin(rotY);
      const cX = Math.cos(rotX), sX = Math.sin(rotX);

      const proj = [];
      for (const p of pts) {
        // ripple outward a little, like sound
        const ripple = reduce ? 0 : Math.sin(time * 2.2 + p.y * 4 + p.seed * 0.3) * 0.02;
        let x = p.x * (1 + ripple), y = p.y * (1 + ripple), z = p.z * (1 + ripple);
        [x, z] = [x * cY + z * sY, -x * sY + z * cY];
        [y, z] = [y * cX - z * sX, y * sX + z * cX];
        // light perspective + mouse parallax
        const persp = 1 / (1.9 - z * 0.45);
        proj.push({
          x: cx + (x + mouseX * 0.04 * z) * R * persp * 1.5,
          y: cy + (y + mouseY * 0.04 * z) * R * persp * 1.5,
          z,
        });
      }
      proj.sort((a, b) => a.z - b.z);

      for (const p of proj) {
        const d = (p.z + 1) / 2; // 0 back .. 1 front
        const size = (0.6 + 2.6 * d * d) * (W / 440);
        const r = Math.round(70 + (235 - 70) * d);
        const g = Math.round(110 + (245 - 110) * d);
        const b = 255;
        ctx.beginPath();
        ctx.arc(p.x, p.y, size, 0, Math.PI * 2);
        ctx.fillStyle = `rgba(${r},${g},${b},${0.15 + 0.85 * d})`;
        ctx.fill();
      }
      requestAnimationFrame(draw);
    };
    requestAnimationFrame(draw);
  }

  // ---------- modal + small UI ----------
  const modal = document.getElementById("loginModal");
  const open = () => { modal.hidden = false; document.body.style.overflow = "hidden"; modal.querySelector("input[name=email]")?.focus(); };
  const close = () => { modal.hidden = true; document.body.style.overflow = ""; };
  document.getElementById("openLogin")?.addEventListener("click", open);
  modal?.querySelectorAll("[data-close]").forEach((el) => el.addEventListener("click", close));
  document.addEventListener("keydown", (e) => { if (e.key === "Escape" && !modal.hidden) close(); });

  document.querySelectorAll(".pw-toggle").forEach((btn) => {
    btn.addEventListener("click", () => {
      const input = btn.previousElementSibling;
      const show = input.type === "password";
      input.type = show ? "text" : "password";
      btn.textContent = show ? "Hide" : "Show";
      btn.setAttribute("aria-label", show ? "Hide password" : "Show password");
    });
  });

  const year = document.getElementById("year");
  if (year) year.textContent = new Date().getFullYear();

  window.yooUI = { openLogin: open, closeLogin: close };
})();
