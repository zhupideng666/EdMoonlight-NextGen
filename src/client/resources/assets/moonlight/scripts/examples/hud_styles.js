// hud_styles.js — restyle built-in HUDs. hud.style(target, name, fn) adds `name` to that HUD's style list
// (Display → Island → Style, Arraylist → Styles, Notifications → Mode, Key Bind → Mode, ...). Pick it there.
// Targets: island arraylist notifications keybind playerlist targethud potion armor progressbar scoreboard
// Screen-space targets (island, arraylist, notifications, scoreboard) draw in screen coordinates.
// Widget targets (keybind, playerlist, targethud, potion, armor, progressbar) draw in local coordinates at their
// HUD-editor position; set ctx.width / ctx.height to the real size so the editor box follows.

// Island: a minimal pill showing whatever the built-in island would show (ctx.kind, title, description, progress ...)
const pill = hud.style('island', 'JS Pill', (ctx, mode) => {
  let text = ctx.title !== '' ? ctx.title : 'EdMoonlight';
  if (ctx.kind === 'scaffold') text = ctx.count + ' blocks';
  const sub = ctx.description;
  const w = Math.max(draw.textWidth(text, 'interSemiBold', 15), draw.textWidth(sub, 13)) + 24;
  const h = sub !== '' ? 30 : 20;
  const width = util.anim('island-w', w, 14);          // springs between sizes
  const x = (ctx.screenWidth - width) / 2;
  const y = ctx.offset;
  draw.panel(x, y, width, h, h / 2, color.alpha(0, mode.setting('Opacity')));
  draw.text(text, ctx.screenWidth / 2, y + (sub !== '' ? 9 : h / 2), -1, { font: 'interSemiBold', size: 15, align: 'center', valign: 'middle' });
  if (sub !== '') {
    draw.text(sub, ctx.screenWidth / 2, y + 21, color.alpha(-1, 160), { size: 13, align: 'center', valign: 'middle' });
  }
  if (ctx.progress > 0) {
    draw.round(x + 8, y + h - 3, (width - 16) * ctx.progress, 2, 1, color.theme());
  }
});
pill.slider('Opacity', 200, 0, 255, 5);

// Arraylist: right-aligned text with an accent bar, slides in/out with module.anim
hud.style('arraylist', 'JS Lines', (ctx, mode) => {
  let y = 4 + ctx.offsetY;
  const right = ctx.screenWidth - 4 + ctx.offsetX;
  ctx.modules.forEach((m, i) => {
    const text = m.name + (m.tag !== '' ? ' §7' + m.tag : '');
    const w = draw.textWidth(text, 15) + 8;
    const slide = (1 - m.anim) * (w + 6);
    const x = right - w + slide;
    draw.rect(x, y, w, 12 * m.anim, color.alpha(0, Math.floor(120 * m.anim)));
    draw.rect(right + slide, y, 2, 12 * m.anim, color.theme((i + 1) * 2));
    draw.text(text, x + 4, y + 6 * m.anim, color.opacity(color.theme((i + 1) * 2), m.anim), { size: 15, valign: 'middle' });
    y += 12 * m.anim;
  });
});

// Notifications: compact cards bottom-right with a time bar
hud.style('notifications', 'JS Cards', (ctx, mode) => {
  let y = ctx.screenHeight - 30;
  for (let i = ctx.list.length - 1; i >= 0; i--) {
    const n = ctx.list[i];
    const w = Math.max(draw.textWidth(n.title, 'interSemiBold', 14), draw.textWidth(n.description, 12)) + 16;
    const x = ctx.screenWidth - (w + 6) * animation.ease('outCubic', n.anim);
    draw.panel(x, y - 26 * n.anim, w, 24, 5);
    draw.rect(x, y - 26 * n.anim, 2, 24, n.color);
    draw.text(n.title, x + 8, y - 26 * n.anim + 4, -1, 'interSemiBold', 14);
    draw.text(n.description, x + 8, y - 26 * n.anim + 14, color.alpha(-1, 170), 12);
    draw.rect(x, y - 26 * n.anim + 23, w * n.progress, 1, color.alpha(n.color, 200));
    y -= 28 * n.anim;
  }
});

// Key Bind (widget): list of bound modules, lit when on
hud.style('keybind', 'JS Keys', (ctx, mode) => {
  const rows = ctx.modules;
  ctx.width = 110;
  ctx.height = 16 + rows.length * 11;
  draw.panel(0, 0, ctx.width, ctx.height, 5);
  draw.text('Keybinds', 6, 4, -1, 'interSemiBold', 14);
  rows.forEach((k, i) => {
    const y = 6 + (i + 1) * 11;
    draw.text(k.name, 6, y, k.enabled ? -1 : color.alpha(-1, 110), 13);
    draw.text('[' + k.key + ']', ctx.width - 6, y, k.enabled ? color.theme() : color.alpha(-1, 110), { size: 13, align: 'right' });
  });
});

// Target HUD (widget): head + health bar for the main target
hud.style('targethud', 'JS Bar', (ctx, mode) => {
  ctx.width = 130;
  ctx.height = 36;
  const t = ctx.target;
  if (!t) return;
  const a = t.anim;
  draw.panel(0, 0, ctx.width, ctx.height, 6, color.background(Math.floor(190 * a)));
  draw.head(t.raw, 5, 5, 26, true, a);
  draw.text(t.name, 36, 6, color.opacity(-1, a), 'interSemiBold', 15);
  const hp = t.health / Math.max(1, t.maxHealth);
  draw.round(36, 22, 88, 6, 3, color.alpha(0, Math.floor(100 * a)));
  draw.round(36, 22, 88 * util.anim('thp', hp, 8), 6, 3, color.opacity(color.health(hp), a));
});

// Scoreboard: same lines, cleaner card on the right edge
hud.style('scoreboard', 'JS Board', (ctx, mode) => {
  let w = draw.textWidth(ctx.title, 'interSemiBold', 15) + 16;
  for (let l of ctx.lines) w = Math.max(w, draw.textWidth(l.text, 14) + 16);
  const h = 20 + ctx.lines.length * 11;
  const x = ctx.screenWidth - w - 4;
  const y = (ctx.screenHeight - h) / 2;
  draw.panel(x, y, w, h, 6);
  draw.text(ctx.title, x + w / 2, y + 5, -1, { font: 'interSemiBold', size: 15, align: 'center' });
  ctx.lines.forEach((l, i) => {
    draw.text(l.text, x + 8, y + 9 + (i + 1) * 11, -1, 14);
  });
});
