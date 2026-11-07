-- EdMoonlight Lua prelude: small helpers available in every script.

--- dump(value) -> readable string (tables expanded, nested up to 4 levels)
function dump(v, depth, seen)
  depth = depth or 0
  seen = seen or {}
  local t = type(v)
  if t == "string" then
    return string.format("%q", v)
  elseif t ~= "table" then
    return tostring(v)
  end
  if seen[v] then
    return "<cycle>"
  end
  if depth >= 4 then
    return "{...}"
  end
  seen[v] = true
  local parts, n = {}, 0
  for k, x in pairs(v) do
    n = n + 1
    if n > 40 then
      parts[#parts + 1] = "..."
      break
    end
    local key = type(k) == "string" and k:match("^[%a_][%w_]*$") and k or "[" .. dump(k, depth + 1, seen) .. "]"
    parts[#parts + 1] = key .. " = " .. dump(x, depth + 1, seen)
  end
  seen[v] = nil
  return "{" .. table.concat(parts, ", ") .. "}"
end

--- printf("%d players", n)
function printf(fmt, ...)
  print(string.format(fmt, ...))
end

function string.split(s, sep, plain)
  local out, i = {}, 1
  sep = sep or " "
  if sep == "" then
    for c in s:gmatch(".") do out[#out + 1] = c end
    return out
  end
  while true do
    local a, b = s:find(sep, i, plain ~= false)
    if not a then
      out[#out + 1] = s:sub(i)
      return out
    end
    out[#out + 1] = s:sub(i, a - 1)
    i = b + 1
  end
end

function string.trim(s)
  return (s:gsub("^%s+", ""):gsub("%s+$", ""))
end

function string.startsWith(s, p)
  return s:sub(1, #p) == p
end

function string.endsWith(s, p)
  return p == "" or s:sub(-#p) == p
end

function table.contains(t, v)
  for _, x in pairs(t) do
    if x == v then return true end
  end
  return false
end

function table.keys(t)
  local out = {}
  for k in pairs(t) do out[#out + 1] = k end
  return out
end

function table.copy(t, deep)
  local out = {}
  for k, v in pairs(t) do
    out[k] = (deep and type(v) == "table") and table.copy(v, true) or v
  end
  return out
end

function table.map(t, fn)
  local out = {}
  for i, v in ipairs(t) do out[i] = fn(v, i) end
  return out
end

function table.filter(t, fn)
  local out = {}
  for _, v in ipairs(t) do
    if fn(v) then out[#out + 1] = v end
  end
  return out
end

function math.clamp(v, lo, hi)
  return v < lo and lo or (v > hi and hi or v)
end

function math.lerp(a, b, t)
  return a + (b - a) * t
end

function math.round(v, digits)
  local m = 10 ^ (digits or 0)
  return math.floor(v * m + 0.5) / m
end

--- task(fn, ...) runs fn as a coroutine; inside it sleep(ticks) waits that many client ticks.
--- Do not draw from a task (coroutines run on their own Java thread in LuaJ).
local waiting = {}
local hooked = false

local function pump()
  if #waiting == 0 then return end
  local now = waiting
  waiting = {}
  for _, w in ipairs(now) do
    w.left = w.left - 1
    if w.left <= 0 then
      w.step()
    else
      waiting[#waiting + 1] = w
    end
  end
end

function task(fn, ...)
  if not hooked then
    hooked = true
    script.on("tick", pump)
  end
  local co = coroutine.create(fn)
  local function step(...)
    local ok, ticks = coroutine.resume(co, ...)
    if not ok then
      script.error("task: " .. tostring(ticks))
      return
    end
    if coroutine.status(co) ~= "dead" then
      waiting[#waiting + 1] = { co = co, left = ticks or 1, step = step }
    end
  end
  step(...)
end

function sleep(ticks)
  return coroutine.yield(ticks or 1)
end
