-- auto_gg.lua — sends a message when the game ends; shows tasks with sleep() and the chat event.
local m = script.module { name = "Lua AutoGG", category = "Scripts" }
local msg = m:text("Message", "gg")
local delay = m:slider("Delay (ticks)", 20, 0, 100, 1)
local triggers = { "Winner", "won the game", "胜利", "1st Killer" }
local cooldown = timer.stopwatch()

m:on("chat", function(text)
  if not cooldown:passed(5000) then return end
  for _, t in ipairs(triggers) do
    if text:find(t, 1, true) then
      cooldown:reset()
      -- chat fires on the network thread: hop to the main thread before touching the game
      client.schedule(function()
        task(function()
          sleep(delay:get())
          client.send(msg:get())
        end)
      end)
      return
    end
  end
end)
