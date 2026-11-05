package wtf.moonlight.script.raven;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.network.play.client.C0DPacketCloseWindow;
import net.minecraft.network.play.client.C13PacketPlayerAbilities;

/** Raven API 用到的私有字段 / 方法（客户端是 MCP 名，第一次用时解析）。 */
final class RavenReflection {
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

   static final Ref WINDOW_ID = new Ref(C0DPacketCloseWindow.class, "windowId");
   static final Ref FLY_SPEED = new Ref(C13PacketPlayerAbilities.class, "flySpeed");
   static final Ref WALK_SPEED = new Ref(C13PacketPlayerAbilities.class, "walkSpeed");
   static final Ref TITLE = new Ref(GuiIngame.class, "displayedTitle");
   static final Ref SUBTITLE = new Ref(GuiIngame.class, "displayedSubTitle");
   static final Ref TITLE_TIMER = new Ref(GuiIngame.class, "titlesTimer");
   static final Ref RECORD = new Ref(GuiIngame.class, "recordPlaying");
   static final Ref RECORD_TIMER = new Ref(GuiIngame.class, "recordPlayingUpFor");
   static final Ref HEADER = new Ref(GuiPlayerTabOverlay.class, "header");
   static final Ref FOOTER = new Ref(GuiPlayerTabOverlay.class, "footer");
   static final MRef SETUP_CAMERA_TRANSFORM = new MRef(EntityRenderer.class, "setupCameraTransform", float.class, int.class);

   private RavenReflection() {
   }
}
