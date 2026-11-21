package wtf.moonlight.module.impl.player;

import com.cubk.EventTarget;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.RemixMove;

/**
 * Remix 1.6.3 FastUse：吃食物/喝药水时每 tick 额外发移动包加快使用（仅 1.8 服务端按包计时有效）。
 * NCP 多发 1 个，Cubecraft 多发 2 个，Faithful 发 20 个落地包。
 */
@ModuleInfo(
   name = "FastUse",
   category = Categor.Player
)
public class FastUse extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"NCP", "Cubecraft", "Faithful", "NCP (NightX)"}, "NCP", this);

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      if (!event.isPre() || !mc.player.isUsingItem()) {
         return;
      }

      ItemStack stack = mc.player.getUseItem();
      if (!stack.has(DataComponents.FOOD) && !(stack.getItem() instanceof PotionItem)) {
         return;
      }

      switch (this.mode.getValue()) {
         case "NCP":
            PacketUtils.sendPacket(RemixMove.pos(event.getX(), event.getY(), event.getZ(), event.isOnGround()));
            break;
         case "Cubecraft":
            for (int i = 0; i < 2; i++) {
               PacketUtils.sendPacket(RemixMove.pos(event.getX(), event.getY(), event.getZ(), event.isOnGround()));
            }
            break;
         case "Faithful":
            for (int i = 0; i < 20; i++) {
               PacketUtils.sendPacketNoEvent(RemixMove.pos(event.getX(), event.getY(), event.getZ(), true));
            }
            break;
         case "NCP (NightX)":
            // NightX FastEat NCP：用了 15 tick 后一次补 20 个 C03，再松开使用（服务端按包计时直接吃完）
            if (mc.player.getTicksUsingItem() > 14) {
               for (int i = 0; i < 20; i++) {
                  PacketUtils.sendPacket(new net.minecraft.network.protocol.game.ServerboundMovePlayerPacket.StatusOnly(mc.player.onGround(), mc.player.horizontalCollision));
               }

               mc.gameMode.releaseUsingItem(mc.player);
            }
      }
   }
}
