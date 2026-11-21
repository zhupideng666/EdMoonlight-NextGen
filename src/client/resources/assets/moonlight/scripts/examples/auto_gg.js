// auto_gg.js — sends a message when the game ends; shows tasks with sleep() and the chat event.
const m = script.module({ name: 'JS AutoGG', category: 'Scripts' });
const msg = m.text('Message', 'gg');
const delay = m.slider('Delay (ticks)', 20, 0, 100, 1);
const triggers = ['Winner', 'won the game', '胜利', '1st Killer'];
const cooldown = timer.stopwatch();

m.on('chat', text => {
  if (!cooldown.passed(5000)) return;
  for (let t of triggers) {
    if (text.includes(t)) {
      cooldown.reset();
      // chat fires on the network thread: hop to the main thread before touching the game
      client.schedule(() => {
        task(function* () {
          yield sleep(delay.get());
          client.send(msg.get());
        });
      });
      return;
    }
  }
});
