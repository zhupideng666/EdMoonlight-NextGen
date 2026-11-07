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
   /** Setback (S08): block under the feet, movement state, speed attribute (was ViaFix Debug). */
   private final BoolValue setbackLog = new BoolValue("Setback Log", true, this);
   private final BoolValue autoPlay = this.target("AutoPlay", true, () -> {
      AutoPlay m = Client.INSTANCE.getModuleManager().getModule(AutoPlay.class);
      return m == null ? null : m.debugValue();
   });
   private final BoolValue spammer = this.target("Spammer", false, () -> option(Spammer.class, "Debug"));
   /** Screen / camera / player state, logged when it changes and when F2 is pressed ([StateDbg] in latest.log). */
   private final BoolValue stateProbe = new BoolValue("Screen State", true, this);
   private String lastState = "";
   private boolean f2Down;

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

   private int worldTicks;

   @EventTarget
   public void onWorld(wtf.moonlight.events.misc.WorldEvent event) {
      this.worldTicks = 10;
   }

   @EventTarget
   public void onPacket(wtf.moonlight.events.packet.PacketEvent event) {
      net.minecraft.client.player.LocalPlayer p = net.minecraft.client.Minecraft.getInstance().player;
      if (this.setbackLog.get() && this.worldTicks <= 0 && p != null
         && event.getPacket() instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket s08) {
         wtf.moonlight.util.debug.SetbackLog.onSetback(p, s08);
      }
   }

   @EventTarget
   public void onTick(TickEvent event) {
      if (this.worldTicks > 0) {
         this.worldTicks--;
      }

      this.apply();
      if (this.stateProbe.get()) {
         this.probe();
      }
   }

   private void probe() {
      net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
      net.minecraft.client.player.LocalPlayer p = mc.player;
      net.minecraft.client.Camera cam = mc.gameRenderer.mainCamera();
      net.minecraft.client.gui.screens.Screen screen = mc.gui.screen();
      String state = "screen=" + (screen == null ? "-" : screen.getClass().getName())
         + " overlay=" + (mc.gui.overlay() == null ? "-" : mc.gui.overlay().getClass().getSimpleName())
         + " level=" + (mc.level != null)
         + (p == null ? " player=-" : " hp=" + Math.round(p.getHealth()) + " dead=" + p.isDeadOrDying() + " mode=" + mc.gameMode.getPlayerMode()
            + " camEntity=" + (mc.getCameraEntity() == p ? "self" : mc.getCameraEntity() == null ? "-" : mc.getCameraEntity().getClass().getSimpleName())
            + " inWall=" + p.isInWall() + " camType=" + mc.options.getCameraType())
         + " hudHidden=" + mc.gameRenderer.gameRenderState().guiRenderState.isHudHidden + " fov=" + Math.round(cam.getFov())
         + " fluid=" + cam.getFluidInCamera() + " joining=" + wtf.moonlight.gui.main.MenuSky.joining();
      long window = mc.getWindow().handle();
      boolean f2 = org.lwjgl.glfw.GLFW.glfwGetKey(window, org.lwjgl.glfw.GLFW.GLFW_KEY_F2) == org.lwjgl.glfw.GLFW.GLFW_PRESS;
      boolean shot = f2 && !this.f2Down;
      this.f2Down = f2;
      if (shot || !state.equals(this.lastState)) {
         this.lastState = state;
         wtf.moonlight.Client.LOGGER.info("[StateDbg]{} {}", shot ? " (F2)" : "", state);
      }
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
