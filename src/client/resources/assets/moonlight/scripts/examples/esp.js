// esp.js — 3D boxes + tracers in render3D, name labels projected to the screen in render2D.
const m = script.module({ name: 'JS ESP', category: 'Scripts' });
const boxes = m.bool('Boxes', true);
const tracers = m.bool('Tracers', false);
const labels = m.bool('Labels', true);
const col = m.color('Color', '#7AA2FF');

function targets() {
  return world.players().filter(p => p !== player.raw() && !client.isBot(p));
}

m.onRender3D = function () {
  for (let p of targets()) {
    const c = client.isFriend(p) ? color.GREEN : col.get();
    if (boxes.get()) render.entity(p, color.alpha(c, 200), true, false);
    if (tracers.get()) render.tracer(p, color.alpha(c, 160), 1.5);
  }
};

m.onRender2D = function () {
  if (!labels.get()) return;
  for (let p of targets()) {
    const pos = render.project(p);
    if (pos) {
      const info = entity.info(p);
      const text = info.name + format('  %.0f', info.health);
      const w = draw.textWidth(text, 13) + 8;
      draw.panel(pos.x - w / 2, pos.y - 12, w, 12, 3, null, false, false);
      draw.text(text, pos.x, pos.y - 6, -1, { align: 'center', valign: 'middle', size: 13 });
    }
  }
};
