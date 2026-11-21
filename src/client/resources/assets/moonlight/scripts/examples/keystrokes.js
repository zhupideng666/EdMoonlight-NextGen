// keystrokes.js — WASD / mouse keys with CPS, press animation.
const m = script.module({ name: 'JS Keystrokes', category: 'Scripts' });
const size = m.slider('Key Size', 22, 14, 32, 1);
const clicks = { 0: [], 1: [] };

m.on('mouse', (button, down) => {
  if (down && clicks[button]) clicks[button].push(client.time());
});

function cps(b) {
  const now = client.time();
  const list = clicks[b];
  let n = 0;
  for (let i = list.length - 1; i >= 0; i--) {
    if (now - list[i] > 1000) list.splice(i, 1);
    else n++;
  }
  return n;
}

function key(id, label, x, y, w, hh, down) {
  const p = util.anim(id, down ? 1 : 0, 18);
  draw.panel(x, y, w, hh, 4);
  if (p > 0.01) draw.round(x, y, w, hh, 4, color.opacity(color.theme(), 0.85 * p));
  draw.text(label, x + w / 2, y + hh / 2, -1, { align: 'center', valign: 'middle', font: 'interSemiBold', size: 14 });
}

const h = m.hud({ name: 'JS Keystrokes', x: 6, y: 0.4, width: 72, height: 92 });
h.draw = function () {
  const s = size.get();
  const g = 2;
  this.width = s * 3 + g * 2;
  this.height = s * 3 + g * 2 + 18;
  key('w', 'W', s + g, 0, s, s, input.binding('forward'));
  key('a', 'A', 0, s + g, s, s, input.binding('left'));
  key('s', 'S', s + g, s + g, s, s, input.binding('back'));
  key('d', 'D', (s + g) * 2, s + g, s, s, input.binding('right'));
  const half = (this.width - g) / 2;
  key('lmb', cps(0) + ' CPS', 0, (s + g) * 2, half, s, input.mouseDown(0));
  key('rmb', cps(1) + ' CPS', half + g, (s + g) * 2, half, s, input.mouseDown(1));
  key('space', '—', 0, (s + g) * 3, this.width, 16, input.binding('jump'));
};
