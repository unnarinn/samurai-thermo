// node cases.js : cooks with the web page's answers, for the app's ForecastTest. Run it after every change to forecast.js or forecast.txt.
const fs = require("fs"), path = require("path"), F = require("../forecast.js"), { cook } = require("./cooks.js"), app = path.join(__dirname, "../../android/app/src");
const net = F.parse(fs.readFileSync(path.join(app, "main/resources/forecast.txt"), "utf8")), out = [], short = v => +v.toFixed(3);
function add(goal, points) {
  const f = F.forecast(net, points, goal);
  out.push(["case", goal, f.state, ...(f.state === "ok" ? [f.low, f.mid, f.high].map(short) : [])].join(","), ...points.map(p => p.join(",") + ",90"));
}
for (let i = 0; i < 24; i++) {
  const c = cook(9e6 + i), done = c.points.findIndex(p => p[1] >= c.goal), part = [.15, .4, .7, .95][i % 4];
  // Every other reading, at times that are never exactly between two steps, where rounding decides.
  const points = c.points.slice(0, Math.ceil((done < 0 ? c.points.length : done) * part)).filter((_, i) => i % 2 === 0).map(p => [short(p[0] * 1.0007), p[1]]);
  if (points.length > 1) add(Math.round(c.goal), points);
}
add(60, Array.from({ length: 40 }, (_, i) => [i, 55 + i / 5]));
add(60, Array.from({ length: 5 }, (_, i) => [i / 2, 8]));
fs.writeFileSync(path.join(app, "test/resources/forecasts.csv"), out.join("\n") + "\n");
console.log(out.filter(l => l.startsWith("case")).length, "cases");
