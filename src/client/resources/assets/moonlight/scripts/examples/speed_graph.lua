-- speed_graph.lua — rolling BPS graph drawn with draw.polygon, saved peak in storage.
local m = script.module { name = "Lua Speed Graph", category = "Scripts" }
local samples, maxN = {}, 80
local peak = storage.get("peak", 0)

function m:onTick()
  if not player.exists() then return end
  local v = player.bps()
  table.insert(samples, v)
  if #samples > maxN then table.remove(samples, 1) end
  if v > peak then peak = v; storage.set("peak", peak) end
end

local h = m:hud { name = "Lua Speed Graph", x = 6, y = 0.7, width = 120, height = 46 }
function h:draw(w, hh)
  draw.panel(0, 0, w, hh, 5)
  local top = 0.1
  for _, v in ipairs(samples) do top = math.max(top, v) end
  local pts = { 4, hh - 4 }
  for i, v in ipairs(samples) do
    pts[#pts + 1] = 4 + (i - 1) / (maxN - 1) * (w - 8)
    pts[#pts + 1] = hh - 4 - v / top * (hh - 18)
  end
  pts[#pts + 1] = 4 + (#samples - 1) / (maxN - 1) * (w - 8)
  pts[#pts + 1] = hh - 4
  if #samples > 1 then draw.polygon(pts, color.opacity(color.theme(), 0.35), true) end
  local now = samples[#samples] or 0
  draw.text(string.format("%.2f bps", now), 5, 4, -1, "interSemiBold", 13)
  draw.text(string.format("peak %.1f", peak), w - 5, 4, color.alpha(-1, 140), { size = 12, align = "right" })
end
