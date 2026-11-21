// {{name}}.js — EdMoonlight JavaScript script. Full API: scripts/API.md
// Saving this file reloads it automatically (.script autoreload off to disable).

script.info({ author: 'me', version: '1.0', description: '{{name}}' });

const m = script.module({ name: '{{name}}', category: 'Scripts' });
const speed = m.slider('Speed', 1.0, 0.1, 5.0, 0.1);
const mode = m.mode('Mode', ['A', 'B'], 'A');

m.onEnable = function () {
  client.print('{{name}} enabled, mode ' + mode.get());
};

m.onTick = function () {
  // runs every client tick while the module is on
};

// A HUD element bound to the module (shown while the module is on, movable in the HUD editor)
const h = m.hud({ name: '{{name}}', width: 90, height: 18 });
const accent = h.color('Accent', color.theme());

h.draw = function (w, hgt) {
  draw.panel(0, 0, w, hgt, 5);
  draw.rect(0, 4, 2, hgt - 8, accent.get());
  draw.text('{{name}} ' + format('%.1f', speed.get()), 8, hgt / 2, -1, { valign: 'middle' });
};
