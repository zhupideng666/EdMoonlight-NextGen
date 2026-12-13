package wtf.moonlight.module;

import com.cubk.EventTarget;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import wtf.moonlight.Client;
import wtf.moonlight.events.misc.KeyPressEvent;
import wtf.moonlight.events.misc.KeyReleaseEvent;
import wtf.moonlight.module.impl.combat.AimAssist;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.AutoClicker;
import wtf.moonlight.module.impl.combat.AutoGapple;
import wtf.moonlight.module.impl.combat.AutoPotion;
import wtf.moonlight.module.impl.combat.AutoProjectile;
import wtf.moonlight.module.impl.combat.AutoRod;
import wtf.moonlight.module.impl.combat.BackTrack;
import wtf.moonlight.module.impl.combat.BowAimBot;
import wtf.moonlight.module.impl.combat.Critical;
import wtf.moonlight.module.impl.combat.KeepSprint;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.combat.MoreKB;
import wtf.moonlight.module.impl.combat.NewArmorBreaker;
import wtf.moonlight.module.impl.combat.Reach;
import wtf.moonlight.module.impl.combat.TargetStrafe;
import wtf.moonlight.module.impl.combat.TickBase;
import wtf.moonlight.module.impl.combat.TimerRange;
import wtf.moonlight.module.impl.combat.Velocity;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.module.impl.display.Chat;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.display.ScoreboardMod;
import wtf.moonlight.module.impl.display.Watermark;
import wtf.moonlight.module.impl.misc.AutoAuthenticate;
import wtf.moonlight.module.impl.misc.AutoPlay;
import wtf.moonlight.module.impl.misc.ClientSpoofer;
import wtf.moonlight.module.impl.misc.Disabler;
import wtf.moonlight.module.impl.misc.FakeLag;
import wtf.moonlight.module.impl.misc.FlagCheck;
import wtf.moonlight.module.impl.misc.FreeLook;
import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.module.impl.misc.HealthBypass;
import wtf.moonlight.module.impl.misc.ItemDetector;
import wtf.moonlight.module.impl.misc.KillSay;
import wtf.moonlight.module.impl.misc.MultiActions;
import wtf.moonlight.module.impl.misc.NameHider;
import wtf.moonlight.module.impl.misc.NoRotate;
import wtf.moonlight.module.impl.misc.NoWindowClose;
import wtf.moonlight.module.impl.misc.SilentView;
import wtf.moonlight.module.impl.misc.Spammer;
import wtf.moonlight.module.impl.misc.Timer;
import wtf.moonlight.module.impl.movement.Blink;
import wtf.moonlight.module.impl.movement.FastLadder;
import wtf.moonlight.module.impl.movement.Fly;
import wtf.moonlight.module.impl.movement.InvMove;
import wtf.moonlight.module.impl.movement.LongJump;
import wtf.moonlight.module.impl.movement.NoFluid;
import wtf.moonlight.module.impl.movement.NoJumpDelay;
import wtf.moonlight.module.impl.movement.NoSlowdown;
import wtf.moonlight.module.impl.movement.NoWeb;
import wtf.moonlight.module.impl.movement.Phase;
import wtf.moonlight.module.impl.movement.SafeWalk;
import wtf.moonlight.module.impl.movement.Scaffold;
import wtf.moonlight.module.impl.movement.Speed;
import wtf.moonlight.module.impl.movement.Sprint;
import wtf.moonlight.module.impl.movement.Step;
import wtf.moonlight.module.impl.movement.WallClimb;
import wtf.moonlight.module.impl.movement.Strafe;
import wtf.moonlight.module.impl.movement.Stuck;
import wtf.moonlight.module.impl.player.AllowEdit;
import wtf.moonlight.module.impl.player.AntiFireball;
import wtf.moonlight.module.impl.player.AntiVoid;
import wtf.moonlight.module.impl.player.AutoPlace;
import wtf.moonlight.module.impl.player.AutoTool;
import wtf.moonlight.module.impl.player.BedNuker;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.Clutch;
import wtf.moonlight.module.impl.player.Eagle;
import wtf.moonlight.module.impl.player.FastBreak;
import wtf.moonlight.module.impl.player.FastPlace;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.impl.player.NoFall;
import wtf.moonlight.module.impl.visual.Animations;
import wtf.moonlight.module.impl.visual.Atmosphere;
import wtf.moonlight.module.impl.visual.BedPlates;
import wtf.moonlight.module.impl.visual.Breadcrumbs;
import wtf.moonlight.module.impl.visual.Brightness;
import wtf.moonlight.module.impl.visual.Camera;
import wtf.moonlight.module.impl.visual.Chams;
import wtf.moonlight.module.impl.visual.ChestESP;
import wtf.moonlight.module.impl.visual.ChinaHat;
import wtf.moonlight.module.impl.visual.ClickGUI;
import wtf.moonlight.module.impl.visual.DamageParticles;
import wtf.moonlight.module.impl.visual.DashTrail;
import wtf.moonlight.module.impl.visual.DeadEffect;
import wtf.moonlight.module.impl.visual.ESP2D;
import wtf.moonlight.module.impl.visual.EnchantGlint;
import wtf.moonlight.module.impl.visual.FireFlies;
import wtf.moonlight.module.impl.visual.GlowESP;
import wtf.moonlight.module.impl.visual.HitBubbles;
import wtf.moonlight.module.impl.visual.HitParticles;
import wtf.moonlight.module.impl.visual.ItemESP;
import wtf.moonlight.module.impl.visual.JumpCircles;
import wtf.moonlight.module.impl.visual.LineGlyphs;
import wtf.moonlight.module.impl.visual.NameTags;
import wtf.moonlight.module.impl.visual.NoRender;
import wtf.moonlight.module.impl.visual.Particles;
import wtf.moonlight.module.impl.visual.PostProcessing;
import wtf.moonlight.module.impl.visual.RealHandItemOverlay;
import wtf.moonlight.module.impl.visual.TargetESP;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.impl.visual.Trajectories;

