// Gametest for the JavaScript script system (-Pgametest=scripts). Publishes results to ipc "selftest.*".
script.info({ author: 'edtest', version: '1', description: 'script system self test' });

var results = {};
function check(name, fn) {
  try {
    var r = fn();
    results[name] = r === true ? 'ok' : 'FAIL got ' + dump(r);
  } catch (e) {
    results[name] = 'FAIL threw ' + e + (e && e.stack ? ' @ ' + String(e.stack).split('\n')[0] : '');
  }
}
function publish() { ipc.set('selftest.results', results); }

// ---- language / prelude (top level, runs at load)
check('es6', () => {
  const xs = [1, 2, 3].map(n => n * 2);
  let s = '';
  for (const x of xs) s += x;
  const { a, b = 5 } = { a: 1 };
  return s === '246' && a + b === 6 && `v${a}` === 'v1';
});
check('generator', () => { function* g() { yield 1; yield 2; } return [...g()].length === 2; });
check('format', () => format('%d players %.1f bps %s', 3, 4.25, 'x') === '3 players 4.3 bps x');
check('dump', () => dump({ a: [1, 'x'], b: null }) === '{a: [1, "x"], b: null}');
check('polyfill', () => [1, 2].size() === 2 && [5].get(0) === 5 && 'Ab'.equalsIgnoreCase('aB'));
check('json', () => json.decode(json.encode({ a: [1, 2], b: 'x' })).a[1] === 2);
check('storage', () => { storage.set('k', { n: 4, l: [1, 2] }); var v = storage.get('k'); return v.n === 4 && v.l.length === 2; });
check('color', () => { var c = color.unpack(color.rgb(10, 20, 30, 40)); return c.r === 10 && c.g === 20 && c.b === 30 && c.a === 40; });
check('colorArray', () => color.alpha([255, 0, 0], 128) === (0x80FF0000 | 0));
check('util', () => util.split('a,b', ',').length === 2 && util.clamp(5, 0, 3) === 3);
check('java', () => {
  var UUID = Java.type('java.util.UUID');
  var list = new java.util.ArrayList();
  list.add('a'); list.add('b');
  var arr = Java.from(list);
  return UUID.randomUUID().toString().length === 36 && arr.length === 2 && Array.isArray(arr);
});
check('javaProxy', () => {
  var hit = 0;
  var r = Java.proxy('java.lang.Runnable', { run: function () { hit++; } });
  r.run();
  var r2 = new java.lang.Runnable({ run: function () { hit++; } });
  r2.run();
  return hit === 2;
});
check('raven', () => {
  var v = new Vec3(1, 2, 3);
  var w = Vec3(4, 5, 6);
  return v.x === 1 && w.z === 6 && typeof client.print === 'function' && v instanceof Vec3;
});
check('require', () => { var lib = require('selftest_lib'); return lib.twice(21) === 42 && require('selftest_lib') === lib; });
check('tryCatch', () => { try { modules.set('NoSuchModule', 'X', 1); return false; } catch (e) { return String(e).length > 0; } });

// ---- module + settings
var m = script.module({ name: 'JsSelfTest', category: 'Scripts', description: 'self test' });
var speed = m.slider('Speed', 1.5, 0, 5, 0.5);
var mode = m.mode('Mode', ['A', 'B'], 'B');
var multi = m.multi('Targets', ['Players', 'Mobs'], ['Mobs']);
var range = m.range('Range', 2, 4, 0, 6, 0.5);
check('settings', () => speed.get() === 1.5 && mode.is('B') && multi.has('Mobs') && !multi.has('Players') && range.get().high === 4);

var changed = null;
speed.onChange((v, old) => { changed = [v, old]; });

var toggles = [];
modules.onToggle('*', (name, on) => { if (name === 'JsSelfTest') toggles.push(on); });
var enableThis = null;
m.onEnable = function () { enableThis = this; };
var ticks = 0;
m.onTick = function () { ticks++; };

