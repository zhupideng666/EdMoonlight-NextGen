-- {{name}}.lua — EdMoonlight Lua script. Full API: scripts/API.md
-- Saving this file reloads it automatically (.script autoreload off to disable).

script.info { author = "me", version = "1.0", description = "{{name}}" }

local m = script.module { name = "{{name}}", category = "Scripts" }
local speed = m:slider("Speed", 1.0, 0.1, 5.0, 0.1)
local mode = m:mode("Mode", { "A", "B" }, "A")

function m:onEnable()
  client.print("{{name}} enabled, mode " .. mode:get())
end

function m:onTick()
  -- runs every client tick while the module is on
end

-- A HUD element bound to the module (shown while the module is on, movable in the HUD editor)
local h = m:hud { name = "{{name}}", width = 90, height = 18 }
local accent = h:color("Accent", color.theme())

function h:draw(w, hgt)
  draw.panel(0, 0, w, hgt, 5)
  draw.rect(0, 4, 2, hgt - 8, accent:get())
  draw.text("{{name}} " .. string.format("%.1f", speed:get()), 8, hgt / 2, -1, { valign = "middle" })
end
