-- vanilla_hud.lua — replaces the vanilla hotbar / health / food with a custom one.
-- hud.vanilla(part, false) hides a vanilla part; it comes back automatically when the module or script is off.
local m = script.module { name = "Lua Hotbar", category = "Scripts" }
local hideStats = m:bool("Replace Health/Food", true)

function m:onEnable()
  hud.vanilla("hotbar", false)
  if hideStats:get() then hud.vanilla("stats", false) end
end

function m:onDisable()
  hud.vanilla("hotbar", true)
  hud.vanilla("stats", true)
end

function m:onRender2D(pt, sw, sh)
  if not player.exists() then return end
  local slot, w = 20, 20 * 9 + 8
  local x, y = sw / 2 - w / 2, sh - slot - 8
  draw.panel(x, y, w, slot + 4, 6)
  local sel = util.anim("slot", inventory.slot(), 20)
  draw.round(x + 4 + sel * slot, y + 2, slot, slot, 4, color.opacity(color.theme(), 0.6))
  for i = 0, 8 do
    local s = inventory.stack(i)
    if s then draw.item(s, x + 6 + i * slot, y + 4, 16) end
  end
  if hideStats:get() then
    local hp = player.health() / player.maxHealth()
    local food = player.food() / 20
    draw.round(x, y - 8, w / 2 - 2, 4, 2, color.alpha(0, 100))
    draw.round(x, y - 8, (w / 2 - 2) * util.anim("hp", hp, 10), 4, 2, color.health(hp))
    draw.round(x + w / 2 + 2, y - 8, w / 2 - 2, 4, 2, color.alpha(0, 100))
    draw.round(x + w / 2 + 2, y - 8, (w / 2 - 2) * food, 4, 2, "#E8A84C")
  end
end