public final class ModuleManager {
   private static final Comparator<Module> MODULE_COMPARATOR = Comparator.comparing(Module::getName);
   private final Collection<Module> modules = new TreeSet<>(MODULE_COMPARATOR);
   private final Map<Class<? extends Module>, Module> registry = new HashMap<>(128);
   private final Map<Categor, Set<Module>> categories = new EnumMap<>(Categor.class);
  /** 合并 / 改名过的模块：旧名字（旧配置、旧脚本、旧命令、gametest 列表）继续指向现在的模块。 */
   private static final Map<String, String> LEGACY_MODULE_NAMES = Map.of(
      "AntiFall", "NoFall",
      // Fun 玩具改英文名之前的旧名字
      "眨眼", "Eyelid Blink",
      "飞蚊症", "Floaters",
      "近视", "Myopia",
      "物品旋转", "Item Spin");

   public ModuleManager() {
      for (Categor category : Categor.values()) {
         this.categories.put(category, new TreeSet<>(MODULE_COMPARATOR));
      }

      this.addModules(
         AntiBot.class,
         NewArmorBreaker.class,
         AutoClicker.class,
         AutoGapple.class,
         AutoPotion.class,
         AutoProjectile.class,
         AimAssist.class,
         BackTrack.class,
         BowAimBot.class,
         Critical.class,
         wtf.moonlight.module.impl.combat.HitFlick.class,
         wtf.moonlight.module.impl.combat.AnchorOptimizer.class,
         wtf.moonlight.module.impl.combat.CrystalOptimizer.class,
         KeepSprint.class,
         KillAura.class,
         Reach.class,
         TargetStrafe.class,
         MoreKB.class,
         TickBase.class,
         Velocity.class,
         AutoRod.class,
         TimerRange.class,
         Blink.class,
         ClientSpoofer.class,
         Disabler.class,
         FakeLag.class,
         FlagCheck.class,
         NoRotate.class,
         NoWindowClose.class,
         wtf.moonlight.module.impl.misc.Debug.class,
         wtf.moonlight.module.impl.misc.IngameIMEModule.class,
         Timer.class,
         AutoAuthenticate.class,
         AutoPlay.class,
         HackerDetector.class,
         HealthBypass.class,
         ItemDetector.class,
         KillSay.class,
         MultiActions.class,
         Spammer.class,
         wtf.moonlight.module.impl.misc.IRC.class,
         Stuck.class,
         InvMove.class,
         LongJump.class,
         wtf.moonlight.module.impl.movement.HighJump.class,
         NoJumpDelay.class,
         NoSlowdown.class,
         Phase.class,
         SafeWalk.class,
         Speed.class,
         Sprint.class,
         Step.class,
         WallClimb.class,
         Strafe.class,
         Fly.class,
         FastLadder.class,
         Scaffold.class,
         NoFluid.class,
         wtf.moonlight.module.impl.movement.Jesus.class,
         NoWeb.class,
         AllowEdit.class,
         AntiFireball.class,
         AutoTool.class,
         Eagle.class,
         FastBreak.class,
         wtf.moonlight.module.impl.player.PacketBreak.class,
         wtf.moonlight.module.impl.misc.HeyPixelProtocol.class,
         FastPlace.class,
         wtf.moonlight.module.impl.player.FastUse.class,
         wtf.moonlight.module.impl.player.AntiHunger.class,
         wtf.moonlight.module.impl.misc.Regen.class,
         wtf.moonlight.module.impl.misc.LookTP.class,
         wtf.moonlight.module.impl.fun.MorePig.class,
         wtf.moonlight.module.impl.fun.GifRenderer.class,
         wtf.moonlight.module.impl.fun.EyeCare.class,
          wtf.moonlight.module.impl.fun.Myopia.class,
          wtf.moonlight.module.impl.fun.Floaters.class,
          wtf.moonlight.module.impl.fun.EyelidBlink.class,
         wtf.moonlight.module.impl.fun.Balloon.class,
         wtf.moonlight.module.impl.fun.Bonk.class,
         wtf.moonlight.module.impl.fun.ItemSpin.class,
         wtf.moonlight.module.impl.fun.ScaffoldHelper.class,
         InvManager.class,
         NoFall.class,
         AntiVoid.class,
         AutoPlace.class,
         ChestStealer.class,
         BedNuker.class,
         Clutch.class,
         Atmosphere.class,
         Animations.class,
         HitParticles.class,
         BedPlates.class,
         Camera.class,
         Chams.class,
         ChestESP.class,
         ClickGUI.class,
         DashTrail.class,
         DeadEffect.class,
         ESP2D.class,
         NameTags.class,
         FireFlies.class,
         Particles.class,
         FreeLook.class,
         Brightness.class,
         GlowESP.class,
         ChinaHat.class,
         HitBubbles.class,
         JumpCircles.class,
         LineGlyphs.class,
         SilentView.class,
         Trajectories.class,
         TargetESP.class,
         TargetHUD.class,
         Breadcrumbs.class,
         wtf.moonlight.module.impl.visual.NeonAura.class,
         wtf.moonlight.module.impl.visual.NeonTrail.class,
         wtf.moonlight.module.impl.visual.NeonBlock.class,
         wtf.moonlight.module.impl.visual.ScreenGlow.class,
         wtf.moonlight.module.impl.visual.NeonFootprints.class,
         wtf.moonlight.module.impl.visual.GroundRipple.class,
         wtf.moonlight.module.impl.visual.NeonGrid.class,
         wtf.moonlight.module.impl.visual.MagicCircle.class,
         wtf.moonlight.module.impl.visual.NeonPuddles.class,
         wtf.moonlight.module.impl.visual.Dreamcore.class,
         wtf.moonlight.module.impl.visual.DreamMist.class,
         wtf.moonlight.module.impl.visual.Ambience.class,
         wtf.moonlight.module.impl.visual.Aurora.class,
         wtf.moonlight.module.impl.visual.MoonlightSky.class,
         DamageParticles.class,
         ItemESP.class,
         NameHider.class,
         EnchantGlint.class,
         Chat.class,
         Interface.class,
         wtf.moonlight.module.impl.display.IslandHud.class,
         wtf.moonlight.module.impl.display.KeyBindHud.class,
         wtf.moonlight.module.impl.display.KeystrokesHud.class,
         wtf.moonlight.module.impl.display.LyricsHud.class,
         wtf.moonlight.module.impl.display.PlayerListHud.class,
         wtf.moonlight.module.impl.display.PotionHud.class,
         wtf.moonlight.module.impl.display.ArmorHud.class,
         wtf.moonlight.module.impl.display.InventoryHud.class,
         wtf.moonlight.module.impl.display.NotificationHud.class,
         wtf.moonlight.module.impl.display.ProgressBarHud.class,
         Watermark.class,
         ArrayListMod.class,
         ScoreboardMod.class,
         PostProcessing.class,
         RealHandItemOverlay.class,
         NoRender.class,
         wtf.moonlight.module.impl.accessories.Headwear.class,
         wtf.moonlight.module.impl.accessories.Wings.class,
         wtf.moonlight.module.impl.accessories.Cape.class,
         wtf.moonlight.module.impl.accessories.Pet.class
      );
      Client.INSTANCE.getEventManager().register(this);
   }

