// packet_logger.js — counts packets per type, a .packets command, and reading packet fields.
const m = script.module({ name: 'JS PacketLogger', category: 'Scripts' });
const logVelocity = m.bool('Log Velocity', true);
let counts = {};

m.on('packetSend', p => {
  const n = packet.name(p);
  counts[n] = (counts[n] || 0) + 1;
});

m.on('packetReceive', (p, e) => {
  const n = packet.name(p);
  counts[n] = (counts[n] || 0) + 1;
  // 26.2 ClientboundSetEntityMotionPacket is a record: id() and movement() (blocks per tick)
  if (logVelocity.get() && packet.is(p, 'S12') && player.exists() && p.id() === player.raw().getId()) {
    const v = p.movement();
    const x = v.x, y = v.y, z = v.z;
    client.schedule(() => client.print(format('velocity %.2f %.2f %.2f', x, y, z)));
  }
  // return false here would cancel the packet
});

script.command({
  name: 'packets',
  usage: 'packets [reset]',
  run(args) {
    if (args[0] === 'reset') {
      counts = {};
      return 'reset';
    }
    const names = Object.keys(counts);
    names.sort((a, b) => counts[b] - counts[a]);
    for (let i = 0; i < Math.min(8, names.length); i++) client.print(names[i] + ': ' + counts[names[i]]);
  }
});
