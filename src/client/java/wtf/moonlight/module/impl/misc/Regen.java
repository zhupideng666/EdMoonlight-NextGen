package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;

/**
 * Modern (1.21.11) Regen：血量（含伤害吸收）≤ Health 时每 tick 多发 Packets/Tick 个原地完整移动包，
 * 依靠服务端按移动包计时回血（只对按包计时的旧服务端有效）。
 */
@ModuleInfo(
   name = "Regen",
   category = Categor.Misc
)
public class Regen extends Module {
   private final SliderValue health = new SliderValue("Health", 10.0F, 0.0F, 20.0F, 1.0F, this);
   private final SliderValue packetsPerTick = new SliderValue("Packets/Tick", 5.0F, 2.0F, 20.0F, 1.0F, this);

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player == null || mc.getConnection() == null) {
         return;
      }

      if (mc.player.getHealth() + mc.player.getAbsorptionAmount() <= this.health.getValue()) {
         for (int i = 0; i < this.packetsPerTick.getValue().intValue(); i++) {
            PacketUtils.sendPacket(
               new ServerboundMovePlayerPacket.PosRot(
                  mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.player.getYRot(), mc.player.getXRot(), mc.player.onGround(), mc.player.horizontalCollision
               )
            );
         }
      }
   }
}
