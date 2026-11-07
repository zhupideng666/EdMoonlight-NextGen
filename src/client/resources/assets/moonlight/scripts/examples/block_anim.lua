-- block_anim.lua — custom sword blocking animations.
-- Each animations.block(...) adds a mode to Visuals → Animations → "Block Anim". Pick it there.
-- Settings created on the returned handle appear in the Animations settings, only while that mode is selected.

local spin = animations.block("Lua Spin", function(ctx, mode)
  -- ctx.swing 0..1 swing progress, ctx.swingSin = sin(sqrt(swing) * pi), ctx.equip equip progress, ctx.time ms
  ctx:transform(ctx.equip, 0)               -- vanilla hand position without the swing
  ctx:block()                               -- vanilla blocking pose
  local speed = mode:setting("Spin Speed")
  ctx:rotate((ctx.time / 1000 * speed * 360) % 360, 0, 0, 1)
  ctx:translate(0, -ctx.swingSin * 0.1, 0)
end)
spin:slider("Spin Speed", 1, 0.1, 4, 0.1)

local push = animations.block("Lua Push", function(ctx, mode)
  local depth = mode:setting("Push Depth")
  ctx:translate(0, 0.1, -ctx.swingSin * depth)
  ctx:transform(ctx.equip, 0)
  ctx:rotate(-ctx.swingSin * mode:setting("Tilt"), 1, 0, 0)
  ctx:block()
  if mode:setting("Small") then ctx:scale(0.8) end
end)
push:slider("Push Depth", 0.3, 0, 1, 0.05)
push:slider("Tilt", 25, 0, 80, 1)
push:bool("Small", false)
