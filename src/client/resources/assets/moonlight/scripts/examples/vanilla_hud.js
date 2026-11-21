// vanilla_hud.js — replaces the vanilla hotbar / health / food with a custom one.
// hud.vanilla(part, false) hides a vanilla part; it comes back automatically when the module or script is off.
const m = script.module({ name: 'JS Hotbar', category: 'Scripts' });
const hideStats = m.bool('Replace Health/Food', true);

m.onEnable = function () {
  hud.vanilla('hotbar', false);
  if (hideStats.get()) hud.vanilla('stats', false);
};

m.onDisable = function () {
  hud.vanilla('hotbar', true);
  hud.vanilla('stats', true);
};

m.onRender2D = function (pt, sw, sh) {
  if (!player.exists()) return;
  const slot = 20;
  const w = 20 * 9 + 8;
  const x = sw / 2 - w / 2;
  const y = sh - slot - 8;
  draw.panel(x, y, w, slot + 4, 6);
  const sel = util.anim('slot', inventory.slot(), 20);
  draw.round(x + 4 + sel * slot, y + 2, slot, slot, 4, color.opacity(color.theme(), 0.6));
  for (let i = 0; i < 9; i++) {
    const s = inventory.stack(i);
    if (s) draw.item(s, x + 6 + i * slot, y + 4, 16);
  }
  if (hideStats.get()) {
    const hp = player.health() / player.maxHealth();
    const food = player.food() / 20;
    draw.round(x, y - 8, w / 2 - 2, 4, 2, color.alpha(0, 100));
    draw.round(x, y - 8, (w / 2 - 2) * util.anim('hp', hp, 10), 4, 2, color.health(hp));
    draw.round(x + w / 2 + 2, y - 8, w / 2 - 2, 4, 2, color.alpha(0, 100));
    draw.round(x + w / 2 + 2, y - 8, (w / 2 - 2) * food, 4, 2, '#E8A84C');
  }
};
