package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.AutoProjectile;
import wtf.moonlight.module.impl.combat.NewArmorBreaker;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;

/**
 * One switch for every module's debug output. While enabled, each ticked entry forces that module's own debug option on;
 * turning the entry (or this module) off puts the module's option back to what it was. Output goes to chat and latest.log.
 */
@ModuleInfo(
   name = "Debug",
   category = Categor.Misc
)
public class Debug extends Module {
   private record Target(BoolValue toggle, Supplier<BoolValue> option) {}

   private final List<Target> targets = new ArrayList<>();
   /** Module option -> value before this module forced it. */
   private final Map<BoolValue, Boolean> saved = new HashMap<>();

   private final BoolValue scaffold = new BoolValue("Scaffold", true, this);
   private final BoolValue autoGapple = this.target("AutoGapple", true, () -> option(AutoGapple.class, "Debug"));
   private final BoolValue armorBreaker = this.target("ArmorBreaker", true, () -> option(NewArmorBreaker.class, "Debug"));
   private final BoolValue armorBreakerTrace = this.target("ArmorBreaker Trace Log", false, () -> option(NewArmorBreaker.class, "Trace Log"));
   private final BoolValue velocity = this.target("Velocity Grim", true, () -> option(Velocity.class, "Grim Debug"));
   private final BoolValue invManager = this.target("InvManager", true, () -> option(InvManager.class, "Debug"));
   private final BoolValue chestStealer = this.target("ChestStealer", true, () -> option(ChestStealer.class, "Debug"));
   private final BoolValue clutch = this.target("Clutch", true, () -> option(Clutch.class, "Debug"));
   private final BoolValue autoProjectile = this.target("AutoProjectile Predict", true, () -> option(AutoProjectile.class, "Predict Log"));
   private final BoolValue viaFix = this.target("ViaFix", true, () -> option(ViaFix.class, "Debug"));
   private final BoolValue autoPlay = this.target("AutoPlay", true, () -> {
      AutoPlay m = Client.INSTANCE.getModuleManager().getModule(AutoPlay.class);
      return m == null ? null : m.debugValue();
   });
   private final BoolValue spammer = this.target("Spammer", false, () -> option(Spammer.class, "Debug"));

   private BoolValue target(String name, boolean on, Supplier<BoolValue> option) {
      BoolValue toggle = new BoolValue(name, on, this);
      this.targets.add(new Target(toggle, option));
      return toggle;
   }

   private static BoolValue option(Class<? extends Module> type, String name) {
      Module m = Client.INSTANCE.getModuleManager() == null ? null : Client.INSTANCE.getModuleManager().getModule(type);
      if (m == null) {
         return null;
      }

      for (Value v : m.getValues()) {
         if (v instanceof BoolValue b && v.getName().equals(name)) {
            return b;
         }
      }

      return null;
   }

   @Override
   public void onEnable() {
      this.apply();
      super.onEnable();
   }

   @Override
   public void onDisable() {
      for (Map.Entry<BoolValue, Boolean> e : this.saved.entrySet()) {
         e.getKey().set(e.getValue());
      }

      this.saved.clear();
      Scaffold.liveTrace = false;
      super.onDisable();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      this.apply();
   }

   private void apply() {
      Scaffold.liveTrace = this.scaffold.get();
      for (Target t : this.targets) {
         BoolValue option = t.option().get();
         if (option == null) {
            continue;
         }

         if (t.toggle().get()) {
            this.saved.putIfAbsent(option, option.get());
            if (!option.get()) {
               option.set(true);
            }
         } else if (this.saved.containsKey(option)) {
            option.set(this.saved.remove(option));
         }
      }
   }
}
