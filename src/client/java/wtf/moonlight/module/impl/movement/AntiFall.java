package wtf.moonlight.module.impl.movement;

import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.phys.AABB;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.player.CryptixMove;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "AntiFall",
   category = Categor.Movement
)
public class AntiFall extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Hypixel", "Bounce", "Normal (Cryptix)", "BlocksMC (Cryptix)"}, "Hypixel", this);
   private final SliderValue fallDist = new SliderValue("Fall Distance", 3.0F, 1.0F, 20.0F, 0.5F, this);
   private double lastGroundY;
   private final List<Packet<?>> packets = new ArrayList<>();

   public boolean isActive() {
      return mc.player != null && !this.packets.isEmpty() && mc.player.fallDistance >= this.fallDist.getValue();
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      // PacketEvent is fired on Netty for incoming packets. Bounce prediction
      // simulates a LocalPlayer tick and must stay on Minecraft's client thread.
      if (event.getState() != PacketEvent.State.OUTGOING || !mc.isSameThread()
         || mc.player == null || mc.level == null) {
         return;
      }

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
                        c03.y = this.lastGroundY;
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

   // ---- Cryptix 2.7 AntiVoid ----
   // Normal：掉出 Fall Distance 且脚下是虚空时，客户端直接回到上次站稳的位置。
   // BlocksMC：同样条件下每 tick 把 Y 速度压成 -0.098（缓慢下落等服务端拉回）；收到拉回（S08）后再压一次并清掉安全点。
   private BlockPos cryptixSafePos;
   private boolean cryptixSetback;

   @Override
   public void onDisable() {
      this.cryptixSafePos = null;
      this.cryptixSetback = false;
   }

   @EventTarget
   public void onCryptixPacket(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING
         && event.getPacket() instanceof ClientboundPlayerPositionPacket
         && this.mode.is("BlocksMC (Cryptix)")) {
         this.cryptixSetback = true;
      }
   }

   @EventTarget
   public void onCryptixMotion(MotionEvent event) {
      if (!event.isPre() || mc.player == null || mc.level == null || !this.mode.getValue().endsWith("(Cryptix)")) {
         return;
      }

      boolean overVoid = CryptixMove.overVoid();
      if (this.mode.is("Normal (Cryptix)")) {
         if (mc.player.fallDistance > this.fallDist.getValue() && overVoid && this.cryptixSafePos != null) {
            mc.player.setPos(this.cryptixSafePos.getX(), this.cryptixSafePos.getY(), this.cryptixSafePos.getZ());
         }

         if (!overVoid && mc.player.onGround()) {
            this.cryptixSafePos = CryptixMove.feet();
         }

         return;
      }

      if (mc.player.fallDistance > this.fallDist.getValue() && overVoid && this.cryptixSafePos != null && !this.isEnabled(LongJump.class)) {
         CryptixMove.setMotionY(-0.09800000190734863);
         this.cryptixSetback = true;
         return;
      }

      if (mc.player.onGround()) {
         this.cryptixSafePos = CryptixMove.feet();
      }

      if (this.cryptixSetback) {
         CryptixMove.setMotionY(-0.09800000190734863);
         this.cryptixSafePos = null;
         this.cryptixSetback = false;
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
