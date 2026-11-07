-- packet_logger.lua — counts packets per type, a .packets command, and reading packet fields.
local m = script.module { name = "Lua PacketLogger", category = "Scripts" }
local logVelocity = m:bool("Log Velocity", true)
local counts = {}

m:on("packetSend", function(p)
  local n = packet.name(p)
  counts[n] = (counts[n] or 0) + 1
end)

m:on("packetReceive", function(p, e)
  local n = packet.name(p)
  counts[n] = (counts[n] or 0) + 1
  if logVelocity:get() and packet.is(p, "S12") and player.exists() and p:getEntityID() == player.raw():getEntityId() then
    local x, y, z = p:getMotionX() / 8000, p:getMotionY() / 8000, p:getMotionZ() / 8000
    client.schedule(function() client.print(string.format("velocity %.2f %.2f %.2f", x, y, z)) end)
  end
  -- return false here would cancel the packet
end)

script.command {
  name = "packets",
  usage = "packets [reset]",
  run = function(args)
    if args[1] == "reset" then counts = {}; return "reset" end
    local names = table.keys(counts)
    table.sort(names, function(a, b) return counts[a] > counts[b] end)
    for i = 1, math.min(8, #names) do client.print(names[i] .. ": " .. counts[names[i]]) end
  end,
}
