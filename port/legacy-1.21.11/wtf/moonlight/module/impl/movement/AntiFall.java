package wtf.moonlight.module.impl.movement;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "AntiFall",
   category = Categor.Movement
)
public class AntiFall extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Hypixel", "Bounce"}, "Hypixel", this);
   private final SliderValue fallDist = new SliderValue("Fall Distance", 3.0F, 1.0F, 20.0F, 0.5F, this);
   private double lastGroundY;
   private final List<Packet<?>> packets = new ArrayList<>();

   public boolean isActive() {
      return !this.packets.isEmpty() && mc.player.fallDistance >= this.fallDist.getValue();
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Hypixel":
            if (event.getPacket() instanceof ServerboundMovePlayerPacket) {
               Scaffold scaffold = Client.INSTANCE.getModuleManager().getModule(Scaffold.class);
               if (scaffold.data == null
                  || scaffold.data.blockPos == null
                  || scaffold.data.facing == null && !(mc.level.getBlockState(scaffold.targetBlock).getBlock() instanceof AirBlock)) {
                  return;
               }

               if (this.isEnabled(LongJump.class) || scaffold.isEnabled() && scaffold.data.blockPos != null) {
                  return;
               }

               if (!this.isBlockUnder()) {
                  if (mc.player.fallDistance < this.fallDist.getValue()) {
                     event.setCancelled(true);
                     this.packets.add(event.getPacket());
                  } else if (!this.packets.isEmpty()) {
                     for (Packet<?> packet : this.packets) {
                        ServerboundMovePlayerPacket c03 = (ServerboundMovePlayerPacket)packet;
                        c03.setY(this.lastGroundY);
                        PacketUtils.sendPacketNoEvent(packet);
                     }

                     this.packets.clear();
                  }
               } else {
                  this.lastGroundY = mc.player.getY();
                  if (!this.packets.isEmpty()) {
                     this.packets.forEach(PacketUtils::sendPacketNoEvent);
                     this.packets.clear();
                  }
               }
            }
         case "Bounce":
            if (mc.player.fallDistance > this.fallDist.getValue()
               && PlayerUtil.isOverVoid()
               && PlayerUtil.predictOverVoid(100)
               && mc.player.getDeltaMovement().y < 0.0) {
               mc.player.setDeltaMovement(mc.player.getDeltaMovement().x, -mc.player.getDeltaMovement().y, mc.player.getDeltaMovement().z);
               mc.player.fallDistance = 0.0;
            }
      }
   }

   private boolean isBlockUnder() {
      if (mc.player.getY() < 0.0) {
         return false;
      } else {
         for (int offset = 0; offset < (int)mc.player.getY() + 2; offset += 2) {
            AABB bb = mc.player.getBoundingBox().move(0.0, -offset, 0.0);
            if (!mc.level.noCollision(mc.player, bb)) {
               return true;
            }
         }

         return false;
      }
   }
}
