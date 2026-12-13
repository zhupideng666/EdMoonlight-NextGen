package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;

/**
 * 所有调试输出的唯一开关面板。
 * <p>
 * 各功能模块不再自带 Debug / Trace Log / Logging / Predict Log 这类设置：开关全部集中在这里按功能分组，
 * 功能代码统一用 {@link #on(Channel)} 判断要不要输出（聊天栏 + latest.log，和以前一样）。
 * 本模块是总开关：模块关闭时所有通道静音；开启后按各通道自己的开关生效。
 * latest.log 里原本就常驻的诊断行（[ChestSteal] / [InvRefill] / [InvDrop] 等）不受影响。
 */
@ModuleInfo(
   name = "Debug",
   category = Categor.Misc
)
public class Debug extends Module {
  /** 一条调试通道。名字就是配置里的键；旧版 Debug 模块的同名键沿用原名字，老配置继续生效。 */
   public enum Channel {
      AUTO_GAPPLE("AutoGapple", true),
      ARMOR_BREAKER("ArmorBreaker", true),
      ARMOR_BREAKER_TRACE("ArmorBreaker Trace Log", false),
      HIT_FLICK("HitFlick", false),
      VELOCITY("Velocity Grim", true),
      VELOCITY_GRIM2("Velocity Grim 2", false),
      VELOCITY_TEST("Velocity Grim Test", false),
      AUTO_PROJECTILE("AutoProjectile Predict", true),
      INV_MANAGER("InvManager", true),
      CHEST_STEALER("ChestStealer", true),
      CLUTCH("Clutch", true),
      NO_FALL_WATER("NoFall Water", false),
      SCAFFOLD("Scaffold", true),
      SPEED("Speed", false),
      AUTO_PLAY("AutoPlay", true),
      SPAMMER("Spammer", false),
      HEYPIXEL("HeyPixel Trace", false),
      DISABLER("Disabler Log", false);

      private final String label;
      private final boolean defaultValue;

      Channel(String label, boolean defaultValue) {
         this.label = label;
         this.defaultValue = defaultValue;
      }
   }

   private static Debug instance;

   private final BoolValue[] switches = new BoolValue[Channel.values().length];

   private final LabelValue groupCombat = this.group("Combat");
   private final BoolValue autoGapple = this.channel(Channel.AUTO_GAPPLE);
   private final BoolValue armorBreaker = this.channel(Channel.ARMOR_BREAKER);
   private final BoolValue armorBreakerTrace = this.channel(Channel.ARMOR_BREAKER_TRACE);
   private final BoolValue hitFlick = this.channel(Channel.HIT_FLICK);
   private final BoolValue velocity = this.channel(Channel.VELOCITY);
   private final BoolValue velocityGrim2 = this.channel(Channel.VELOCITY_GRIM2);
   private final BoolValue velocityTest = this.channel(Channel.VELOCITY_TEST);
   private final BoolValue autoProjectile = this.channel(Channel.AUTO_PROJECTILE);

   private final LabelValue groupPlayer = this.group("Player");
   private final BoolValue invManager = this.channel(Channel.INV_MANAGER);
   private final BoolValue chestStealer = this.channel(Channel.CHEST_STEALER);
   private final BoolValue clutch = this.channel(Channel.CLUTCH);
   private final BoolValue noFallWater = this.channel(Channel.NO_FALL_WATER);

   private final LabelValue groupMovement = this.group("Movement");
   private final BoolValue scaffold = this.channel(Channel.SCAFFOLD);
   private final BoolValue speed = this.channel(Channel.SPEED);

   private final LabelValue groupMisc = this.group("Misc");
   private final BoolValue autoPlay = this.channel(Channel.AUTO_PLAY);
   private final BoolValue spammer = this.channel(Channel.SPAMMER);
   private final BoolValue heyPixel = this.channel(Channel.HEYPIXEL);
   private final BoolValue disabler = this.channel(Channel.DISABLER);

  /** Setback (S08)：脚下方块、移动状态、速度属性（原 ViaFix Debug）。 */
   private final BoolValue setbackLog = new BoolValue("Setback Log", true, this);
  /** Screen / camera / player state, logged when it changes and when F2 is pressed ([StateDbg] in latest.log). */
   private final BoolValue stateProbe = new BoolValue("Screen State", true, this);

   private String lastState = "";
   private boolean f2Down;
   private int worldTicks;

   public Debug() {
      instance = this;
   }

  /**
  * 功能代码唯一的调试判断入口：本模块开启 + 该功能的通道打开才返回 true。
  * 模块还没构造好（启动早期）时返回 false。
  */
   public static boolean on(Channel channel) {
      Debug debug = instance;
      if (debug == null || !debug.isEnabled()) {
         return false;
      }

      BoolValue value = debug.switches[channel.ordinal()];
      return value != null && value.get();
   }

  /** 通道自己的值，不受总开关影响（设置面板的可见性用）。 */
   public static boolean channelValue(Channel channel) {
      Debug debug = instance;
      if (debug == null) {
         return false;
      }

      BoolValue value = debug.switches[channel.ordinal()];
      return value != null && value.get();
   }

   private BoolValue channel(Channel channel) {
      BoolValue value = channel == Channel.ARMOR_BREAKER_TRACE
         ? new BoolValue(channel.label, channel.defaultValue, this, () -> this.channelValue(Channel.ARMOR_BREAKER))
         : new BoolValue(channel.label, channel.defaultValue, this);
      this.switches[channel.ordinal()] = value;
      return value;
   }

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
}
