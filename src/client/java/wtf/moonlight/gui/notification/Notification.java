package wtf.moonlight.gui.notification;

import net.minecraft.client.Minecraft;
import wtf.moonlight.util.render.ScaledResolution;

import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.TimerUtil;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.animations.Translate;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.impl.EaseOutSine;

public class Notification implements InstanceAccess {
   private final NotificationType notificationType;
   private final String title;
   private final String description;
   private final float time;
   private final TimerUtil timerUtil;
   private final Animation animation;
   private final Translate translate;
  // 超出同屏上限时被提前收起
   private boolean forcedOut;
  // 模块开关通知：Island 据此把短时间内的多个开关合并成一行滑动开关
   private String toggleModule;
   private boolean toggleState;

   public Notification(NotificationType type, String title, String description) {
      this(type, title, description, NotificationManager.toggleTime);
   }

   public Notification(NotificationType type, String title, String description, float time) {
      this.title = title;
      this.description = description;
      this.time = (float)((long)(time * 1000.0F));
      this.timerUtil = new TimerUtil();
      this.notificationType = type;
  // Classic 通知用 DecelerateAnimation(300)
      this.animation = INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class).mode.is(ClassicNotification.MODE)
         ? new wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation(300, 1.0)
         : new EaseOutSine(250, 1.0);
      ScaledResolution sr = new ScaledResolution(Minecraft.getInstance());
      this.translate = new Translate(sr.getScaledWidth() - this.getWidth(), sr.getScaledHeight() - this.getHeight());
   }

   public double getWidth() {
      String var1 = INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class).mode.getValue();

      return switch (var1) {
         case "Default" -> Fonts.interMedium.get(15.0F).getStringWidth(this.getDescription()) + 5;
         case "Test" -> Math.max(
               Fonts.interSemiBold.get(15.0F).getStringWidth(this.getTitle()), Fonts.interSemiBold.get(15.0F).getStringWidth(this.getDescription())
            )
            + 5;
         case "Test 2" -> Math.max(
               Fonts.interSemiBold.get(17.0F).getStringWidth(this.getTitle()), Fonts.interRegular.get(17.0F).getStringWidth(this.getDescription())
            )
            + 10;
         case "Exhibition" -> Math.max(
            100.0F,
            Math.max(Fonts.interRegular.get(18.0F).getStringWidth(this.getTitle()) + 2, Fonts.interRegular.get(14.0F).getStringWidth(this.getDescription()))
               + 24.0F
         );
         case "Type 2" -> Math.max(
            100.0F,
            (float)(
               Math.max(Fonts.interRegular.get(18.0F).getStringWidth(this.getTitle()), Fonts.interRegular.get(14.0F).getStringWidth(this.getDescription()))
                  + 70
            )
         );
         case "Type 3" -> Math.max(
               Fonts.interRegular.get(22.0F).getStringWidth(this.getTitle()), Fonts.interRegular.get(20.0F).getStringWidth(this.getDescription())
            )
            + 50;
         case "Nova" -> Math.max(Fonts.esp.get(15.0F).getStringWidth(this.getTitle()), Fonts.esp.get(15.0F).getStringWidth(this.getDescription())) + 23;
         case "Type 4" -> Math.max(
            140,
            Math.max(Fonts.interRegular.get(10.0F).getStringWidth(this.getTitle()), Fonts.interRegular.get(6.0F).getStringWidth(this.getDescription())) + 40
         );
         case ClassicNotification.MODE -> ClassicNotification.width(this);
         case LumenNotification.MODE -> LumenNotification.width(this);
         case EdgeNotification.MODE -> EdgeNotification.width(this);
         case SurgeNotification.MODE -> SurgeNotification.width(this);
         case MoonlightNotification.MODE -> MoonlightNotification.width(this);
         case "Nova 2" -> Math.max(mc.font.width(this.getTitle()), mc.font.width(this.getDescription())) + 10;
         default -> 0.0;
      };
   }

   public double getHeight() {
      String var1 = INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class).mode.getValue();

      return switch (var1) {
         case "Default" -> 16.0;
         case "Test" -> Fonts.interRegular.get(15.0F).getHeight() * 2 + 2;
         case "Test 2", "Nova 2" -> 33.0;
         case "Exhibition" -> 26.0;
         case "Type 2" -> 30.0;
         case "Type 3" -> 35.0;
         case "Nova" -> 29.0;
         case "Type 4" -> 27.0;
         case "Type 5" -> 24.0;
         case ClassicNotification.MODE -> ClassicNotification.HEIGHT;
         case LumenNotification.MODE -> LumenNotification.HEIGHT;
         case EdgeNotification.MODE -> EdgeNotification.height(this);
         case SurgeNotification.MODE -> SurgeNotification.HEIGHT;
         case MoonlightNotification.MODE -> MoonlightNotification.HEIGHT;
         default -> 0.0;
      };
   }

   public NotificationType getNotificationType() {
      return this.notificationType;
   }

   public String getTitle() {
      return this.title;
   }

   public String getDescription() {
      return this.description;
   }

   public float getTime() {
      return this.time;
   }

   public Notification asToggle(String module, boolean state) {
      this.toggleModule = module;
      this.toggleState = state;
      return this;
   }

   public boolean isToggle() {
      return this.toggleModule != null;
   }

   public String getToggleModule() {
      return this.toggleModule;
   }

   public boolean getToggleState() {
      return this.toggleState;
   }

   public void forceOut() {
      this.forcedOut = true;
   }

   public boolean isExpired() {
      return this.forcedOut || this.timerUtil.hasTimeElapsed((long)this.time);
   }

   public TimerUtil getTimerUtil() {
      return this.timerUtil;
   }

   public Animation getAnimation() {
      return this.animation;
   }

   public Translate getTranslate() {
      return this.translate;
   }
}
