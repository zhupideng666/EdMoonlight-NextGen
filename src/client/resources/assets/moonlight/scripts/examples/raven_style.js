// raven_style.js — a script written with the Raven B4 API (https://blowsy.gitbook.io/raven-b4).
// Defining global Raven events creates a module named after this file ("raven_style").
// Events only run while that module is on; onLoad runs once and registers the settings.

function onLoad() {
  modules.registerDescription('Shows the KillAura target and faces it while blocking');
  modules.registerButton('Face Target', false);
  modules.registerSlider('Text Scale', 'x', 1.0, 0.5, 2.0, 0.1);
}

function getRotations() {
  const target = modules.getKillAuraTarget();
  if (target && modules.getButton(scriptName(), 'Face Target') && client.getPlayer().isUsingItem()) {
    client.enableMovementFix();
    return client.getRotationsToEntity(target);   // [yaw, pitch]
  }
  return null;                                    // null = keep vanilla rotations
}

function onRenderTick(partialTicks) {
  const target = modules.getKillAuraTarget();
  if (!target) return;
  const scale = modules.getSlider(scriptName(), 'Text Scale');
  const info = entity.info(target);
  const text = info.name + '  ' + util.round(info.health, 1) + ' hp';
  const size = client.getDisplaySize();
  render.text(text, size[0] / 2 - render.getFontWidth(text) * scale / 2, size[1] / 2 + 20, scale, 0xFFFFFFFF, true);
}

function scriptName() {
  return script.name;
}