   @SafeVarargs
   public final void addModules(Class<? extends Module>... moduleClasses) {
      for (Class<? extends Module> moduleClass : moduleClasses) {
         try {
            Module module = moduleClass.getDeclaredConstructor().newInstance();
            this.modules.add(module);
            this.registry.put(moduleClass, module);
            Categor category = moduleClass.getAnnotation(ModuleInfo.class).category();
            Set<Module> categoryModules = this.categories.get(category);
            categoryModules.add(module);
            this.categories.put(category, categoryModules);
         } catch (Exception | LinkageError var9) {
  // one broken module must not stop the client (a static initialiser failing is a LinkageError)
            Client.LOGGER.error("Failed to instantiate module: {}", moduleClass.getSimpleName(), var9);
         }
      }
   }

  /** 运行时注册（JS 脚本模块）。同名模块已存在时返回 false。 */
   public boolean addModule(Module module) {
      if (this.getModule(module.getName()) != null || !this.modules.add(module)) {
         return false;
      }

      this.categories.get(module.getCategory()).add(module);
      return true;
   }

  /** 移除运行时注册的模块（调用方负责先关掉它）。 */
   public void removeModule(Module module) {
      this.modules.remove(module);
      this.categories.get(module.getCategory()).remove(module);
   }

   @NotNull
   public <T extends Module> T getModule(Class<T> moduleClass) {
      return (T)this.registry.get(moduleClass);
   }

