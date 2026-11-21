// chest_view.js — custom Silent Chest View animations (Player → ChestStealer, Silent + Silent Chest View on).
// chest.view(...) adds a mode to "View Animation"; chest.click(...) adds a mode to "Click Effect".
// The built-in effects are callable too: animation.ripple / animation.press / animation.popOpen ...

// Popup: slide down from above the chest while fading in, no scaling.
// ctx.value = built-in progress (0..1, overshoots a little when opening), ctx.alpha, ctx.opening, ctx.t (0..1 of the current phase)
// Return {value, alpha, scale, x, y} (any field may be left out) or null to keep the built-in "Pop".
const slide = chest.view('JS Slide', (ctx, mode) => {
  const e = animation.ease(ctx.opening ? 'outBack' : 'inCubic', ctx.opening ? ctx.t : 1 - ctx.t);
  return {
    value: 1,                                   // keep the window full size
    alpha: Math.min(1, e * 1.3),
    y: -(1 - e) * mode.setting('Distance')      // start above, settle on the lid
  };
});
slide.slider('Distance', 30, 0, 120, 2);

// Click: an expanding ring with four sparks, optionally on top of the built-in ripple.
// ctx.x / ctx.y slot centre, ctx.size slot size, ctx.progress 0..1, ctx.elapsed ms, ctx.alpha popup alpha, ctx.item
const sparkle = chest.click('JS Sparkle', (ctx, mode) => {
  if (mode.setting('With Ripple')) {
    animation.ripple(ctx.x, ctx.y, ctx.size, ctx.progress, color.alpha(-1, Math.floor(255 * ctx.alpha)));
  }
  const p = animation.ease('outCubic', ctx.progress);
  const a = Math.floor(255 * (1 - ctx.progress) * ctx.alpha);
  const c = color.alpha(mode.setting('Color'), a);
  draw.arc(ctx.x, ctx.y, ctx.size * (0.3 + 0.4 * p), 0, 360, 1.2, c);
  const r1 = ctx.size * (0.35 + 0.3 * p);
  const r2 = ctx.size * (0.5 + 0.4 * p);
  for (let i = 0; i < 4; i++) {
    const ang = (45 + i * 90) * Math.PI / 180;
    draw.line(ctx.x + Math.cos(ang) * r1, ctx.y + Math.sin(ang) * r1, ctx.x + Math.cos(ang) * r2, ctx.y + Math.sin(ang) * r2, 1.2, c);
  }
});
sparkle.color('Color', '#FFD27A');
sparkle.bool('With Ripple', true);

// The same building blocks work anywhere, e.g. a HUD card that pops like the chest view:
const m = script.module({ name: 'Pop Demo', category: 'Scripts' });
const h = m.hud({ name: 'Pop Demo', x: 0.5, y: 0.3, width: 120, height: 30 });
const pop = animation.pop();        // default 260 ms open / 170 ms close, same curve as Silent Chest View
const clicks = [];
m.on('mouse', (button, down) => {
  if (down && button === 0) clicks.push(client.time());
});
h.draw = function (w, hh) {
  pop.set(input.binding('sneak') || draw.editing());    // hold sneak to open
  if (!pop.visible()) return;
  const k = pop.scale();
  draw.push();
  draw.translate(w / 2, hh / 2);
  draw.scale(k);
  draw.translate(-w / 2, -hh / 2);
  draw.panel(0, 0, w, hh, 6, color.background(Math.floor(200 * pop.alpha())));
  draw.text('click me', w / 2, hh / 2, color.opacity(-1, pop.alpha()), { align: 'center', valign: 'middle' });
  for (let i = clicks.length - 1; i >= 0; i--) {
    const age = client.time() - clicks[i];
    if (age > animation.RIPPLE_MS) clicks.splice(i, 1);
    else animation.ripple(w / 2, hh / 2, hh, age / animation.RIPPLE_MS, color.theme());
  }
  draw.pop();
};
