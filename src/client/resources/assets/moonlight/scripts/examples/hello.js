// hello.js — a small tour of the EdMoonlight JavaScript API.
// Turn "Hello" on in ClickGUI → Scripts. Edit and save this file: it reloads by itself.
// More examples: scripts/examples (move one up into scripts/ to load it). API: scripts/API.md

script.info({ author: 'EdMoonlight', version: '1.0', description: 'Info card + sprint helper demo' });

const m = script.module({ name: 'Hello', category: 'Scripts', description: 'JS demo: info card HUD' });
const showSpeed = m.bool('Show Speed', true);
const showPing = m.bool('Show Ping', true);
const style = m.mode('Accent', ['Theme', 'Rainbow', 'Custom'], 'Theme');
const custom = m.color('Custom Color', '#7AA2FF', null);
custom.visible(() => style.get() === 'Custom');

let joined = 0;

m.onEnable = function () {
  joined = client.time();
  client.notify('Hello', 'JS script running', 'okay');
};

function accent(i) {
  if (style.get() === 'Rainbow') return color.rainbow(i || 0);
  if (style.get() === 'Custom') return custom.get();
  return color.theme(i || 0);
}

// HUD element: drag it in the HUD editor; Scale and the settings below show up there too.
const card = m.hud({ name: 'Hello Card', x: 6, y: 60, width: 120, height: 44 });
const rounded = card.slider('Radius', 6, 0, 12, 1);

card.draw = function (w, h) {
  const lines = [['Session', util.formatTime(client.time() - joined)]];
  if (showSpeed.get()) lines.push(['Speed', format('%.2f bps', player.bps())]);
  if (showPing.get()) lines.push(['Ping', client.latency() + ' ms']);

  const height = 16 + lines.length * 11;
  this.height = height;                        // size can change every frame
  draw.panel(0, 0, w, height, rounded.get()); // themed background + blur/shadow like built-in HUDs
  draw.gradient(0, 0, w, 2, accent(0), accent(6), false, 1);
  draw.text('EdMoonlight', 6, 5, -1, 'interSemiBold', 15);
  lines.forEach((l, i) => {
    const y = 5 + (i + 1) * 11;
    draw.text(l[0], 6, y, color.alpha(-1, 150), 13);
    draw.text(l[1], w - 6, y, -1, { size: 13, align: 'right' });
  });
};