   @Nullable
   public Module getModule(String name) {
      Module direct = this.modules.stream().filter(m -> m.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
      if (direct != null) {
         return direct;
      }

      for (java.util.Map.Entry<String, String> alias : LEGACY_MODULE_NAMES.entrySet()) {
         if (alias.getKey().equalsIgnoreCase(name)) {
            return this.getModule(alias.getValue());
         }
      }

      return null;
   }

   @NotNull
   public Set<Module> getModulesByCategory(Categor category) {
      return this.categories.get(category);
   }

  // 按键边沿触发：同一个键按下后必须先收到松开才会再次切换（安卓 FCL 等会连发按下事件）
   private final java.util.Map<Integer, Long> heldBindKeys = new java.util.HashMap<>();
   private static final long HELD_KEY_TIMEOUT_MS = 1000L;

   private int loggedRepeatKey = Integer.MIN_VALUE;

   public void onBindKeyReleased(int key) {
      this.heldBindKeys.remove(key);
      if (this.loggedRepeatKey == key) {
         this.loggedRepeatKey = Integer.MIN_VALUE;
      }
   }

   @EventTarget
   public void onKeyRelease(KeyReleaseEvent event) {
      this.onBindKeyReleased(event.getKey());
   }

   @EventTarget
   public void onKey(KeyPressEvent event) {
      int key = event.getKey();
      long now = System.currentTimeMillis();
      Long pressedAt = this.heldBindKeys.get(key);
      if (pressedAt != null && now - pressedAt < HELD_KEY_TIMEOUT_MS) {
  // 防止松开事件丢失导致按键永远失效：超时后放行
  // 每次按下只记一条（安卓启动器按住时会按重复频率连发 PRESS，原来每条都打日志）
         if (this.loggedRepeatKey != key) {
            this.loggedRepeatKey = key;
            wtf.moonlight.Client.LOGGER.info("[KeyBind] ignored duplicate press key={} ({}ms after first press, no release yet)", key, now - pressedAt);
         }

         return;
      }

      this.heldBindKeys.put(key, now);

      for (Module module : this.modules) {
         if (module.getKeyBind() == key) {
            wtf.moonlight.Client.LOGGER.info("[KeyBind] key={} toggles {}", key, module.getName());
            module.toggle();
         }
      }
   }

   public Collection<Module> getModules() {
      return List.copyOf(this.modules);
   }
}
