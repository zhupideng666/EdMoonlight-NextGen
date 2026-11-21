// scaffold_counter.js — custom Scaffold block counters.
// Each scaffold.counter(...) adds a mode to Movement → Scaffold → "Counter". Pick it there.
// ctx: blocks (all blocks), stack (current stack), item (stack object or null), anim (0..1 fade in/out),
//      enabled (Scaffold on), cx / cy (screen centre), width / height, partialTicks.

const pill = scaffold.counter('JS Pill', (ctx, mode) => {
  const text = ctx.blocks + ' blocks';
  const w = draw.textWidth(text, 'interSemiBold', 15) + 30;
  const h = 20;
  const x = ctx.cx - w / 2;
  const y = ctx.cy + mode.setting('Offset Y') + (1 - ctx.anim) * 8;   // slides up while fading in
  const low = ctx.blocks < mode.setting('Warn Below');

  draw.push();
  draw.translate(ctx.cx, y + h / 2);
  draw.scale(0.9 + 0.1 * ctx.anim);
  draw.translate(-ctx.cx, -(y + h / 2));
  draw.panel(x, y, w, h, h / 2, color.background(Math.floor(170 * ctx.anim)));
  if (ctx.item) draw.item(ctx.item, x + 4, y + 2, 16, false);
  const c = low ? color.RED : color.theme();
  draw.text(text, x + 24, y + h / 2, color.opacity(c, ctx.anim), { font: 'interSemiBold', size: 15, valign: 'middle' });
  draw.pop();
});
pill.slider('Offset Y', 24, -80, 120, 1);
pill.slider('Warn Below', 16, 0, 64, 1);

scaffold.counter('JS Bar', (ctx, mode) => {
  const w = 90;
  const h = 4;
  const x = ctx.cx - w / 2;
  const y = ctx.cy + 14;
  const fill = util.anim('bar', Math.min(1, ctx.blocks / mode.setting('Full At')), 12);
  draw.round(x, y, w, h, 2, color.alpha(0, Math.floor(120 * ctx.anim)));
  draw.gradient(x, y, w * fill, h, color.opacity(color.theme(0), ctx.anim), color.opacity(color.theme(8), ctx.anim), false, 2);
  draw.text(String(ctx.blocks), ctx.cx, y + 7, color.opacity(-1, ctx.anim), { size: 13, align: 'center' });
}).slider('Full At', 128, 16, 512, 16);