// ipc between scripts
ipc.export('double', n => n * 2);
var echo = null;
ipc.on('selftest.echo', (data, from) => { echo = [data, from]; });

// gui
var screen = gui.screen({ title: 'Self Test', background: false });
var clicked = false;
screen.button({ text: 'Hi', x: 10, y: 10, width: 80, height: 20, onClick: () => { clicked = true; } });
var drawn = 0;
screen.draw = function () { drawn++; draw.text('self test', 10, 40, -1); };

// HUD
var h = script.hud({ name: 'JsSelfTestHud', x: 4, y: 60, width: 60, height: 14 });
var hudDraws = 0;
h.draw = function (w, hh) { hudDraws++; draw.round(0, 0, w, hh, 4, '#202020CC'); draw.text('js', 4, hh / 2, -1, { valign: 'middle' }); };

var phase = 0;
var t0 = 0;
var damageSeen = false;
script.on('damage', () => { damageSeen = true; });
script.on('tick', function () {
  if (!player.exists()) return;
  t0++;
  if (phase === 0 && t0 > 5) {
    phase = 1;
    check('wrapperEq', () => player.raw() === player.raw() && world.players().some(p => p === player.raw()) && Array.isArray(world.players()));
    check('player', () => typeof player.pos().x === 'number' && typeof player.rotation().yaw === 'number');
    check('entityInfo', () => { var i = entity.info(); return i.type === 'player' && i.health > 0 && typeof i.pose === 'string'; });
    check('packets', () => packets.name(packets.swing('main')) === 'ServerboundSwingPacket' && packets.name(packets.rot(0, 0, true)) === 'Rot');
    check('combatRot', () => { var r = combat.rotationTo(player.pos().x + 5, player.pos().y + 1.62, player.pos().z); return Math.abs(combat.wrap(r.yaw + 90)) < 1 && Math.abs(r.pitch) < 1; });
    check('combatLimit', () => { var r = combat.limit({ yaw: 0, pitch: 0 }, { yaw: 90, pitch: 40 }, 30, 10); return r.yaw === 30 && r.pitch === 10; });
    m.setEnabled(true);
    speed.set(3);
    ipc.emit('selftest.echo', { a: 1 });
    check('ipcCall', () => ipc.call('selftest', 'double', 21) === 42);
    check('ipcShared', () => { ipc.set('x', [1, { b: 2 }]); return ipc.get('x')[1].b === 2; });
    screen.open();
  } else if (phase === 1 && t0 > 25) {
    phase = 2;
    check('moduleEvents', () => enableThis === m && ticks > 5 && m.enabled());
    check('onToggle', () => toggles.length >= 1 && toggles[0] === true);
    check('onChange', () => changed !== null && changed[0] === 3 && changed[1] === 1.5);
    check('ipcEcho', () => echo !== null && echo[0].a === 1 && echo[1] === 'selftest');
    check('screenOpen', () => screen.isOpen() && drawn > 0);
    check('hudDrawn', () => hudDraws > 0);
    check('targets', () => { var t = combat.targets({ range: 10, mobs: true, players: false }); return t.length >= 1 && combat.distance(t[0]) < 10; });
    check('timer', () => timerFired === true);
    check('task', () => taskDone === true);
    screen.close();
    m.setEnabled(false);
  } else if (phase === 2 && (damageSeen || t0 > 90)) {
    phase = 3;
    check('screenClosed', () => !screen.isOpen());
    hud.vanilla('hotbar', false);
    check('vanillaHud', () => hud.vanilla('hotbar') === false);
    check('damage', () => damageSeen);
    ipc.set('selftest.done', true);
  }
  publish();
});

var timerFired = false;
setTimeout(() => { timerFired = true; }, 200);
var taskDone = false;
task(function* () {
  yield sleep(3);
  yield waitUntil(() => player.exists());
  taskDone = true;
});
publish();
