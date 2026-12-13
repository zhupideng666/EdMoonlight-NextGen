package wtf.moonlight.gui.main;

import java.time.LocalDate;
import java.time.Month;
import com.cubk.EventTarget;
import net.minecraft.client.Minecraft;
import wtf.moonlight.Client;
import wtf.moonlight.util.DebugUtil;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.gui.notification.NotificationManager;
import wtf.moonlight.gui.notification.NotificationType;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/**
 * 圣诞主题：按本机日期在 {@link #FIRST_DAY}–{@link #LAST_DAY} 日（12 月）自动出现，其余时间什么都不画。
 * 内容：所有菜单背景和 ClickGUI 上的飘雪、月亮上的圣诞帽、主菜单顶部的节日问候、点月亮的节日回复，
 * 以及进入世界时的一条节日通知。
 *
 * <p>JVM 参数 {@code -Dedmoonlight.christmas=on} 强制开启（预览用），{@code =off} 强制关闭。
 */
public final class MenuChristmas {
   public static final int FIRST_DAY = 18;
   public static final int LAST_DAY = 26;
  // 帽子贴图框（月亮半径为单位，相对月心），由 tools/christmas_textures.py 生成贴图时算出（改帽子形状后重新生成并更新这三个数）
   private static final float HAT_X = -1.1025F;
   private static final float HAT_Y = -1.9079F;
   private static final float HAT_SIZE = 1.8545F;
   private static final int MAX_FLAKES = 160;

   private static LocalDate checkedDate;
   private static boolean season;

   private MenuChristmas() {
   }

  /** 每个日历日只计算一次；跨过午夜（比如开着菜单到了 12 月 18 日）会自动生效。 */
   public static boolean active() {
      String force = System.getProperty("edmoonlight.christmas");
      if ("on".equalsIgnoreCase(force) || "true".equalsIgnoreCase(force)) {
         return true;
      }
      if ("off".equalsIgnoreCase(force) || "false".equalsIgnoreCase(force)) {
         return false;
      }
      LocalDate today = LocalDate.now();
      if (!today.equals(checkedDate)) {
         checkedDate = today;
         season = today.getMonth() == Month.DECEMBER && today.getDayOfMonth() >= FIRST_DAY && today.getDayOfMonth() <= LAST_DAY;
      }
      return season;
   }

  /** 主菜单顶部的问候；不在节日期间返回 null。 */
   public static String greeting() {
      if (!active()) {
         return null;
      }
      LocalDate today = LocalDate.now();
      if (today.getMonth() != Month.DECEMBER) {
         return "Merry Christmas · 圣诞快乐";
      }
      int day = today.getDayOfMonth();
      if (day < 24) {
         return "距离圣诞节还有 " + (25 - day) + " 天";
      }
      if (day == 24) {
         return "平安夜快乐 · 今晚的月亮也戴上了帽子";
      }
      if (day == 25) {
         return "Merry Christmas · 圣诞快乐";
      }
      return "圣诞快乐，新的一年也请多指教";
   }

  /**
  * 飘雪。每片雪的位置只由编号和时间决定，没有逐帧状态：同一帧里背景被画两次也不会让雪走快。
  * 数量随屏幕面积变化；大片更亮、落得更快，像离镜头更近。
  */
   public static void drawSnow(float width, float height, float time, float opacity) {
      if (opacity <= 0.01F) {
         return;
      }
      int count = Math.min(MAX_FLAKES, Math.max(30, (int)(width * height / 7000.0F)));
      float span = height + 24.0F;
      for (int i = 0; i < count; i++) {
         float a = hash(i * 3 + 1);
         float b = hash(i * 3 + 2);
         float c = hash(i * 3 + 3);
         float near = c * c;
         float size = 0.6F + 1.6F * near;
         float speed = 14.0F + 38.0F * near;
         float y = (b * span + time * speed) % span - 12.0F;
         float sway = (float)Math.sin(time * (0.4F + 0.7F * a) + i * 1.7F) * (6.0F + 10.0F * near);
         float x = ((a * width + time * (3.0F + 5.0F * near) + sway) % width + width) % width;
         int alpha = Math.max(1, (int)(255.0F * (0.28F + 0.5F * near) * Math.min(1.0F, opacity)));
         Draw2D.circle(x, y, size, (alpha << 24) | 0xFFFFFF);
      }
   }

  /**
  * 月亮顶上的圣诞帽：预渲染的抗锯齿贴图（texture/christmas/hat_*.png），按屏幕上的实际像素挑最接近的一档，
  * 避免大图缩得太小时线性采样产生锯齿。贴图框的位置以月亮半径为单位，与生成脚本输出的一致。
  */
   static void drawHat(float cx, float cy, float r) {
      if (r < 6.0F) {
         return;
      }
      float size = HAT_SIZE * r;
      float px = size * (float)Minecraft.getInstance().getWindow().getGuiScale();
      int tier = px > 300.0F ? 512 : px > 150.0F ? 256 : 128;
      Draw2D.texture(RenderUtil.texture(Client.id("texture/christmas/hat_" + tier + ".png")), cx + HAT_X * r, cy + HAT_Y * r, size, size, -1);
   }

  /** 小雪花图标（问候前面、通知等），size 为边长（GUI 像素）。 */
   public static void drawSnowflake(float x, float y, float size, float alpha) {
      int a = Math.max(1, Math.min(255, (int)(alpha * 255.0F)));
      Draw2D.texture(RenderUtil.texture(Client.id("texture/christmas/snowflake_64.png")), x, y, size, size, (a << 24) | 0xFFFFFF);
   }

  /** 进入世界时发一次节日问候（每次启动游戏只发一次）。由 Client 注册到事件总线。 */
   public static final class Greeter {
      private boolean sent;

      @EventTarget
      public void onWorld(WorldEvent event) {
         if (this.sent || event.oldWorld() != null || event.newWorld() == null || !active()) {
            return;
         }
         this.sent = true;
         String text = greeting();
         NotificationManager.post(NotificationType.INFO, "Merry Christmas", text, 6.0F);
  // 换世界的那一刻聊天栏可能还没准备好，推迟到下一帧
         Minecraft.getInstance().execute(() -> DebugUtil.sendMessage("§c❄ §f" + text + " §a❄", true));
      }
   }

   private static float hash(int n) {
      int h = n * 0x9E3779B1;
      h ^= h >>> 15;
      h *= 0x85EBCA77;
      h ^= h >>> 13;
      return (h & 0xFFFFFF) / (float)0x1000000;
   }
}
