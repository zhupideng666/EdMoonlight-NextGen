// targethud.js — animated target card: head, name, health bar, armor, distance, win/lose hint.
const m = script.module({ name: 'JS TargetHUD', category: 'Scripts' });
const range = m.slider('Range', 6, 3, 12, 0.5);
const showArmor = m.bool('Armor', true);

let last = null;
let lastSeen = 0;

const h = m.hud({ name: 'JS TargetHUD', x: 0.55, y: 0.6, width: 140, height: 44 });
h.draw = function (w, hh) {
  const t = client.target() || world.nearest(range.get(), 'player');
  if (t) {
    last = t;
    lastSeen = client.time();
  }
  const show = (client.time() - lastSeen < 600 && last !== null) || draw.editing();
  const a = util.anim('show', show ? 1 : 0, 14);
  if (a < 0.01) return;
  const target = last || player.raw();
  const info = entity.info(target);

  draw.push();
  draw.translate(w / 2, hh / 2);
  draw.scale(0.85 + 0.15 * a);
  draw.translate(-w / 2, -hh / 2);

  draw.panel(0, 0, w, hh, 6, color.background(Math.floor(170 * a)));
  draw.head(target, 6, 6, 32, true, a);
  draw.text(info.name, 44, 6, color.alpha(-1, Math.floor(255 * a)), 'interSemiBold', 15);

  const hp = info.health / Math.max(1, info.maxHealth);
  const bar = util.anim('hp', hp, 8, hp);
  draw.round(44, 20, w - 50, 5, 2.5, color.alpha(0, Math.floor(90 * a)));
  draw.round(44, 20, (w - 50) * bar, 5, 2.5, color.opacity(color.health(hp), a));

  const details = format('%.1f hp  %.1fm', info.health, player.distance(target));
  const mine = player.health() / player.maxHealth();
  const hint = mine >= hp ? '§aW' : '§cL';
  draw.text(details + '  ' + hint, 44, 29, color.alpha(-1, Math.floor(170 * a)), 12);

  if (showArmor.get()) {
    const slots = ['head', 'chest', 'legs', 'feet'];
    for (let i = 0; i < 4; i++) {
      const s = entity.equipment(target, slots[i]);
      if (s) draw.item(s, w - 4 - (4 - i) * 11, 31, 10, false);
    }
  }
  draw.pop();
};
