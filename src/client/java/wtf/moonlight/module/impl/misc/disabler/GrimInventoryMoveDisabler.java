// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc.disabler;

import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.util.packet.PacketUtils;

/** PrimeGrim 礼包 GrimInventoryMoveDisabler，逻辑未改，仅适配 Moonlight API。混淆映射：q = ServerboundContainerClosePacket。 */
public class GrimInventoryMoveDisabler extends Mode<Disabler> {
   private boolean resending = false;
   private boolean sprinting = false;
   private boolean sprintStateKnown = false;

   public GrimInventoryMoveDisabler(String name, Disabler disabler) {
      super(name, disabler);
   }

  // 重生 / 换世界后 Grim 把 lastSprinting 置 false（PacketPlayerRespawn.java:170-172），缓存不清会吞掉第一个 START → BadPacketsF
   @Override
   public void onEnable() {
      this.sprintStateKnown = false;
      this.sprinting = false;
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.sprintStateKnown = false;
      this.sprinting = false;
   }

   @EventTarget
   public void onPacketSend(PacketEvent event) {
      if (event.getState() != PacketEvent.State.OUTGOING) {
         return;
      }

      if (event.getPacket() instanceof ServerboundPlayerCommandPacket c0bpacketentityaction) {
         if (c0bpacketentityaction.getAction() == ServerboundPlayerCommandPacket.Action.START_SPRINTING) {
            if (this.sprintStateKnown && this.sprinting) {
               event.setCancelled(true);
               return;
            }

            this.sprinting = true;
            this.sprintStateKnown = true;
         } else if (c0bpacketentityaction.getAction() == ServerboundPlayerCommandPacket.Action.STOP_SPRINTING) {
            if (this.sprintStateKnown && !this.sprinting) {
               event.setCancelled(true);
               return;
            }

            this.sprinting = false;
            this.sprintStateKnown = true;
         }
      } else if (!this.resending) {
         if (event.getPacket() instanceof ServerboundContainerClickPacket || event.getPacket() instanceof ServerboundContainerClosePacket) {
            if (!this.sprintStateKnown || !this.sprinting) {
               return;
            }

            event.setCancelled(true);
            if (this.sprinting) {
               PacketUtils.sendPacketNoEvent(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
               this.sprinting = false;
               this.sprintStateKnown = true;
            }

            this.resending = true;
            PacketUtils.sendPacket(event.getPacket());
            this.resending = false;
            if (mc.player.isSprinting() && !this.sprinting) {
               PacketUtils.sendPacketNoEvent(new ServerboundPlayerCommandPacket(mc.player, ServerboundPlayerCommandPacket.Action.START_SPRINTING));
               this.sprinting = true;
               this.sprintStateKnown = true;
            }
         }
      }
   }
}
