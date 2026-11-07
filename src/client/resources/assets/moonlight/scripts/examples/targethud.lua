-- targethud.lua — animated target card: head, name, health bar, armor, distance, win/lose hint.
local m = script.module { name = "Lua TargetHUD", category = "Scripts" }
local range = m:slider("Range", 6, 3, 12, 0.5)
local showArmor = m:bool("Armor", true)

local last, lastSeen = nil, 0

local h = m:hud { name = "Lua TargetHUD", x = 0.55, y = 0.6, width = 140, height = 44 }
function h:draw(w, hh)
  local t = client.target() or world.nearest(range:get(), "player")
  if t then last, lastSeen = t, client.time() end
  local show = (client.time() - lastSeen < 600 and last ~= nil) or draw.editing()
  local a = util.anim("show", show and 1 or 0, 14)
  if a < 0.01 then return end
  local target = last or player.raw()

  draw.push()
  draw.translate(w / 2, hh / 2)
  draw.scale(0.85 + 0.15 * a)
  draw.translate(-w / 2, -hh / 2)

  draw.panel(0, 0, w, hh, 6, color.background(math.floor(170 * a)))
  draw.head(target, 6, 6, 32, true, a)
  draw.text(target:getName(), 44, 6, color.alpha(-1, math.floor(255 * a)), "interSemiBold", 15)

  local hp = target:getHealth() / math.max(1, target:getMaxHealth())
  local bar = util.anim("hp", hp, 8, hp)
  draw.round(44, 20, w - 50, 5, 2.5, color.alpha(0, math.floor(90 * a)))
  draw.round(44, 20, (w - 50) * bar, 5, 2.5, color.opacity(color.health(hp), a))

  local info = string.format("%.1f hp  %.1fm", target:getHealth(), player.distance(target))
  local mine = player.health() / player.maxHealth()
  local hint = mine >= hp and "§aW" or "§cL"
  draw.text(info .. "  " .. hint, 44, 29, color.alpha(-1, math.floor(170 * a)), 12)

  if showArmor:get() and target.getCurrentArmor then
    for i = 0, 3 do
      local s = target:getCurrentArmor(3 - i)
      if s then draw.item(s, w - 4 - (4 - i) * 11, 31, 10, false) end
    end
  end
  draw.pop()
end
