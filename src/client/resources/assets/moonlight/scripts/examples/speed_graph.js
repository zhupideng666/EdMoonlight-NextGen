// speed_graph.js — rolling BPS graph drawn with draw.polygon, saved peak in storage.
const m = script.module({ name: 'JS Speed Graph', category: 'Scripts' });
const samples = [];
const maxN = 80;
let peak = storage.get('peak', 0);

m.onTick = function () {
  if (!player.exists()) return;
  const v = player.bps();
  samples.push(v);
  if (samples.length > maxN) samples.splice(0, 1);
  if (v > peak) {
    peak = v;
    storage.set('peak', peak);
  }
};

const h = m.hud({ name: 'JS Speed Graph', x: 6, y: 0.7, width: 120, height: 46 });
h.draw = function (w, hh) {
  draw.panel(0, 0, w, hh, 5);
  let top = 0.1;
  for (let v of samples) top = Math.max(top, v);
  const pts = [4, hh - 4];
  samples.forEach((v, i) => {
    pts.push(4 + i / (maxN - 1) * (w - 8));
    pts.push(hh - 4 - v / top * (hh - 18));
  });
  pts.push(4 + (samples.length - 1) / (maxN - 1) * (w - 8));
  pts.push(hh - 4);
  if (samples.length > 1) draw.polygon(pts, color.opacity(color.theme(), 0.35), true);
  const now = samples[samples.length - 1] || 0;
  draw.text(format('%.2f bps', now), 5, 4, -1, 'interSemiBold', 13);
  draw.text(format('peak %.1f', peak), w - 5, 4, color.alpha(-1, 140), { size: 12, align: 'right' });
};
