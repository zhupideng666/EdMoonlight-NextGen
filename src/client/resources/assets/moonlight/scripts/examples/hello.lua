-- hello.lua — a small tour of the EdMoonlight Lua API.
-- Turn "Hello" on in ClickGUI → Scripts. Edit and save this file: it reloads by itself.
-- More examples: scripts/examples (move one up into scripts/ to load it). API: scripts/API.md

script.info { author = "EdMoonlight", version = "1.0", description = "Info card + sprint helper demo" }

local m = script.module { name = "Hello", category = "Scripts", description = "Lua demo: info card HUD" }
local showSpeed = m:bool("Show Speed", true)
local showPing = m:bool("Show Ping", true)
local style = m:mode("Accent", { "Theme", "Rainbow", "Custom" }, "Theme")
local custom = m:color("Custom Color", "#7AA2FF", nil)
custom:visible(function() return style:get() == "Custom" end)

local joined = 0

function m:onEnable()
  joined = client.time()
  client.notify("Hello", "Lua script running", "okay")
end

local function accent(i)
  if style:get() == "Rainbow" then return color.rainbow(i or 0) end
  if style:get() == "Custom" then return custom:get() end
  return color.theme(i or 0)
end

-- HUD element: drag it in the HUD editor; Scale and the settings below show up there too.
local card = m:hud { name = "Hello Card", x = 6, y = 60, width = 120, height = 44 }
local rounded = card:slider("Radius", 6, 0, 12, 1)

function card:draw(w, h)
  local lines = { { "Session", util.formatTime(client.time() - joined) } }
  if showSpeed:get() then lines[#lines + 1] = { "Speed", string.format("%.2f bps", player.bps()) } end
  if showPing:get() then lines[#lines + 1] = { "Ping", client.latency() .. " ms" } end

  local height = 16 + #lines * 11
  self.height = height                       -- size can change every frame
  draw.panel(0, 0, w, height, rounded:get()) -- themed background + blur/shadow like built-in HUDs
  draw.gradient(0, 0, w, 2, accent(0), accent(6), false, 1)
  draw.text("EdMoonlight", 6, 5, -1, "interSemiBold", 15)
  for i, l in ipairs(lines) do
    local y = 5 + i * 11
    draw.text(l[1], 6, y, color.alpha(-1, 150), 13)
    draw.text(l[2], w - 6, y, -1, { size = 13, align = "right" })
  end
end
