package wtf.moonlight.component;

import com.cubk.EventTarget;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import wtf.moonlight.events.packet.PacketEvent;

public final class BadPacketsComponent {
   private static boolean slot;
   private static boolean attack;
   private static boolean swing;
   private static boolean block;
   private static boolean inventory;

   public static boolean bad() {
      return bad(true, true, true, true, true);
   }

   public static boolean bad(boolean slot, boolean attack, boolean swing, boolean block, boolean inventory) {
      return BadPacketsComponent.slot && slot
         || BadPacketsComponent.attack && attack
         || BadPacketsComponent.swing && swing
         || BadPacketsComponent.block && block
         || BadPacketsComponent.inventory && inventory;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (packet instanceof ServerboundSetCarriedItemPacket) {
         slot = true;
      } else if (packet instanceof ServerboundSwingPacket) {
         swing = true;
      } else if (packet instanceof ServerboundInteractPacket) {
         attack = true;
      } else if (!(packet instanceof ServerboundUseItemOnPacket) && !(packet instanceof ServerboundUseItemPacket) && !(packet instanceof ServerboundPlayerActionPacket)) {
         if (packet instanceof ServerboundContainerClickPacket || packet instanceof ServerboundContainerClosePacket) {
            inventory = true;
            // EdMoonlight-TODO: 1.21 打开本地背包不再发送 C16 OPEN_INVENTORY_ACHIEVEMENT，无法在此记录该动作。
         } else if (packet instanceof ServerboundMovePlayerPacket) {
            reset();
         }
      } else {
         block = true;
      }
   }

   public static void reset() {
      slot = false;
      swing = false;
      attack = false;
      block = false;
      inventory = false;
   }
}
