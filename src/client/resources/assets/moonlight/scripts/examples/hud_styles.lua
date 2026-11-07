-- hud_styles.lua — restyle built-in HUDs. hud.style(target, name, fn) adds `name` to that HUD's style list
-- (Display → Island → Style, Arraylist → Styles, Notifications → Mode, Key Bind → Mode, ...). Pick it there.
-- Targets: island arraylist notifications keybind playerlist targethud potion armor progressbar scoreboard
-- Screen-space targets (island, arraylist, notifications, scoreboard) draw in screen coordinates.
-- Widget targets (keybind, playerlist, targethud, potion, armor, progressbar) draw in local coordinates at their
-- HUD-editor position; set ctx.width / ctx.height to the real size so the editor box follows.

-- Island: a minimal pill showing whatever the built-in island would show (ctx.kind, title, description, progress ...)
local pill = hud.style("island", "Lua Pill", function(ctx, mode)
  local text = ctx.title ~= "" and ctx.title or "EdMoonlight"
  if ctx.kind == "scaffold" then text = ctx.count .. " blocks" end
  local sub = ctx.description
  local w = math.max(draw.textWidth(text, "interSemiBold", 15), draw.textWidth(sub, 13)) + 24
  local h = sub ~= "" and 30 or 20
  local width = util.anim("island-w", w, 14)          -- springs between sizes
  local x, y = (ctx.screenWidth - width) / 2, ctx.offset
  draw.panel(x, y, width, h, h / 2, color.alpha(0, mode:setting("Opacity")))
  draw.text(text, ctx.screenWidth / 2, y + (sub ~= "" and 9 or h / 2), -1, { font = "interSemiBold", size = 15, align = "center", valign = "middle" })
  if sub ~= "" then
    draw.text(sub, ctx.screenWidth / 2, y + 21, color.alpha(-1, 160), { size = 13, align = "center", valign = "middle" })
  end
  if ctx.progress > 0 then
    draw.round(x + 8, y + h - 3, (width - 16) * ctx.progress, 2, 1, color.theme())
  end
end)
pill:slider("Opacity", 200, 0, 255, 5)

-- Arraylist: right-aligned text with an accent bar, slides in/out with module.anim
hud.style("arraylist", "Lua Lines", function(ctx, mode)
  local y = 4 + ctx.offsetY
  local right = ctx.screenWidth - 4 + ctx.offsetX
  for i, m in ipairs(ctx.modules) do
    local text = m.name .. (m.tag ~= "" and (" §7" .. m.tag) or "")
    local w = draw.textWidth(text, 15) + 8
    local slide = (1 - m.anim) * (w + 6)
    local x = right - w + slide
    draw.rect(x, y, w, 12 * m.anim, color.alpha(0, math.floor(120 * m.anim)))
    draw.rect(right + slide, y, 2, 12 * m.anim, color.theme(i * 2))
    draw.text(text, x + 4, y + 6 * m.anim, color.opacity(color.theme(i * 2), m.anim), { size = 15, valign = "middle" })
    y = y + 12 * m.anim
  end
end)

-- Notifications: compact cards bottom-right with a time bar
hud.style("notifications", "Lua Cards", function(ctx, mode)
  local y = ctx.screenHeight - 30
  for i = #ctx.list, 1, -1 do
    local n = ctx.list[i]
    local w = math.max(draw.textWidth(n.title, "interSemiBold", 14), draw.textWidth(n.description, 12)) + 16
    local x = ctx.screenWidth - (w + 6) * animation.ease("outCubic", n.anim)
    draw.panel(x, y - 26 * n.anim, w, 24, 5)
    draw.rect(x, y - 26 * n.anim, 2, 24, n.color)
    draw.text(n.title, x + 8, y - 26 * n.anim + 4, -1, "interSemiBold", 14)
    draw.text(n.description, x + 8, y - 26 * n.anim + 14, color.alpha(-1, 170), 12)
    draw.rect(x, y - 26 * n.anim + 23, w * n.progress, 1, color.alpha(n.color, 200))
    y = y - 28 * n.anim
  end
end)

-- Key Bind (widget): list of bound modules, lit when on
hud.style("keybind", "Lua Keys", function(ctx, mode)
  local rows = ctx.modules
  ctx.width, ctx.height = 110, 16 + #rows * 11
  draw.panel(0, 0, ctx.width, ctx.height, 5)
  draw.text("Keybinds", 6, 4, -1, "interSemiBold", 14)
  for i, k in ipairs(rows) do
    local y = 6 + i * 11
    draw.text(k.name, 6, y, k.enabled and -1 or color.alpha(-1, 110), 13)
    draw.text("[" .. k.key .. "]", ctx.width - 6, y, k.enabled and color.theme() or color.alpha(-1, 110), { size = 13, align = "right" })
  end
end)

-- Target HUD (widget): head + health bar for the main target
hud.style("targethud", "Lua Bar", function(ctx, mode)
  ctx.width, ctx.height = 130, 36
  local t = ctx.target
  if not t then return end
  local a = t.anim
  draw.panel(0, 0, ctx.width, ctx.height, 6, color.background(math.floor(190 * a)))
  draw.head(t.raw, 5, 5, 26, true, a)
  draw.text(t.name, 36, 6, color.opacity(-1, a), "interSemiBold", 15)
  local hp = t.health / math.max(1, t.maxHealth)
  draw.round(36, 22, 88, 6, 3, color.alpha(0, math.floor(100 * a)))
  draw.round(36, 22, 88 * util.anim("thp", hp, 8), 6, 3, color.opacity(color.health(hp), a))
end)

-- Scoreboard: same lines, cleaner card on the right edge
hud.style("scoreboard", "Lua Board", function(ctx, mode)
  local w = draw.textWidth(ctx.title, "interSemiBold", 15) + 16
  for _, l in ipairs(ctx.lines) do w = math.max(w, draw.textWidth(l.text, 14) + 16) end
  local h = 20 + #ctx.lines * 11
  local x, y = ctx.screenWidth - w - 4, (ctx.screenHeight - h) / 2
  draw.panel(x, y, w, h, 6)
  draw.text(ctx.title, x + w / 2, y + 5, -1, { font = "interSemiBold", size = 15, align = "center" })
  for i, l in ipairs(ctx.lines) do
    draw.text(l.text, x + 8, y + 9 + i * 11, -1, 14)
  end
end)
