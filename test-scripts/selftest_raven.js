// Raven-style script: global onXxx functions, settings registered in onLoad.
function onLoad() {
  modules.registerGroup('Targeting');
  modules.registerSlider('Range', '', 3.0, 3.0, 6.0, 0.1);
  modules.registerButton('Players only', true);
  modules.registerGroup('Rendering');
  modules.registerButton('Show target', true);
}

var updates = 0;
function onPreUpdate() {
  updates++;
  ipc.set('raven.updates', updates);
  ipc.set('raven.slider', modules.getSlider(script.name, 'Range'));
  ipc.set('raven.button', modules.getButton(script.name, 'Players only'));
  var pos = client.getPlayer().getPosition();
  // stone floor under the player: placing on its UP face is allowed with stone in hand, not with a sword
  ipc.set('raven.place', client.canPlaceBlock(new ItemStack('stone'), new Vec3(Math.floor(pos.x) + 2, 200, Math.floor(pos.z) + 2), 'UP')
    && !client.canPlaceBlock(new ItemStack('diamond_sword'), new Vec3(Math.floor(pos.x) + 2, 200, Math.floor(pos.z) + 2), 'UP'));
  ipc.set('raven.keyCode', keybinds.getKeyCode('jump'));
}

function onPreMotion(state) {
  ipc.set('raven.motion', typeof state.yaw === 'number' && typeof state.onGround === 'boolean');
}

function onRenderTick(pt) {
  render.text('raven ' + updates, 5, 5, 1, -1, true);
  ipc.set('raven.render', true);
}

function onChat(msg) {
  if (String(msg).indexOf('hello raven') >= 0) ipc.set('raven.chat', true);
}

function onWorldJoin(e) {
  ipc.set('raven.join', (ipc.get('raven.join', 0) || 0) + 1);
}

function onPostPlayerInput() {
  ipc.set('raven.postInput', true);
}
