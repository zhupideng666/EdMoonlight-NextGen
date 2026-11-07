-- esp.lua — 3D boxes + tracers in render3D, name labels projected to the screen in render2D.
local m = script.module { name = "Lua ESP", category = "Scripts" }
local boxes = m:bool("Boxes", true)
local tracers = m:bool("Tracers", false)
local labels = m:bool("Labels", true)
local col = m:color("Color", "#7AA2FF")

local function targets()
  return table.filter(world.players(), function(p)
    return p ~= player.raw() and not client.isBot(p)
  end)
end

function m:onRender3D()
  for _, p in ipairs(targets()) do
    local c = client.isFriend(p) and color.GREEN or col:get()
    if boxes:get() then render.entity(p, color.alpha(c, 200), true, false) end
    if tracers:get() then render.tracer(p, color.alpha(c, 160), 1.5) end
  end
end

function m:onRender2D()
  if not labels:get() then return end
  for _, p in ipairs(targets()) do
    local x, y = render.project(p)
    if x then
      local text = p:getName() .. string.format("  %.0f", p:getHealth())
      local w = draw.textWidth(text, 13) + 8
      draw.panel(x - w / 2, y - 12, w, 12, 3, nil, false, false)
      draw.text(text, x, y - 6, -1, { align = "center", valign = "middle", size = 13 })
    end
  end
end
