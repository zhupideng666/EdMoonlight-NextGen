// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.invmove;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

import com.cubk.EventTarget;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.submode.Mode;

/** PrimeGrim 礼包 Grim2Bypass（原 inventorymove.bypass），逻辑未改，仅适配 Moonlight API。 */
public final class Grim2Bypass extends Mode<InvMove> {
   private final KeyMapping[] movementKeys = new KeyMapping[]{
      mc.options.keyUp, mc.options.keyDown, mc.options.keyRight, mc.options.keyLeft, mc.options.keyJump
   };

   public Grim2Bypass(String name, InvMove inventoryMove) {
      super(name, inventoryMove);
   }

   @EventTarget
   public void onSprint(SprintEvent event) {
      if (!this.getParent().sprintValue.get() && (mc.gui.screen() instanceof InventoryScreen || mc.gui.screen() instanceof ContainerScreen)) {
         mc.player.setSprinting(false);
      }
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen) && !GrimInventoryMove.isClickGui(mc.gui.screen())) {
            for (KeyMapping keybinding : this.movementKeys) {
               keybinding.setDown(Keys.isPhysicallyDown(keybinding));
            }
         }
      }
   }
}
