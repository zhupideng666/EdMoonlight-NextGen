// EdMoonlight JavaScript prelude: small helpers available in every script.

/** dump(value) -> readable string (objects / arrays expanded, nested up to 4 levels). */
function dump(v, depth, seen) {
  depth = depth || 0;
  seen = seen || [];
  var t = typeof v;
  if (t === 'string') return JSON.stringify(v);
  if (v === null || v === undefined || (t !== 'object' && t !== 'function')) return String(v);
  if (t === 'function') return 'function ' + (v.name || '') + '()';
  if (Java.isJava(v)) return String(v);
  if (seen.indexOf(v) >= 0) return '<cycle>';
  if (depth >= 4) return Array.isArray(v) ? '[...]' : '{...}';
  seen.push(v);
  var parts = [];
  if (Array.isArray(v)) {
    for (var i = 0; i < v.length && i < 40; i++) parts.push(dump(v[i], depth + 1, seen));
    if (v.length > 40) parts.push('...');
    seen.pop();
    return '[' + parts.join(', ') + ']';
  }
  var keys = Object.keys(v);
  for (var j = 0; j < keys.length && j < 40; j++) {
    var k = keys[j];
    parts.push((/^[A-Za-z_$][\w$]*$/.test(k) ? k : JSON.stringify(k)) + ': ' + dump(v[k], depth + 1, seen));
  }
  if (keys.length > 40) parts.push('...');
  seen.pop();
  return '{' + parts.join(', ') + '}';
}

/** printf("%d players, %.1f bps", n, speed) */
function printf() {
  print(format.apply(null, arguments));
}

var console = {
  log: function () { print.apply(null, arguments); },
  info: function () { print.apply(null, arguments); },
  debug: function () { script.log.apply(null, arguments); },
  warn: function () { script.log.apply(null, arguments); print.apply(null, arguments); },
  error: function () { script.error.apply(null, arguments); }
};

/** Browser-style timers (milliseconds, run on the main thread). */
function setTimeout(fn, ms) {
  var args = Array.prototype.slice.call(arguments, 2);
  return timer.after(ms || 0, function () { fn.apply(null, args); });
}
function setInterval(fn, ms) {
  var args = Array.prototype.slice.call(arguments, 2);
  return timer.every(ms || 50, function () { fn.apply(null, args); });
}
function clearTimeout(id) { if (id !== undefined && id !== null) timer.cancel(id); }
var clearInterval = clearTimeout;

// ---------------------------------------------------------------- task / sleep (generators)
//   task(function* () {
//     player.jump();
//     yield sleep(10);                              // wait 10 client ticks
//     yield waitUntil(function () { return player.onGround(); });
//     client.print('landed');
//   });
var __tasks = [];
var __taskHooked = false;

function __taskStep(t) {
  var r;
  try {
    r = t.it.next();
  } catch (e) {
    t.done = true;
    script.error('task: ' + e + (e && e.stack ? '\n' + e.stack : ''));
    return;
  }
  if (r.done) {
    t.done = true;
    return;
  }
  var w = r.value;
  if (typeof w === 'function') {
    t.until = w;
    t.left = 0;
  } else {
    t.until = null;
    t.left = typeof w === 'number' ? w : 1;
  }
  __tasks.push(t);
}

function __taskPump() {
  if (__tasks.length === 0) return;
  var now = __tasks;
  __tasks = [];
  for (var i = 0; i < now.length; i++) {
    var t = now[i];
    if (t.done) continue;
    if (t.until) {
      var ok = false;
      try {
        ok = t.until();
      } catch (e) {
        t.done = true;
        script.error('task waitUntil: ' + e);
        continue;
      }
      if (ok) __taskStep(t); else __tasks.push(t);
    } else if (--t.left <= 0) {
      __taskStep(t);
    } else {
      __tasks.push(t);
    }
  }
}

/** task(generatorFn, ...args): runs a generator; `yield sleep(ticks)` / `yield waitUntil(fn)` pause it. Returns {cancel(), done}. */
function task(fn) {
  var args = Array.prototype.slice.call(arguments, 1);
  if (!__taskHooked) {
    __taskHooked = true;
    script.on('tick', __taskPump);
  }
  var it = fn.apply(null, args);
  var t = { it: it, left: 0, done: false, until: null };
  t.cancel = function () { t.done = true; };
  if (!it || typeof it.next !== 'function') {
    t.done = true;
    return t;
  }
  __taskStep(t);
  return t;
}

/** Used with yield inside task(): yield sleep(20). */
function sleep(ticks) {
  return ticks === undefined ? 1 : ticks;
}

/** Used with yield inside task(): yield waitUntil(() => player.onGround()). */
function waitUntil(fn) {
  return fn;
}
