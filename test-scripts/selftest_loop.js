// Watchdog test: an infinite loop inside try/catch must still be stopped (script suspended, module off).
var m = script.module({ name: 'JsLoopTest' });
m.onEnable = function () {
  ipc.set('loop.entered', true);
  try {
    while (true) {}
  } catch (e) {
    ipc.set('loop.caught', true);
  }
};
