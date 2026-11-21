package wtf.moonlight.module.impl.player;

import net.minecraft.world.phys.HitResult;

import com.cubk.EventTarget;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.util.player.PlayerUtil;

@ModuleInfo(
   name = "AutoTool",
   category = Categor.Player
)
public class AutoTool extends Module {
   public final BoolValue ignoreUsingItem = new BoolValue("Ignore Using Item", false, this);
   public final BoolValue spoof = new BoolValue("Spoof", false, this);
   public final BoolValue switchBack = new BoolValue("Switch Back", true, this, () -> !this.spoof.get());
   private int oldSlot;
   public boolean wasDigging;

   @Override
   public void onDisable() {
      if (this.wasDigging) {
         if (mc.player != null) {
            mc.player.getInventory().setSelectedSlot(this.oldSlot);
         }
         this.wasDigging = false;
      }

      SpoofSlotComponent.stopSpoofing(this);
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (mc.player == null || mc.level == null) {
         this.wasDigging = false;
         SpoofSlotComponent.stopSpoofing(this);
         return;
      }

      if (mc.options.keyAttack.isDown()
         && (this.ignoreUsingItem.get() && !mc.player.isUsingItem() || !this.ignoreUsingItem.get())
         && mc.hitResult != null
         && mc.hitResult.getType() == HitResult.Type.BLOCK
         && PlayerUtil.findTool(mc.hitResult.getBlockPos()) != -1) {
         if (!this.wasDigging) {
            this.oldSlot = mc.player.getInventory().getSelectedSlot();
            if (this.spoof.get()) {
               SpoofSlotComponent.startSpoofing(this, PlayerUtil.findTool(mc.hitResult.getBlockPos()));
            }
         }

         mc.player.getInventory().setSelectedSlot(PlayerUtil.findTool(mc.hitResult.getBlockPos()));
         this.wasDigging = true;
      } else if (!this.wasDigging || !this.switchBack.get() && !this.spoof.get()) {
         this.oldSlot = mc.player.getInventory().getSelectedSlot();
      } else {
         mc.player.getInventory().setSelectedSlot(this.oldSlot);
         SpoofSlotComponent.stopSpoofing(this);
         this.wasDigging = false;
      }
   }
}
