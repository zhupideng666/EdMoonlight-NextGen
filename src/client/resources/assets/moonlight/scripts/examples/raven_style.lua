-- raven_style.lua — a script written with the Raven B4 API (https://blowsy.gitbook.io/raven-b4).
-- Defining global Raven events creates a module named after this file ("raven_style").
-- Events only run while that module is on; onLoad runs once and registers the settings.

function onLoad()
  modules.registerDescription("Shows the KillAura target and faces it while blocking")
  modules.registerButton("Face Target", false)
  modules.registerSlider("Text Scale", "x", 1.0, 0.5, 2.0, 0.1)
end

function getRotations()
  local target = modules.getKillAuraTarget()
  if target and modules.getButton(scriptName(), "Face Target") and client.getPlayer():isUsingItem() then
    client.enableMovementFix()
    return client.getRotationsToEntity(target)   -- {yaw, pitch}
  end
  return nil                                     -- nil = keep vanilla rotations
end

function onRenderTick(partialTicks)
  local target = modules.getKillAuraTarget()
  if not target then return end
  local scale = modules.getSlider(scriptName(), "Text Scale")
  local text = target:getName() .. "  " .. util.round(target:getHealth(), 1) .. " hp"
  local size = client.getDisplaySize()
  render.text(text, size[1] / 2 - render.getFontWidth(text) * scale / 2, size[2] / 2 + 20, scale, 0xFFFFFFFF, true)
end

function scriptName()
  return script.name
end
