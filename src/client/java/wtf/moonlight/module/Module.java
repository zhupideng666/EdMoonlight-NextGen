package wtf.moonlight.module;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.protocol.Packet;
import net.minecraft.sounds.SoundEvents;
import wtf.moonlight.Client;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.module.impl.display.ArrayListMod;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;
import wtf.moonlight.util.render.SoundUtil;
import wtf.moonlight.util.render.animations.Translate;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

public abstract class Module implements InstanceAccess {
   private final ModuleInfo moduleInfo;
   private final String name;
   private final Categor category;
   private int keyBind;
   private String tag = "";
   private final List<Value> values = new ArrayList<>();
   private boolean hidden;
   private boolean state;
   private boolean expanded;
   private final DecelerateAnimation animation = new DecelerateAnimation(200, 1.0);
   private final Translate translate = new Translate(0.0, 0.0);
  /** Prime 子模式宿主（见 wtf.moonlight.module.submode.ModeHost），随本模块开关同步注册。 */
   private final List<wtf.moonlight.module.submode.ModeHost> modeHosts = new ArrayList<>();

   protected Module() {
      this.moduleInfo = this.getClass().getAnnotation(ModuleInfo.class);
      Objects.requireNonNull(this.moduleInfo, "ModuleInfo annotation is missing on " + this.getClass().getName());
      this.name = this.moduleInfo.name();
      this.category = this.moduleInfo.category();
  // @ModuleInfo keys are 1.8 LWJGL2 codes
      this.keyBind = wtf.moonlight.config.impl.ModuleConfig.lwjgl2ToGlfw(this.moduleInfo.key());
   }

  /** JS 脚本模块用：没有 @ModuleInfo，名字和分类在运行时给出。keyBind 已是 GLFW 键码。 */
   protected Module(String name, Categor category, int keyBind) {
      this.moduleInfo = null;
      this.name = name;
      this.category = category;
      this.keyBind = keyBind;
   }

   public void onEnable() {
   }

   public void onDisable() {
   }

   public void onPreDisable() {
   }

   public void setTag(String tag) {
      if (tag != null && !tag.isEmpty()) {
         String tagStyle = Optional.of(Client.INSTANCE.getModuleManager().getModule(ArrayListMod.class)).map(m -> m.tags.getValue()).orElse("").toLowerCase();
         switch (tagStyle) {
            case "simple":
               this.tag = "§7 " + tag;
               break;
            case "dash":
               this.tag = "§7 - " + tag;
               break;
            case "bracket":
               this.tag = "§7 [" + tag + "]";
               break;
            default:
               this.tag = "";
         }
      } else {
         this.tag = "";
      }
   }

   public boolean isEnabled() {
      return this.state;
   }

   public boolean isDisabled() {
      return !this.state;
   }

   public <M extends Module> boolean isEnabled(Class<M> module) {
      Module mod = Client.INSTANCE.getModuleManager().getModule(module);
      return mod != null && mod.isEnabled();
   }

   public <M extends Module> boolean isDisabled(Class<M> module) {
      Module mod = Client.INSTANCE.getModuleManager().getModule(module);
      return mod.isDisabled();
   }

   public void toggle() {
      this.setEnabled(!this.isEnabled());
   }

   public void setEnabled(boolean enabled) {
      if (this.state != enabled) {
         this.state = enabled;
  // quietToggle：脚本重载 / Scaffold Helper 这类高频驱动开关时不写 [Toggle] 诊断日志
         if (!quietToggle) {
            logToggleSource(this.getName(), enabled);
         }
         if (enabled) {
            this.enable();
         } else {
            this.onPreDisable();
            this.disable();
         }

         wtf.moonlight.script.ScriptSettingWatch.moduleToggled(this, enabled);
      }
   }

  // 诊断用：记录每次开关和调用来源，排查“开一次触发多次”
   private static void logToggleSource(String name, boolean enabled) {
      StackTraceElement[] trace = Thread.currentThread().getStackTrace();
      StringBuilder source = new StringBuilder();
      int shown = 0;

      for (int i = 3; i < trace.length && shown < 4; i++) {
         String cls = trace[i].getClassName();
         if (!cls.equals(Module.class.getName()) && !cls.startsWith("java.") && !cls.startsWith("jdk.")) {
            if (shown > 0) {
               source.append(" <- ");
            }

            source.append(cls.substring(cls.lastIndexOf('.') + 1)).append('.').append(trace[i].getMethodName()).append(':').append(trace[i].getLineNumber());
            shown++;
         }
      }

      wtf.moonlight.Client.LOGGER.info("[Toggle] {} -> {} via {}", name, enabled ? "ON" : "OFF", source);
   }

