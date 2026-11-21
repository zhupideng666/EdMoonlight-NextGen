package wtf.moonlight.module.impl.misc.disabler;

import com.cubk.EventTarget;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.rise.Mode;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.MovementUtil;

/**
 * LiquidBounce DisablerVulcan286Scaffold（Vulcan 2.8.6 Scaffold 检查）：
 * 每 tick 发一对 START/STOP_SPRINTING；地面平搭每 9 tick、Telly 每 9 tick（70%）、地面 Tower（20%）补一个 STOP_SNEAKING。
 * STOP_SNEAKING 只有 1.21.5 及以下的服务端有（经 ViaFabricPlus 发），更新的服务端只发疾跑那一对。
 */
public class VulcanScaffoldDisabler extends Mode<Disabler> {
   public VulcanScaffoldDisabler(String name, Disabler parent) {
      super(name, parent);
   }

   @EventTarget
   public void onTick(PlayerTickEvent event) {
      if (event.getState() != PlayerTickEvent.State.PRE || mc.player == null || mc.getConnection() == null) {
         return;
      }

      if (mc.player.isInLiquid() || mc.player.isDeadOrDying() || mc.player.isSuppressingSlidingDownLadder() || mc.player.getAbilities().flying) {
         return;
      }

      Scaffold scaffold = this.getModule(Scaffold.class);
      boolean scaffolding = scaffold != null && scaffold.isEnabled();
      boolean towering = scaffolding && mc.options.keyJump.isDown();
      boolean telly = scaffolding && scaffold.isTelly() && MovementUtil.isMoving();
      ThreadLocalRandom random = ThreadLocalRandom.current();
      if (telly && mc.player.tickCount % 9 == 0 && random.nextFloat() <= 0.7F) {
         ProtocolUtil.sendLegacySneak(false);
      }

      if (mc.player.onGround() && towering && random.nextFloat() <= 0.2F) {
         ProtocolUtil.sendLegacySneak(false);
      }

      PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
      PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
      if (mc.player.tickCount % 9 == 0 && mc.player.onGround() && !telly && !towering) {
         ProtocolUtil.sendLegacySneak(false);
      }
   }
}
