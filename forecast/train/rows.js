// What the network learns from: moments in cooks, each as the 14 numbers of forecast.js and how long it really took.
//   node rows.js <folder with index.csv and one CSV per cook> <out> <moments per cook>
//   node rows.js made-up <out> <moments per cook> <from> <to>
// index.csv needs name, kind (slow, roast or fast) and typical_target_c; cook_id keeps several probes in one cook together.
const fs = require("fs"), path = require("path"), F = require("../forecast.js"), { cook, random } = require("./cooks.js");
const [from, out, per, a, b] = process.argv.slice(2), KINDS = ["slow", "roast", "fast"], clip = (v, a, b) => Math.min(b, Math.max(a, v));
const hash = s => { let h = 2166136261; for (const c of s) h = Math.imul(h ^ c.charCodeAt(0), 16777619) >>> 0; return h; };
const cells = l => { const o = []; let c = "", q = false; for (const ch of l) { if (ch === '"') q = !q; else if (ch === "," && !q) { o.push(c); c = ""; } else c += ch; } return [...o, c]; };
const table = f => { const [h, ...rows] = fs.readFileSync(f, "utf8").trim().split(/\r?\n/).map(cells); return rows.map(r => Object.fromEntries(h.map((k, i) => [k, r[i]]))); };

function* cooks() {
  if (from === "made-up") for (let i = +a; i < +b; i++) { const c = cook(i); yield { name: "" + i, group: "" + i, kind: c.kind, target: c.goal, points: c.points, made: true }; }
  else for (const r of table(path.join(from, "index.csv"))) {
    if (r.quality === "poor" || r.url?.includes("thingspeak")) continue;    // recordings that are left out on purpose
    let points = table(path.join(from, r.name + ".csv")).filter(p => p.core_c !== "").map(p => [+p.minutes, +p.core_c]);
    if (+r.off_heat_min > 0) points = points.filter(p => p[0] <= +r.off_heat_min);
    yield { name: r.name, group: r.cook_id || r.name, kind: KINDS.indexOf(r.kind), target: +r.typical_target_c, points };
  }
}
const X = []; let count = 0;
for (const c of cooks()) {
  const all = c.points; if (all.length < 8) continue; count++;
  const u = random(hash(c.name)), first = all[0], top = Math.max(...all.map(p => p[1])), typical = c.target || top - 1, hit = g => all.find(p => p[1] >= g)?.[0] ?? Infinity;
  const last = c.made ? all[all.length - 1][0] : all.find(p => p[1] >= top - .05)[0];     // nobody knows how a cook that was stopped would have gone on
  // What it says at minute t, when the app was opened at minute start. exam: only for scoring.
  function moment(start, t, goal, end, exam) {
    const seen = all.filter(p => p[0] >= start && p[0] <= t); if (seen.length < 4) return;
    const s = F.sofar(seen), left = end - seen[seen.length - 1][0]; if (!s || goal - s.now < .3 || left <= 0) return;
    X.push([...F.features(s, goal), Math.log(Math.max(.3, left)), isFinite(hit(goal)) ? 1 : 0, exam ? 1 : 0, hash(c.group) % 5, c.kind]);
  }
  for (let i = 0; i < +per; i++) {
    const target = clip(u() < .7 ? typical + u.in(-3, 3) : first[1] + 15 + u() * Math.max(5, typical - first[1] - 15), 30, 100), goal = Math.round(2 * (u() < .7 ? target : first[1] + u() * (target - first[1]))) / 2;
    const end = Math.min(hit(goal), last), start = first[0] + (u() < .6 ? 0 : u() ** 2 * Math.min(60, .4 * (end - first[0])));     // the app is often opened late
    if (end - start > 4) moment(start, start + 3 + (end - start - 3.5) * u() ** (u() < .5 ? 1 : 2), goal, end, false);
  }
  // The exam is what the user asks: the target of that cook, all the way through.
  const end = hit(typical); if (!c.made && isFinite(end)) for (let i = 1; i <= 40; i++) moment(first[0], first[0] + (end - first[0]) * i / 41, typical, end, true);
}
fs.writeFileSync(out, Buffer.from(Float32Array.from(X.flat()).buffer)); console.log(out, X.length, "moments in", count, "cooks");
