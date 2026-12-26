// Made-up cooks: heat goes from the oven through the surface and four layers of meat to the middle. Water evaporating off
// the surface holds the temperature back until the surface dries, which is the stall. Oven, size, moisture and what people
// do on the way are drawn at random.
// cook(seed) gives { points: [minutes, meat], kind: 0 slow, 1 roast, 2 fast, goal }
//
// Temperatures are in °C and times in minutes. Layer 0 is the middle of the meat.

const SLOW = 0;
const ROAST = 1;
const LAYERS = 4;
const FULL_TURN = 6.2832;

const clip = (value, low, high) => Math.min(high, Math.max(low, value));

/** The vapour pressure of water, in kPa. */
const vapourPressure = temperature => 0.61094 * Math.exp((17.625 * temperature) / (temperature + 243.04));

/** Random numbers from 0 to 1, always the same ones for a seed (mulberry32). */
function random(seed) {
  let state = seed >>> 0;
  const draw = () => {
    state = (state + 0x6d2b79f5) >>> 0;
    let t = state;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
  draw.in = (low, high) => low + (high - low) * draw();
  draw.normal = () => Math.sqrt(-2 * Math.log(draw() + 1e-12)) * Math.cos(FULL_TURN * draw());
  /** Around [middle], never below zero, and now and then much higher. */
  draw.lognormal = (middle, spread) => middle * Math.exp(spread * draw.normal());
  return draw;
}

/**
 * Layers of equal thickness: their volumes, and how well each one conducts to the next.
 * [roundness] is 0 for a slab, 1 for a cylinder and 2 for a ball.
 */
function makeLayers(roundness) {
  const edge = i => i / LAYERS;
  const volume = [];
  const conduction = [];
  for (let i = 0; i < LAYERS; i++) volume.push(edge(i + 1) ** (roundness + 1) - edge(i) ** (roundness + 1));
  for (let i = 1; i < LAYERS; i++) conduction.push((roundness + 1) * edge(i) ** roundness * LAYERS);
  return { volume, conduction, surface: roundness + 1 };
}

/**
 * What is cooked and how. [heatTime] is how long heat takes through the meat, [transfer] how well the oven or the pan
 * hands its heat over (W/m²K), and [wrapAt] the temperature at which the meat is wrapped in foil or paper.
 */
function drawPlan(draw, kind) {
  let wrapAt = Infinity;
  if (kind === SLOW) {
    const heatTime = clip(draw.lognormal(270, 0.5), 70, 900);
    const oven = clip(110 + 14 * draw.normal(), 80, 145);
    const transfer = clip(draw.lognormal(15, 0.4), 6, 40);
    const goal = draw() < 0.55 ? draw.in(86, 97) : draw.in(50, 78);
    if (goal > 85 && draw() < 0.4) wrapAt = draw.in(62, 78);
    return { heatTime, oven, transfer, goal, wrapAt };
  }
  if (kind === ROAST) {
    const heatTime = clip(draw.lognormal(190, 0.5), 50, 700);
    const oven = clip(180 + 25 * draw.normal(), 135, 250);
    const transfer = clip(draw.lognormal(18, 0.35), 8, 45);
    const goal = draw() < 0.5 ? draw.in(70, 85) : draw.in(48, 72);
    return { heatTime, oven, transfer, goal, wrapAt };
  }
  const heatTime = clip(draw.lognormal(28, 0.4), 10, 80);
  const goal = draw.in(45, 78);
  const inPan = draw() < 0.45;
  const oven = inPan ? draw.in(150, 270) : draw.in(150, 260);
  const transfer = inPan ? clip(draw.lognormal(130, 0.5), 50, 400) : clip(draw.lognormal(24, 0.35), 10, 60);
  return { heatTime, oven, transfer, goal, wrapAt };
}

function cook(seed) {
  const draw = random(seed);
  const kind = seed % 3;
  const { heatTime, oven, transfer, goal, ...plan } = drawPlan(draw, kind);
  let wrapAt = plan.wrapAt;
  const layers = makeLayers(draw() < 0.5 ? 1 : draw.in(0.2, 2));

  // How strongly evaporation cools the surface, how much can evaporate before that dries, and how fast it dries then.
  let evaporation = draw() < 0.12 ? draw.in(0, 0.06) : clip(draw.lognormal(0.9, 0.7), 0.1, 5);
  const water = draw.lognormal(60, 0.5);
  // Until the outer layers pass [sweatsAt], only this share of it evaporates.
  const shareBefore = draw.in(0.15, 0.8);
  const sweatsAt = draw.in(56, 68);
  const drying = draw.in(0.2, 0.6);

  const meatAtStart = draw() < 0.75 ? draw.in(1, 9) : draw.in(9, 22);
  const ovenAtStart = draw() < 0.55 ? oven : draw.in(18, 40);
  const ovenWarmsIn = draw.lognormal(9, 0.5);
  // The thermostat turns the oven on and off.
  const swing = draw() < 0.5 ? draw.in(0, 14) : 0;
  const swingPeriod = draw.in(6, 30);
  const swingPhase = draw() * 6.28;
  // How many layers the probe is away from the middle.
  const probeOff = draw() < 0.5 ? 0 : draw.in(0, 1.6);
  const room = draw.in(5, 30);
  draw(); // Nothing uses this one. It keeps every seed's cook the same as the one that the network learned from.

  const step = kind === SLOW ? 1 : kind === ROAST ? 0.5 : 0.1; // between two readings
  const longest = kind === SLOW ? 1500 : kind === ROAST ? 420 : 100;
  const dt = Math.min(step, heatTime / (LAYERS * LAYERS * 2.4 * Math.max(1, layers.surface * 0.6)));

  // Things people do: turn the oven up or down, lay foil over the meat, take it out for a while. Each happens at most
  // once, when the middle of the meat gets to a temperature on the way to the goal.
  const sometimes = chance => (draw() < chance ? meatAtStart + draw() * (goal - meatAtStart) : Infinity);
  let turnAt = sometimes(0.2);
  let turnAgainAt = sometimes(0.12);
  let foilAt = sometimes(kind === SLOW || kind === ROAST ? 0.15 : 0.04);
  let takeOutAt = sometimes(0.06);
  const biggestTurn = kind === SLOW ? 30 : 60;
  const turnBy = (draw() < 0.4 ? 1 : -1) * draw.in(8, biggestTurn);
  const turnAgainBy = draw.in(-biggestTurn, biggestTurn);
  const heatUnderFoil = draw.in(0.4, 0.85);
  const evaporationUnderFoil = draw.in(0.2, 1);

  const meat = new Float64Array(LAYERS).fill(meatAtStart);
  const change = new Float64Array(LAYERS);
  const biot = 0.0059 * transfer * Math.sqrt(heatTime); // how easily heat gets in, compared with how easily it goes on inside
  const points = [];
  let surface = meatAtStart;
  let evaporated = 0;
  let setTo = oven;
  let ovenDrift = 0;
  let transferDrift = 0; // both of these are logarithms
  let foil = 0;
  let openFor = 0; // minutes that the lid stays open, or that the meat is out
  let nextReading = 0;

  for (let t = 0; t < longest; t += dt) {
    if (meat[0] > turnAt) {
      turnAt = Infinity;
      setTo += turnBy;
    }
    if (meat[0] > turnAgainAt) {
      turnAgainAt = Infinity;
      setTo = Math.max(75, setTo + turnAgainBy);
    }
    if (meat[0] > foilAt) {
      foilAt = Infinity;
      foil = Math.log(heatUnderFoil);
      evaporation *= evaporationUnderFoil;
      openFor = Math.max(openFor, draw.in(0.5, 3));
    }
    if (meat[0] > takeOutAt) {
      takeOutAt = Infinity;
      openFor = Math.max(openFor, draw.in(3, 20));
    }
    ovenDrift += (-ovenDrift * dt) / 90 + draw.normal() * Math.sqrt(dt / 90) * (kind === SLOW ? 4 : 3);
    transferDrift += (-transferDrift * dt) / 120 + draw.normal() * Math.sqrt(dt / 120) * 0.25;
    if (openFor > 0) openFor -= dt;
    else if (draw() < (kind === SLOW ? 0.004 : 0.01) * dt) openFor = draw.in(0.3, kind === SLOW ? 6 : 2);

    const wanted = setTo + ovenDrift + swing * Math.sin((FULL_TURN * t) / swingPeriod + swingPhase);
    const inside = ovenAtStart + (wanted - ovenAtStart) * (1 - Math.exp(-t / ovenWarmsIn));
    const air = openFor > 0 ? room + (inside - room) * 0.3 : inside;
    if (meat[0] > wrapAt) {
      wrapAt = Infinity;
      evaporation = 0.03;
      openFor = Math.max(openFor, draw.in(1, 8));
    }

    const heating = biot * Math.exp(transferDrift + foil);
    const outer = (meat[LAYERS - 1] + meat[LAYERS - 2]) / 2;
    const wetness = evaporated < water ? 1 : Math.exp(-(evaporated - water) / (drying * water));
    const sweating = shareBefore + (1 - shareBefore) / (1 + Math.exp((sweatsAt - outer) / 3));
    const cooling = evaporation * wetness * sweating;

    // The surface gets the temperature at which the heat that arrives is what evaporates and goes on into the meat
    // (two steps of Newton's method).
    const outermost = meat[LAYERS - 1];
    for (let i = 0; i < 2; i++) {
      const pressure = vapourPressure(surface);
      const sum = heating * (air - surface - cooling * pressure) - 2 * LAYERS * (surface - outermost);
      const slope = -heating * (1 + (cooling * pressure * 4283.6) / (surface + 243.04) ** 2) - 2 * LAYERS;
      surface -= sum / slope;
    }

    let fromInside = 0;
    for (let i = 0; i < LAYERS; i++) {
      const fromOutside =
        i < LAYERS - 1
          ? layers.conduction[i] * (meat[i + 1] - meat[i])
          : layers.surface * 2 * LAYERS * (surface - outermost);
      change[i] = (fromOutside - fromInside) / layers.volume[i];
      fromInside = fromOutside;
    }
    for (let i = 0; i < LAYERS; i++) meat[i] += (dt / heatTime) * change[i];
    evaporated += (dt / heatTime) * layers.surface * heating * cooling * vapourPressure(surface);

    if (t >= nextReading) {
      nextReading += step;
      const layer = Math.floor(probeOff);
      const probe = meat[layer] + (probeOff - layer) * (meat[layer + 1] - meat[layer]);
      points.push([+t.toFixed(3), Math.round(probe * 20 + (draw() - 0.5)) / 20]);
      if (probe > goal + 6) break;
    }
  }
  return { points: asHeard(draw, points), kind, goal };
}

/** The app is often started later than the cook, and hears nothing for a while now and then. */
function asHeard(draw, points) {
  const end = points[points.length - 1][0];
  const start = draw() < 0.55 ? 0 : draw() ** 2 * Math.min(60, 0.5 * end);
  const heard = points.filter(([t]) => t >= start);
  if (draw() >= 0.15) return heard;
  const from = draw() * heard[heard.length - 1][0];
  const to = from + draw.in(1, 40);
  return heard.filter(([t]) => t < from || t > to);
}

module.exports = { cook, random };