  /** 为 true 时开关模块不弹通知、不播声音（脚本重载时批量恢复/关闭模块用）。 */
   public static boolean quietToggle;

   private void enable() {
      Client.INSTANCE.getEventManager().register(this);

      try {
         if (!quietToggle) {
            NotificationManager.postToggle(this.getName(), true);
         }

         this.onEnable();
         if (!quietToggle) {
            this.playClickSound(1.0F);
         }
      } catch (Exception var2) {
         this.handleException(var2);
      }

      this.modeHosts.forEach(wtf.moonlight.module.submode.ModeHost::sync);
   }

   private void disable() {
      Client.INSTANCE.getEventManager().unregister(this);

      try {
         if (!quietToggle) {
            NotificationManager.postToggle(this.getName(), false);
         }

         this.onDisable();
         if (!quietToggle) {
            this.playClickSound(0.8F);
         }
      } catch (Exception var2) {
         this.handleException(var2);
      }

      this.modeHosts.forEach(wtf.moonlight.module.submode.ModeHost::deactivate);
   }

   private void playClickSound(float volume) {
      if (mc.player != null) {
         String var2 = Client.INSTANCE.getModuleManager().getModule(Interface.class).soundMode.getValue();
         switch (var2) {
            case "Default":
               mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, volume));
               break;
            case "Sigma":
               if (this.state) {
                  SoundUtil.playSound(Client.id("sound/jello/activate.wav"), 1.0F);
               } else {
                  SoundUtil.playSound(Client.id("sound/jello/deactivate.wav"), 1.0F);
               }
               break;
            case "Nova":
               if (this.state) {
                  SoundUtil.playSound(Client.id("sound/nova/enable.wav"), 1.0F);
               } else {
                  SoundUtil.playSound(Client.id("sound/nova/disable.wav"), 1.0F);
               }
         }
      }
   }

   private void handleException(Exception e) {
      if (mc.player != null) {
         e.printStackTrace();
      }
   }

   public <M extends Module> M getModule(Class<M> clazz) {
      return Client.INSTANCE.getModuleManager().getModule(clazz);
   }

   public void addValues(Value... settings) {
      this.values.addAll(Arrays.asList(settings));
   }

   public void addValue(Value value) {
      this.addValues(value);
   }

  /** 声明一个设置分组标题：生成 ClickGUI 的可折叠卡片，并把标题按声明顺序插进设置列表。 */
   protected LabelValue group(String title) {
      LabelValue label = new LabelValue(title, true);
      this.addValue(label);
      return label;
   }

   public void addModeHost(wtf.moonlight.module.submode.ModeHost host) {
      this.modeHosts.add(host);
   }

   public void sendPacket(Packet packet) {
      PacketUtils.sendPacket(packet);
   }

   public void sendPacketNoEvent(Packet packet) {
      PacketUtils.sendPacketNoEvent(packet);
   }

   public Value getValue(String valueName) {
      Value direct = this.values.stream().filter(value -> value.getName().equalsIgnoreCase(valueName)).findFirst().orElse(null);
      if (direct != null) {
         return direct;
      }

  // 选择器改过名：命令和脚本继续用旧标签也能找到对应设置
      for (Value value : this.values) {
         for (String legacy : ModeNames.legacySelectorKeys(value.getName())) {
            if (legacy.equalsIgnoreCase(valueName)) {
               return value;
            }
         }
      }

      return null;
   }

   public String getName() {
      return this.name;
   }

   public Categor getCategory() {
      return this.category;
   }

   public int getKeyBind() {
      return this.keyBind;
   }

   public void setKeyBind(int keyBind) {
      this.keyBind = keyBind;
   }

   public String getTag() {
      return this.tag;
   }

   public List<Value> getValues() {
      return this.values;
   }

   public boolean isHidden() {
      return this.hidden;
   }

   public void setHidden(boolean hidden) {
      this.hidden = hidden;
   }

   public boolean isExpanded() {
      return this.expanded;
   }

   public void setExpanded(boolean expanded) {
      this.expanded = expanded;
   }

   public DecelerateAnimation getAnimation() {
      return this.animation;
   }

   public Translate getTranslate() {
      return this.translate;
   }
}
