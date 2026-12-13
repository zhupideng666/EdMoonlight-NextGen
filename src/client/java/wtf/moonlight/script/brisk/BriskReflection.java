package wtf.moonlight.script.brisk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.PlayerTabOverlay;

/** Brisk API 用到的私有字段 / 方法（26.2 官方名，第一次用时解析）。 */
final class BriskReflection {
   static boolean failed;

   static final class Ref {
      private final Class<?> owner;
      private final String name;
      private Field field;

      Ref(Class<?> owner, String name) {
         this.owner = owner;
         this.name = name;
      }

      Field get() {
         if (this.field == null) {
            try {
               this.field = this.owner.getDeclaredField(this.name);
               this.field.setAccessible(true);
            } catch (Exception e) {
               failed = true;
               throw new IllegalStateException("no field " + this.owner.getSimpleName() + "." + this.name);
            }
         }

         return this.field;
      }
   }

   static final class MRef {
      private final Class<?> owner;
      private final String name;
      private final Class<?>[] params;
      private Method method;

      MRef(Class<?> owner, String name, Class<?>... params) {
         this.owner = owner;
         this.name = name;
         this.params = params;
      }

      Method get() {
         if (this.method == null) {
            try {
               this.method = this.owner.getDeclaredMethod(this.name, this.params);
               this.method.setAccessible(true);
            } catch (Exception e) {
               failed = true;
               throw new IllegalStateException("no method " + this.owner.getSimpleName() + "." + this.name);
            }
         }

         return this.method;
      }
   }

  // 26.2 官方名（1.8 MCP 名在注释里）。C0D windowId / C13 速度 / setupCameraTransform 不用反射了：
  // ServerboundContainerClosePacket.getContainerId() 是公有的；26.2 的能力包只有 isFlying；投影用 Projection。
  /** GuiIngame.displayedTitle / displayedSubTitle / titlesTimer（26.2 是 Component）。 */
   static final Ref TITLE = new Ref(Hud.class, "title");
   static final Ref SUBTITLE = new Ref(Hud.class, "subtitle");
   static final Ref TITLE_TIMER = new Ref(Hud.class, "titleTime");
  /** GuiIngame.recordPlaying / recordPlayingUpFor（动作栏消息）。 */
   static final Ref RECORD = new Ref(Hud.class, "overlayMessageString");
   static final Ref RECORD_TIMER = new Ref(Hud.class, "overlayMessageTime");
  /** GuiPlayerTabOverlay.header / footer。 */
   static final Ref HEADER = new Ref(PlayerTabOverlay.class, "header");
   static final Ref FOOTER = new Ref(PlayerTabOverlay.class, "footer");

   private BriskReflection() {
   }
}
