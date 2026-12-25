// When the meat will reach a temperature. The app has the same method in Forecast.kt; its ForecastTest keeps the two in step.
//
// It boils the cook so far down to 14 numbers, such as how fast the meat warmed over the last 6, 15 and 40 minutes, and a small
// neural network that has seen thousands of cooks turns those into a time and how sure it is. What it learned is in forecast.txt.
// Ambient is left out on purpose: the sensor sits against the meat and reads so far below the oven that it misleads more than it helps.
const Forecast = (() => {
  const WINDOWS = [6, 15, 40, 100, 240], LEAST = 3, STEPS = 12;     // minutes, minutes, points drawn on the way

  /** points: [minutes, meat], oldest first. Everything that doesn't depend on the target. */
  function sofar(points) {
    // Before the lowest reading the probe wasn't in the meat yet.
    let lowest = 0;
    points.forEach((p, i) => { if (p[1] < points[lowest][1]) lowest = i; });
    points = points.slice(lowest);
    const end = points[points.length - 1][0], length = end - points[0][0];
    if (length < LEAST || points.length < 4) return null;
    // One value per step, averaged; gaps filled in a straight line.
    const step = Math.max(.5, length / 400), n = Math.floor(length / step) + 1;
    const meat = new Float64Array(n), count = new Float64Array(n);
    for (const p of points) { const i = Math.max(0, n - 1 - Math.floor((end - p[0]) / step + .5)); meat[i] += p[1]; count[i]++; }
    let before = -1;
    for (let i = 0; i < n; i++) if (count[i]) {
      meat[i] /= count[i];
      for (let j = before + 1; j < i; j++) {
        const b = before < 0 ? i : before, f = before < 0 ? 1 : (j - before) / (i - before);
        meat[j] = meat[b] + (meat[i] - meat[b]) * f;
      }
      before = i;
    }
    // A straight line through the last so many minutes: its value now, and the change per minute.
    const line = minutes => {
      const m = Math.max(3, Math.min(n, Math.floor(minutes / step) + 1)), c = (m - 1) / 2;
      let a = 0, b = 0, mean = 0;
      for (let i = 0; i < m; i++) { const y = meat[n - m + i]; a += (i - c) * y; b += (i - c) * (i - c); mean += y / m; }
      return [mean + a / b * c, a / b / step];
    };
    const at = part => { const x = part * (n - 1), i = Math.floor(x); return i + 1 < n ? meat[i] + (meat[i + 1] - meat[i]) * (x - i) : meat[n - 1]; };
    return { length, now: line(WINDOWS[0])[0], low: Math.min(...meat), rates: WINDOWS.map(w => line(w)[1]), shape: [.2, .4, .6, .8].map(at) };
  }

  function features(s, goal) {
    const log = v => Math.log(Math.max(v, 1e-3));
    return [
      log(goal - s.now), log(s.length), s.now / 50, goal / 50, log(s.now - s.low + .3),
      ...s.rates.map(r => log(Math.max(r, 0) + .01)), ...s.shape.map(v => (s.now - v) / (s.now - s.low + .5)),
    ];
  }

  /** One line per block of numbers: its name, then the numbers. */
  const parse = text => Object.fromEntries(text.trim().split(/\r?\n/).filter(l => l[0] !== "#").map(l => l.split(" ")).map(([name, ...v]) => [name, v.map(Number)]));

  /** Two layers, and a shortcut straight from the input. Answers with logs of minutes: early, middle and late. */
  function run(v, features) {
    const x = features.map((f, i) => Math.min(6, Math.max(-6, (f - v.mean[i]) / v.spread[i])));
    const layer = (x, w, bias) => Array.from({ length: w.length / x.length }, (_, i) => { let s = bias ? bias[i] : 0; for (let j = 0; j < x.length; j++) s += w[i * x.length + j] * x[j]; return s; });
    const deep = layer(layer(layer(x, v.a, v.a0).map(Math.tanh), v.b, v.b0).map(Math.tanh), v.c, v.c0), short = layer(x, v.s);
    const o = deep.map((d, i) => d + short[i]), up = i => Math.log(1 + Math.exp(o[i]));
    return [o[2] - v.wide[0] * (up(1) + up(0)), o[2], o[2] + v.wide[0] * (up(3) + up(4))];
  }

  /** Minutes from now: { low, mid, high, path }, or { state: "early" | "done" }. It is ready between low and high four times out of five. */
  function forecast(net, points, goal) {
    const s = sofar(points), meat = points[points.length - 1][1];
    if (!s) return { state: "early" };
    if (meat >= goal) return { state: "done" };
    const q = run(net, features(s, goal)), mid = Math.exp(q[1]), path = [[0, meat]];
    // The way there, drawn through the times for the temperatures in between.
    for (let i = 1, last = 0; i < STEPS; i++) { const g = meat + (goal - meat) * i / STEPS; last = Math.max(last, Math.min(mid, Math.exp(run(net, features(s, g))[1]))); path.push([last, g]); }
    path.push([mid, goal]);
    return { state: "ok", low: Math.exp(q[0]), mid, high: Math.exp(q[2]), path };
  }
  return { sofar, features, parse, forecast };
})();
if (typeof module !== "undefined") module.exports = Forecast;
