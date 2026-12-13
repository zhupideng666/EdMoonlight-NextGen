// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement.invmove;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;

import com.cubk.EventTarget;
import wtf.moonlight.Client;
import wtf.moonlight.events.player.PlayerTickEvent;
import wtf.moonlight.events.player.SprintEvent;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.submode.Mode;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * PrimeGrim 礼包 GrimInventoryMove，逻辑未改，仅适配 Moonlight API。
 * Prime 的 getStandardClickGUI() 对应 EdMoonlight 的 ClickGUI（DropdownGUI，旧 NeverLose / Arcane 已移除）。
 */
public final class GrimInventoryMove extends Mode<InvMove> {
   private final KeyMapping[] movementKeys = new KeyMapping[]{
      mc.options.keyUp, mc.options.keyDown, mc.options.keyRight, mc.options.keyLeft, mc.options.keyJump
   };
   private final SliderValue managerExtraSprintTicks = this.number("Manager Extra Sprint Ticks", 9, 0, 20, 1);

   public GrimInventoryMove(String name, InvMove inventoryMove) {
      super(name, inventoryMove);
   }

   static boolean isClickGui(Screen screen) {
      return screen != null
         && screen == Client.INSTANCE.getDropdownGUI();
   }

   @EventTarget
   public void onPreUpdate(PlayerTickEvent event) {
      if (event.getState() == PlayerTickEvent.State.PRE) {
         if (mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen) && !isClickGui(mc.gui.screen())) {
            for (KeyMapping keybinding : this.movementKeys) {
               keybinding.setDown(Keys.isPhysicallyDown(keybinding));
            }
         }
      }
   }

   @EventTarget
   public void onSprint(SprintEvent event) {
      if (!this.getParent().sprintValue.get() && (mc.gui.screen() instanceof InventoryScreen || mc.gui.screen() instanceof ContainerScreen)) {
         mc.player.setSprinting(false);
      }
   }

   public int getManagerExtraSprintTicks() {
      return this.managerExtraSprintTicks.getValue().intValue();
   }
}
