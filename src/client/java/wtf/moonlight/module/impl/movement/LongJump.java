// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.misc.GameTimer;

import net.minecraft.ChatFormatting;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import wtf.moonlight.util.render.ScaledResolution;

import com.cubk.EventTarget;
import java.util.concurrent.LinkedBlockingQueue;
import wtf.moonlight.util.input.Mouse;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.longjump.GrimLongJump;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.packet.PacketUtils;

@ModuleInfo(
   name = "LongJump",
   category = Categor.Movement
)
public class LongJump extends Module {
  // 原 LongJump 只有火焰弹逻辑，归为默认的 "Fireball" 模式；"Grim" 为 PrimeGrim 子模式
   public final ListValue mode = new ListValue("Mode", new String[]{"Fireball", "Grim", "CubeCraft", "CubeCraft 2", "NCP (Legacy)", "Vulcan 2.8.9", "Grim (Edge)"}, "Fireball", this);
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimLongJump("Grim", this));
  // Modern 1.6.3 对齐
      this.riseModes.add(new wtf.moonlight.module.impl.movement.longjump.CubeCraftLongJump("CubeCraft", this));
      this.riseModes.add(new wtf.moonlight.module.impl.movement.longjump.CubeCraft2LongJump("CubeCraft 2", this));
  // Legacy Client 对齐
      this.riseModes.add(new wtf.moonlight.module.impl.movement.longjump.LegacyNCPLongJump("NCP (Legacy)", this));
  //  (CCBlueX) VulcanLongJump
      this.riseModes.add(new wtf.moonlight.module.impl.movement.longjump.VulcanLongJump("Vulcan 2.8.9", this));
  // Edge 3.0.0 ShiftRecode LongJump2
      this.riseModes.add(new wtf.moonlight.module.impl.movement.longjump.EdgeLongJump("Grim (Edge)", this));
   }
   private int kbCount = 0;
   public static LinkedBlockingQueue<Packet<?>> packets = new LinkedBlockingQueue<>();

   @EventTarget
   @Override
   public void onEnable() {
      this.setTag(this.mode.getValue());
      if (!this.mode.is("Fireball")) {
         super.onEnable();
      } else if (this.getFireball() == -1) {
         NotificationManager.post(NotificationType.INFO, ChatFormatting.RED + "Inventory", "You don't have a Fireball.", 5.0F);
         this.toggle();
      } else {
         super.onEnable();
      }
   }

   @Override
   public void onDisable() {
      if (!packets.isEmpty()) {
         packets.forEach(PacketUtils::queue);
         packets.clear();
      }

      this.kbCount = 0;
  // Prime LongJump.onDisable 会重置 timer（GrimLongJump 运行时把 timer 设为 2.0）
      if (this.riseModes.isAnySelected()) {
         GameTimer.setSpeed(1.0F);
      }
   }

   @EventTarget
   public void onRender2d(Render2DEvent event) {
      if (!this.mode.is("Fireball")) {
         return;
      }

      ScaledResolution sr = event.scaledResolution();
      Fonts.Bold
         .get(18.0F)
         .drawString(
            "KB Count: " + this.kbCount,
            (float)(sr.getScaledWidth() / 2 - Fonts.Bold.get(18.0F).getStringWidth("KB Count: " + this.kbCount) / 2),
            (float)(sr.getScaledHeight() / 2 - 18),
            -1
         );
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      if (!this.mode.is("Fireball")) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (packet instanceof ClientboundSetEntityMotionPacket
         || packet instanceof ServerboundPongPacket
         || packet instanceof ServerboundKeepAlivePacket
         || packet instanceof ClientboundKeepAlivePacket) {
         if (packet instanceof ClientboundSetEntityMotionPacket s12 && s12.id() == mc.player.getId()) {
            this.kbCount++;
            packets.add(packet);
            event.setCancelled(true);
         }

         if (!(packet instanceof ClientboundSetEntityMotionPacket)) {
            packets.add(packet);
            event.setCancelled(true);
         }
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (this.mode.is("Fireball") && Mouse.isButtonDown(4)) {
         if (!packets.isEmpty()) {
            packets.forEach(PacketUtils::queue);
            packets.clear();
         }

         this.kbCount = 0;
      }
   }

   private int getFireball() {
      if (mc.player != null && mc.player.getInventory() != null) {
         for (int i = 0; i < 9; i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack != null && stack.getItem() == Items.FIRE_CHARGE) {
               return i;
            }
         }

         return -1;
      } else {
         return -1;
      }
   }
}
