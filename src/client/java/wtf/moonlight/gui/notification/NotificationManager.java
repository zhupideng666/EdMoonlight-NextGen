package wtf.moonlight.gui.notification;
import wtf.moonlight.Client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.resources.Identifier;
import wtf.moonlight.util.render.ScaledResolution;

import java.awt.Color;
import java.util.Deque;
import java.util.concurrent.ConcurrentLinkedDeque;
import wtf.moonlight.util.render.legacy.GlStateManager;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.RoundedUtil;
import wtf.moonlight.util.render.animations.Translate;
import wtf.moonlight.util.render.animations.advanced.Animation;
import wtf.moonlight.util.render.animations.advanced.Direction;

public class NotificationManager implements InstanceAccess {
   public static final Deque<Notification> notifications = new ConcurrentLinkedDeque<>();
   public static float toggleTime = 2.0F;

   public static void post(NotificationType type, String title, String description) {
      post(new Notification(type, title, description));
   }

   public static void post(NotificationType type, String title, String description, float time) {
      post(new Notification(type, title, description, time));
   }

   public static void post(NotificationType type, String title) {
      post(new Notification(type, title, title));
   }

   /** 模块开关通知：普通通知样式不变，Island 会把它们合并成滑动开关。 */
   public static void postToggle(String module, boolean enabled) {
      String description = module + (enabled ? ChatFormatting.GREEN + " enabled" : ChatFormatting.RED + " disabled");
      post(new Notification(enabled ? NotificationType.OKAY : NotificationType.WARNING, "Module", description).asToggle(module, enabled));
   }

