-- keystrokes.lua — WASD / mouse keys with CPS, press animation.
local m = script.module { name = "Lua Keystrokes", category = "Scripts" }
local size = m:slider("Key Size", 22, 14, 32, 1)
local clicks = { [0] = {}, [1] = {} }

m:on("mouse", function(button, down)
  if down and clicks[button] then table.insert(clicks[button], client.time()) end
end)

local function cps(b)
  local now, list, n = client.time(), clicks[b], 0
  for i = #list, 1, -1 do
    if now - list[i] > 1000 then table.remove(list, i) else n = n + 1 end
  end
  return n
end

local function key(id, label, x, y, w, hh, down)
  local p = util.anim(id, down and 1 or 0, 18)
  draw.panel(x, y, w, hh, 4)
  if p > 0.01 then draw.round(x, y, w, hh, 4, color.opacity(color.theme(), 0.85 * p)) end
  draw.text(label, x + w / 2, y + hh / 2, -1, { align = "center", valign = "middle", font = "interSemiBold", size = 14 })
end

local h = m:hud { name = "Lua Keystrokes", x = 6, y = 0.4, width = 72, height = 92 }
function h:draw()
  local s, g = size:get(), 2
  self.width = s * 3 + g * 2
  self.height = s * 3 + g * 2 + 18
  key("w", "W", s + g, 0, s, s, input.binding("forward"))
  key("a", "A", 0, s + g, s, s, input.binding("left"))
  key("s", "S", s + g, s + g, s, s, input.binding("back"))
  key("d", "D", (s + g) * 2, s + g, s, s, input.binding("right"))
  local half = (self.width - g) / 2
  key("lmb", cps(0) .. " CPS", 0, (s + g) * 2, half, s, input.mouseDown(0))
  key("rmb", cps(1) .. " CPS", half + g, (s + g) * 2, half, s, input.mouseDown(1))
  key("space", "—", 0, (s + g) * 3, self.width, 16, input.binding("jump"))
end
