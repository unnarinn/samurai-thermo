// Made-up cooks: heat goes from the oven through the surface and four layers of meat to the middle. Water evaporating off the surface
// holds the temperature back until the surface dries, which is the stall. Oven, size, moisture and what people do on the way are drawn at random.
// cook(seed) gives { points: [minutes, meat], kind: 0 slow, 1 roast, 2 fast, goal }
const ps = T => .61094 * Math.exp(17.625 * T / (T + 243.04));     // vapour pressure, kPa
// Layers of equal thickness: their volumes, and how well neighbours conduct. beta 0 is a slab, 1 a cylinder, 2 a ball.
function make(N, beta) { const x = i => i / N, vol = [], g = []; for (let i = 0; i < N; i++) vol.push(x(i + 1) ** (beta + 1) - x(i) ** (beta + 1)); for (let i = 1; i < N; i++) g.push((beta + 1) * x(i) ** beta * N); return { N, vol, g, G: beta + 1 }; }
function random(seed) { let a = seed >>> 0; const u = () => { a = (a + 0x6D2B79F5) >>> 0; let t = a; t = Math.imul(t ^ t >>> 15, t | 1); t ^= t + Math.imul(t ^ t >>> 7, t | 61); return ((t ^ t >>> 14) >>> 0) / 4294967296; }; u.g = () => Math.sqrt(-2 * Math.log(u() + 1e-12)) * Math.cos(6.2832 * u()); u.ln = (m, s) => m * Math.exp(s * u.g()); u.in = (a, b) => a + (b - a) * u(); return u; }
const pick = (r, a) => a[Math.floor(r() * a.length)], clip = (v, a, b) => Math.min(b, Math.max(a, v));
function cook(seed) {
  const r = random(seed), kind = seed % 3, N = 4; let td, h, To, goal, wrapAt = Infinity, contact = false;
  if (kind === 0) { td = clip(r.ln(270, .5), 70, 900); To = clip(110 + 14 * r.g(), 80, 145); h = clip(r.ln(15, .4), 6, 40); goal = r() < .55 ? r.in(86, 97) : r.in(50, 78); if (goal > 85 && r() < .4) wrapAt = r.in(62, 78); }
  else if (kind === 1) { td = clip(r.ln(190, .5), 50, 700); To = clip(180 + 25 * r.g(), 135, 250); h = clip(r.ln(18, .35), 8, 45); goal = r() < .5 ? r.in(70, 85) : r.in(48, 72); }
  else { td = clip(r.ln(28, .4), 10, 80); goal = r.in(45, 78); contact = r() < .45; To = contact ? r.in(150, 270) : r.in(150, 260); h = contact ? clip(r.ln(130, .5), 50, 400) : clip(r.ln(24, .35), 10, 60); }
  const beta = r() < .5 ? 1 : r.in(.2, 2), m = make(N, beta), G = m.G;
  let X = r() < .12 ? r.in(0, .06) : clip(r.ln(.9, .7), .1, 5); const D = r.ln(60, .5), w0 = r.in(.15, .8), sup = r.in(56, 68), col = r.in(.2, .6);
  const T0 = r() < .75 ? r.in(1, 9) : r.in(9, 22), oven0 = r() < .55 ? To : r.in(18, 40), warm = r.ln(9, .5);
  const swing = r() < .5 ? r.in(0, 14) : 0, period = r.in(6, 30), phase = r() * 6.28, depth = r() < .5 ? 0 : r.in(0, 1.6), room = r.in(5, 30);
  const Bi0 = .0059 * h * Math.sqrt(td), T = new Float64Array(N).fill(T0), d = new Float64Array(N);
  let Ts = T0, u = 0, t = 0, drift = 0, base = To, hd = 0, hd0 = 0, lid = 0, lidRate = kind === 0 ? .004 : .01, done = false, over = r.in(2, 40);
  const dtRec = kind === 2 ? .1 : kind === 1 ? .5 : 1, dt = Math.min(dtRec, td / (N * N * 2.4 * Math.max(1, G * .6))), pts = [], max = kind === 0 ? 1500 : kind === 1 ? 420 : 100; let next = 0;
  // Things people do: turn the oven up or down, lay foil over it, take it out for a while. Each happens once at some point of the cook.
  const about = T0 + (goal - T0), when = p => r() < p ? T0 + r() * (about - T0) : Infinity, big = kind === 0 ? 30 : 60;
  let turn1 = when(.2), turn2 = when(.12), tent = when(kind === 2 ? .04 : .15), away = when(.06); const by1 = (r() < .4 ? 1 : -1) * r.in(8, big), by2 = r.in(-big, big), tentH = r.in(.4, .85), tentX = r.in(.2, 1);
  for (; t < max; t += dt) {
    if (T[0] > turn1) { base += by1; turn1 = Infinity; } if (T[0] > turn2) { base = Math.max(75, base + by2); turn2 = Infinity; }
    if (T[0] > tent) { tent = Infinity; hd0 += Math.log(tentH); X *= tentX; lid = Math.max(lid, r.in(.5, 3)); }
    if (T[0] > away) { away = Infinity; lid = Math.max(lid, r.in(3, 20)); }
    drift += -drift * dt / 90 + r.g() * Math.sqrt(dt / 90) * (kind === 0 ? 4 : 3); hd += -hd * dt / 120 + r.g() * Math.sqrt(dt / 120) * .25;
    if (lid > 0) lid -= dt; else if (r() < lidRate * dt) lid = r.in(.3, kind === 0 ? 6 : 2);
    const heat = base + drift + swing * Math.sin(6.2832 * t / period + phase), warmed = oven0 + (heat - oven0) * (1 - Math.exp(-t / warm)), O = lid > 0 ? room + (warmed - room) * .3 : warmed;
    if (T[0] > wrapAt) { /* foil or paper */ X = .03; wrapAt = Infinity; lid = Math.max(lid, r.in(1, 8)); }
    const Bi = Bi0 * Math.exp(hd + hd0), out = (T[N - 1] + T[N - 2]) / 2, dry = u < D ? 1 : Math.exp(-(u - D) / (col * D)), w = X * dry * (w0 + (1 - w0) / (1 + Math.exp((sup - out) / 3))), Tn = T[N - 1];
    for (let j = 0; j < 2; j++) { const q = ps(Ts), f = Bi * (O - Ts - w * q) - 2 * N * (Ts - Tn), df = -Bi * (1 + w * q * 4283.6 / (Ts + 243.04) ** 2) - 2 * N; Ts -= f / df; }
    let fl = 0; const k = dt / td; for (let i = 0; i < N; i++) { const o = i < N - 1 ? m.g[i] * (T[i + 1] - T[i]) : G * 2 * N * (Ts - Tn); d[i] = (o - fl) / m.vol[i]; fl = o; } for (let i = 0; i < N; i++) T[i] += k * d[i];
    u += k * G * Bi * w * ps(Ts);
    if (t >= next) { next += dtRec; const di = Math.floor(depth), c = T[di] + (depth - di) * (T[di + 1] - T[di]); pts.push([+t.toFixed(3), Math.round(c * 20 + (r() - .5)) / 20]); if (c > goal + 6) break; }
  }
  // The app is often started later than the cook, and hears nothing for a while now and then.
  const late = r() < .55 ? 0 : r() ** 2 * Math.min(60, .5 * pts[pts.length - 1][0]); let p = pts.filter(q => q[0] >= late);
  if (r() < .15) { const a = r() * p[p.length - 1][0], b = a + r.in(1, 40); p = p.filter(q => q[0] < a || q[0] > b); }
  return { points: p, kind, goal };
}
module.exports = { cook, random };