   private static wtf.moonlight.module.impl.display.NotificationHud hud() {
      return INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.display.NotificationHud.class);
   }

   private static void post(Notification notification) {
      if (hud().isEnabled()) {
         notifications.add(notification);
      }
   }

   // 同屏上限：超出时从最旧的开始提前收起（只在正常渲染阶段做，shader 阶段沿用结果）
   private static void enforceLimit(ScaledResolution sr) {
      int limit = hud().max.getValue().intValue();
      if (hud().mode.is("Default")) {
         // Default 从准星下方 55px 往下堆叠，额外保证不压到物品栏（底部约 40px）
         int fit = (int)((sr.getScaledHeight() / 2.0F - 55.0F - 40.0F) / 19.0F);
         limit = Math.min(limit, Math.max(1, fit));
      }

      int alive = 0;
      for (Notification notification : notifications) {
         if (!notification.isExpired()) {
            alive++;
         }
      }

      for (Notification notification : notifications) {
         if (alive <= limit) {
            break;
         }

         if (!notification.isExpired()) {
            notification.forceOut();
            alive--;
         }
      }
   }

   // Default 模式描述走 NoFormat，§a/§c 会被吞掉，开/关只能靠图标区分；用压低饱和度的类型色，深色底上不刺眼
   public static int typeTint(NotificationType type) {
      return switch (type) {
         case OKAY -> new Color(110, 220, 140).getRGB();
         case INFO -> new Color(130, 180, 235).getRGB();
         case NOTIFY -> new Color(235, 200, 100).getRGB();
         case WARNING -> new Color(235, 105, 105).getRGB();
      };
   }

   public static void publish(ScaledResolution sr, boolean shader) {
      publish(sr, shader, false);
   }

   // 模糊遮罩：模板缓冲只认“是否通过 alpha 测试”，遮罩颜色本身不影响模糊强度。
   // 原先用 bgColor×淡入进度画遮罩，而 alphaFunc 常被别处绕过 GlStateManager 缓存留在 0.1，
   // 低透明度像素被丢弃，模糊要等淡入走到一定程度才出现。改为不透明遮罩，首帧即生效（与 ProgressBar/BlockRate 一致）。
   private static Color shaderMask(Interface setting, boolean blurPass, float fade) {
      return blurPass ? Color.WHITE : ColorUtil.applyOpacity(new Color(setting.bgColor(), true), fade);
   }

   public static void publish(ScaledResolution sr, boolean shader, boolean blurPass) {
      // JS 脚本样式（hud.style("notifications", ...)）：脚本自己画，模糊遮罩阶段跳过
      if (wtf.moonlight.script.HudStyles.active("notifications")) {
         if (!shader) {
            enforceLimit(sr);
            wtf.moonlight.script.HudStyles.draw("notifications", wtf.moonlight.script.HudStyleData::notifications);
         }

         return;
      }

      // Naven：宽高各自平滑、到期收回宽度后才移除，和下面按 Animation 方向的流程不同
      if (hud().mode.is(NavenNotification.MODE)) {
         if (!shader) {
            enforceLimit(sr);
         }

         NavenNotification.publish(sr, shader, blurPass);
         return;
      }

      // Southside（OneConfig 通知）：自己的进出/位置动画，没有阴影/模糊阶段
      if (hud().mode.is(SouthsideNotification.MODE)) {
         if (!shader) {
            enforceLimit(sr);
         }

         SouthsideNotification.publish(sr, shader);
         return;
      }

      // Remix (NTE): Fuliki / Xylitol (Remix), top-right, removed by Remix lifetime
      if (RemixNotification.is(hud().mode.getValue())) {
         if (!shader) {
            enforceLimit(sr);
         }

         RemixNotification.publish(sr, shader, hud().mode.getValue());
         return;
      }

      // Flux：自己的滑入/堆叠动画，模糊在正常阶段直接画
      if (hud().mode.is(FluxNotification.MODE)) {
         if (!shader) {
            enforceLimit(sr);
         }

         FluxNotification.publish(sr, shader);
         return;
      }

      float yOffset = 0.0F;
      Interface setting = INSTANCE.getModuleManager().getModule(Interface.class);
      if (!shader) {
         enforceLimit(sr);
      }

      for (Notification notification : notifications) {
         float width = (float)notification.getWidth();
         float height = (float)notification.getHeight();
         Animation animation = notification.getAnimation();
         animation.setDirection(notification.isExpired() ? Direction.BACKWARDS : Direction.FORWARDS);
         // 原先 Exhi 模式被排除在移除之外，但收起动画结束后它本来就不再绘制，队列只会无限增长
         if (notification.getAnimation().finished(Direction.BACKWARDS)) {
            notifications.remove(notification);
         }

         if (!animation.finished(Direction.BACKWARDS)) {
            float x = 0.0F;
            float y = 0.0F;
            float actualOffset = 0.0F;
            String var12 = hud().mode.getValue();
            switch (var12) {
               case "Augustus":
                  animation.setDuration(500);
                  actualOffset = 10.0F;
                  x = sr.getScaledWidth() - width * (float)animation.getOutput();
                  y = sr.getScaledHeight() - (yOffset + 18.0F + height);
                  RoundedUtil.drawRound(x, y, width, height, 4.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(0), true));
                  if (!shader) {
                     Fonts.esp.get(15.0F).drawStringWithShadow(notification.getDescription(), x + 13.0F, y + 15.0F, -1);
                  }

                  yOffset += (float)((height + actualOffset) * animation.getOutput());
                  break;
               case "Augustus 2":
                  // 坐标在 shader 阶段也要算，否则模糊遮罩画在 (0,0)
                  notification.getAnimation().setDuration(300);
                  actualOffset = 2.0F;
                  x = (float)(sr.getScaledWidth() - (width + 2.0F) * animation.getOutput());
                  y = sr.getScaledHeight() - 2 - height - yOffset;
                  if (!shader) {
                     RenderUtil.drawRect(x, y, width, height, INSTANCE.getModuleManager().getModule(Interface.class).bgColor());
                     RenderUtil.drawVanillaShadow(mc.font, notification.getTitle(), x + 7.0F, y + 7.0F, new Color(255, 255, 255, 255).getRGB());
                     RenderUtil.drawVanillaShadow(mc.font, notification.getDescription(), x + 7.0F, y + 18.0F, new Color(255, 255, 255, 120).getRGB());
                     RenderUtil.drawRect(
                        x,
                        y + height - 1.0F,
                        width * Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F),
                        1.0F,
                        INSTANCE.getModuleManager().getModule(Interface.class).color()
                     );
                  } else {
                     RenderUtil.drawRect(x, y, width, height, shaderMask(setting, blurPass, 1.0F).getRGB());
                  }

                  yOffset += (height + actualOffset) * (float)notification.getAnimation().getOutput();
                  break;
               case "Default":
                  actualOffset = 3.0F;
                  float bgWidth = Math.max(width, (float)(Fonts.interMedium.get(15.0F).getStringWidth(notification.getDescription()) + 30));
                  float iconAreaWidth = 15.0F;
                  x = (sr.getScaledWidth() - bgWidth) / 2.0F;
                  y = sr.getScaledHeight() / 2.0F - height / 2.0F + 55.0F + yOffset;
                  float yVal = y;
                  float fade = (float)Math.max(0.1, notification.getAnimation().getOutput());
                  if (!shader) {
                     RoundedUtil.drawRound(x, yVal, bgWidth, height, 4.0F, ColorUtil.applyOpacity(new Color(setting.bgColor(), true), fade));
                     float textWidth = Fonts.interMedium.get(15.0F).getStringWidth(notification.getDescription());
                     float textX = x + iconAreaWidth + (bgWidth - iconAreaWidth - textWidth) / 2.0F;
                     float lineX = textX - 6.0F;
                     RenderUtil.drawRect(lineX, yVal + 3.5F, 0.6F, height - 6.0F, ColorUtil.applyOpacity(new Color(100, 100, 100, 150), fade));
                     float iconX = x + (iconAreaWidth - 8.0F) / 2.0F;
                     float iconY = yVal + (height - 2.0F) / 2.0F;
                     // 字体渲染器把 alpha=0 当作不透明，淡出最后几帧会闪一下，低透明度时直接跳过文字
                     if (fade > 0.15F) {
                        int iconColor = ColorUtil.applyOpacity(hud().typedIcon.get() ? typeTint(notification.getNotificationType()) : -1, fade);
                        if (notification.getNotificationType() == NotificationType.INFO) {
                           Fonts.noti.get(20.0F).drawStringNoFormat("B", iconX + 2.0F, iconY, iconColor);
                        } else if (notification.getNotificationType() == NotificationType.NOTIFY) {
                           Fonts.noti.get(20.0F).drawStringNoFormat("A", iconX + 2.0F, iconY, iconColor);
                        } else if (notification.getNotificationType() == NotificationType.WARNING) {
                           // icon.ttf 的开关图形墨迹中心偏字体盒下半部，按实测墨迹中心微调使其在 16px 条内居中
                           Fonts.Icon.get(20.0F).drawStringNoFormat("q", iconX - 0.5F, iconY - 1.0F, iconColor);
                        } else {
                           Fonts.Icon.get(20.0F).drawStringNoFormat("X", iconX - 0.5F, iconY - 1.0F, iconColor);
                        }

                        Fonts.interMedium
                           .get(15.0F)
                           .drawCenteredStringNoFormat(
                              notification.getDescription(),
                              x + iconAreaWidth + (bgWidth - iconAreaWidth) / 2.0F,
                              yVal + Fonts.interMedium.get(15.0F).getMiddleOfBox(height) + 2.0F,
                              ColorUtil.applyOpacity(-1, fade)
                           );
                     }
                  } else {
                     // 阴影/模糊跟随淡入淡出，否则收起时会残留一块不透明的影子
                     RoundedUtil.drawRound(x, yVal, bgWidth, height, 4.0F, shaderMask(setting, blurPass, fade));
                  }

                  yOffset += (height + actualOffset) * (float)notification.getAnimation().getOutput();
                  break;
               case "Test":
                  notification.getAnimation().setDuration(200);
                  actualOffset = 3.0F;
                  x = sr.getScaledWidth() - (width + 5.0F);
                  float heightVal = (float)(height * notification.getAnimation().getOutput());
                  float testYVal = y + height - heightVal;
                  if (!shader) {
                     RoundedUtil.drawRound(
                        x,
                        testYVal,
                        width,
                        heightVal,
                        4.0F,
                        ColorUtil.applyOpacity(
                           new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(), true), (float)notification.getAnimation().getOutput()
                        )
                     );
                     Fonts.interSemiBold
                        .get(15.0F)
                        .drawCenteredStringNoFormat(
                           notification.getTitle(),
                           x + width / 2.0F,
                           testYVal + 2.0F,
                           ColorUtil.applyOpacity(Color.WHITE.getRGB(), (float)notification.getAnimation().getOutput())
                        );
                     Fonts.interSemiBold
                        .get(15.0F)
                        .drawCenteredStringNoFormat(
                           notification.getDescription(),
                           x + width / 2.0F,
                           testYVal + 2.0F + Fonts.interSemiBold.get(15.0F).getHeight(),
                           ColorUtil.applyOpacity(Color.WHITE.getRGB(), (float)notification.getAnimation().getOutput())
                        );
                  } else {
                     RoundedUtil.drawRound(
                        x,
                        testYVal,
                        width,
                        heightVal,
                        4.0F,
                        shaderMask(setting, blurPass, 1.0F)
                     );
                  }

                  yOffset += (height + actualOffset) * (float)notification.getAnimation().getOutput();
                  break;
               case "Test2":
                  // 坐标在 shader 阶段也要算，否则模糊遮罩画在 (0,0)
                  notification.getAnimation().setDuration(350);
                  actualOffset = 10.0F;
                  x = (float)(sr.getScaledWidth() - (width + 5.0F) * animation.getOutput());
                  y = sr.getScaledHeight() - 43 - height - yOffset;
                  if (!shader) {
                     RenderUtil.drawRect(x, y, width, height, INSTANCE.getModuleManager().getModule(Interface.class).bgColor());
                     Fonts.interSemiBold.get(17.0F).drawStringNoFormat(notification.getTitle(), x + 7.0F, y + 7.0F, new Color(255, 255, 255, 255).getRGB());
                     Fonts.interRegular
                        .get(17.0F)
                        .drawStringNoFormat(notification.getDescription(), x + 7.0F, y + 18.0F, new Color(255, 255, 255, 120).getRGB());
                     RenderUtil.drawRect(
                        x,
                        y + height - 1.0F,
                        width * Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F),
                        1.0F,
                        INSTANCE.getModuleManager().getModule(Interface.class).color()
                     );
                  } else {
                     RenderUtil.drawRect(x, y, width, height, shaderMask(setting, blurPass, 1.0F).getRGB());
                  }

                  yOffset += (height + actualOffset) * (float)notification.getAnimation().getOutput();
                  break;
               case "Exhi":
                  Translate translate = notification.getTranslate();
                  boolean middlePos = hud().center.get()
                     && mc.player != null
                     && (mc.gui.screen() instanceof ChatScreen || mc.gui.screen() == null);
                  int scaledHeight = sr.getScaledHeight();
                  int scaledWidth = sr.getScaledWidth();
                  y = middlePos ? (int)(scaledHeight / 2.0F + 43.0F) : scaledHeight - (mc.gui.screen() instanceof ChatScreen ? 45 : 31);
                  if (!notification.isExpired()) {
                     translate.translate(middlePos ? scaledWidth / 2.0F - width / 2.0F : scaledWidth - width, y + yOffset);
                     if (middlePos) {
                        yOffset += height;
                     }
                  } else {
                     translate.translate(scaledWidth, y + yOffset);
                     if (!middlePos) {
                        yOffset += height;
                     }
                  }

                  if (!shader) {
                     RenderUtil.drawRect((float)translate.getX(), (float)translate.getY(), width, height, new Color(0, 0, 0, 185).getRGB());
                     float percentagex = Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F);
                     RenderUtil.drawRect(
                        (float)(translate.getX() + width * percentagex),
                        (float)(translate.getY() + height - 1.0),
                        width - width * percentagex,
                        1.0F,
                        notification.getNotificationType().getColor().getRGB()
                     );
                     RenderUtil.drawImage(
                        Client.id("texture/noti/" + notification.getNotificationType().getName() + ".png"),
                        (float)translate.getX() + 2.0F,
                        (float)translate.getY() + 4.5F,
                        18,
                        18
                     );
                     Fonts.interRegular.get(18.0F).drawStringNoFormat(notification.getTitle(), translate.getX() + 21.5, translate.getY() + 4.5, -1);
                     Fonts.interRegular.get(14.0F).drawStringNoFormat(notification.getDescription(), translate.getX() + 21.5, translate.getY() + 15.5, -1);
                  }

                  if (!middlePos) {
                     yOffset -= height;
                  }
                  break;
               case "Type 2":
                  notification.getAnimation().setDuration(150);
                  actualOffset = 3.0F;
                  x = sr.getScaledWidth() - (width + 5.0F);
                  y = sr.getScaledHeight() - 43 - height - yOffset;
                  GlStateManager.pushMatrix();
                  GlStateManager.translate(x + width / 2.0F, y + height / 2.0F, 0.0F);
                  GlStateManager.scale(animation.getOutput(), animation.getOutput(), animation.getOutput());
                  GlStateManager.translate(-(x + width / 2.0F), -(y + height / 2.0F), 0.0F);
                  if (!shader) {
                     RoundedUtil.drawRound(x, y, width, height, 4.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(), true));
                     RenderUtil.drawCircle(x + 16.0F, y + 15.0F, 0.0F, 360.0F, 13.0F, 0.1F, true, -1);
                     RenderUtil.drawGradientCircle(
                        x + 16.0F,
                        y + 15.0F,
                        0.0F,
                        360.0F,
                        13.0F,
                        INSTANCE.getModuleManager().getModule(Interface.class).color(0),
                        INSTANCE.getModuleManager().getModule(Interface.class).color(90)
                     );
                     if (notification.getNotificationType() == NotificationType.INFO) {
                        Fonts.noti.get(42.0F).drawStringNoFormat("B", x + 11.0F, y + 8.0F, 0);
                     } else if (notification.getNotificationType() == NotificationType.NOTIFY) {
                        Fonts.noti.get(42.0F).drawStringNoFormat("A", x + 14.0F, y + 8.0F, 0);
                     } else if (notification.getNotificationType() == NotificationType.WARNING) {
                        Fonts.noti2.get(42.0F).drawStringNoFormat("L", x + 9.0F, y + 10.0F, 0);
                     } else {
                        Fonts.noti2.get(42.0F).drawStringNoFormat("M", x + 8.0F, y + 10.0F, 0);
                     }

                     Fonts.interSemiBold.get(20.0F).drawStringNoFormat(notification.getTitle(), x + 34.0F, y + 4.0F, -1);
                     Fonts.interMedium.get(17.0F).drawStringNoFormat(notification.getDescription(), x + 34.0F, y + 17.0F, -1);
                  } else {
                     RoundedUtil.drawRound(x, y, width, height, 4.0F, blurPass ? Color.WHITE : new Color(setting.color(), true));
                  }

                  yOffset += (float)((height + actualOffset) * animation.getOutput());
                  GlStateManager.popMatrix();
                  break;
               case "Type 3":
                  animation.setDuration(250);
                  actualOffset = 8.0F;
                  x = sr.getScaledWidth() - (width + 5.0F) * (float)animation.getOutput();
                  y = sr.getScaledHeight() - (yOffset + 18.0F + height);
                  RoundedUtil.drawRound(x, y, width, height, 4.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).bgColor(0), true));
                  RoundedUtil.drawRound(
                     x + 3.0F, y + 5.0F, 25.0F, 25.0F, 4.0F, new Color(INSTANCE.getModuleManager().getModule(Interface.class).color(0), true)
                  );
                  if (!shader) {
                     Fonts.interRegular.get(22.0F).drawStringWithShadow(notification.getTitle(), x + 32.0F, y + 6.0F, -1);
                     Fonts.interRegular.get(20.0F).drawStringWithShadow(notification.getDescription(), x + 32.0F, y + 20.0F, -1);
                     Fonts.noti2
                        .get(50.0F)
                        .drawStringNoFormat(
                           "k",
                           x + 9.5F,
                           y + 10.0F,
                           new Color(INSTANCE.getModuleManager().getModule(Interface.class).color(0), true).darker().darker().darker().getRGB()
                        );
                  }

                  yOffset += (float)((height + actualOffset) * animation.getOutput());
                  break;
               case "Type 4":
                  animation.setDuration(250);
                  actualOffset = 5.0F;
                  x = sr.getScaledWidth() - (width + 5.0F) * (float)animation.getOutput();
                  y = sr.getScaledHeight() - (yOffset + 18.0F + height) * (float)animation.getOutput();
                  RenderUtil.drawRoundedRect(x, y, width, height, 12.0F, INSTANCE.getModuleManager().getModule(Interface.class).bgColor(0));
                  float percentage = Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F);
                  RenderUtil.drawRect(
                     x + 3.0F, y + height - 3.0F, width * percentage - 5.0F, 1.0F, INSTANCE.getModuleManager().getModule(Interface.class).color(0)
                  );
                  Fonts.interSemiBold.get(20.0F).drawString(notification.getTitle(), x + 6.0F, y + 4.0F, -1);
                  Fonts.interSemiBold
                     .get(16.0F)
                     .drawString(notification.getDescription(), x + 6.0F, y + height - Fonts.interSemiBold.get(20.0F).getHeight(), -1);
                  yOffset += (float)((height + actualOffset) * animation.getOutput());
                  break;
               case XylitolNotification.MODE:
                  // Xylitol HUD.drawNotifications / drawNotificationsEffects（offsetValue 恒为 0）
                  animation.setDuration(200);
                  actualOffset = 3.0F;
                  x = (float)(sr.getScaledWidth() - (width + 5.0F) * animation.getOutput());
                  y = sr.getScaledHeight() - (yOffset + 18.0F + 0.0F + height + 15.0F);
                  if (!shader) {
                     XylitolNotification.drawLettuce(notification, x, y, width, height);
                  } else {
                     // 模糊遮罩要不透明；阴影/泛光阶段按 Xylitol 的 bloom 分支画类型色进度
                     XylitolNotification.blurLettuce(notification, x, y, width, height, !blurPass);
                  }

                  yOffset += (float)((height + actualOffset) * animation.getOutput());
                  break;
               case "Type 5":
                  if (!shader) {
                     animation.setDuration(250);
                     actualOffset = 6.0F;
                     x = sr.getScaledWidth() - width * (float)animation.getOutput();
                     y = sr.getScaledHeight() - (yOffset + 18.0F + height);
                     RenderUtil.drawRect(x, y, width, height, new Color(0, 0, 0, 100).getRGB());
                     RenderUtil.drawVanillaString(mc.font, notification.getTitle(), x + 25.0F, y + 4.0F, Color.WHITE.getRGB(), false);
                     RenderUtil.drawVanillaString(mc.font, notification.getDescription(), x + 25.0F, y + 12.5F, Color.GRAY.getRGB(), false);
                     RenderUtil.drawImage(
                        Client.id("texture/noti/" + notification.getNotificationType().getName() + ".png"), x + 3.5F, y + 3.0F, 16, 16
                     );
                     float percentagex = Math.min((float)notification.getTimerUtil().getTime() / notification.getTime(), 1.0F);
                     RenderUtil.drawRect(
                        x + width * percentagex, y + height - 1.0F, width - width * percentagex, 1.0F, notification.getNotificationType().getColor().getRGB()
                     );
                     yOffset += (float)((height + actualOffset) * animation.getOutput());
                  }
            }
         }
      }
   }
}
