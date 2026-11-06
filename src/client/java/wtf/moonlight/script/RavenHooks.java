package wtf.moonlight.script;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.script.raven.Raven;

/**
 * 原版代码里调用的 Raven 事件入口（没有 Raven 风格脚本时立刻返回）：
 * 鼠标（26.2 MouseHandler）、实体进入世界（ClientLevel.addEntity）、主线程聊天（ClientPacketListener 的聊天处理）、
 * 反作弊标记（HackerDetector 的 Check.flag）。
 */
public final class RavenHooks {
   private RavenHooks() {
   }

   /** onMouse(button, state)：返回 false = 取消这次点击。滚轮向上记为 state = true。 */
   public static boolean mouse(int button, boolean state, int wheel) {
      if (button == -1 && wheel == 0 || !RavenRuntime.any("onMouse")) {
         return true;
      }

      boolean st = wheel > 0 || state;
      return RavenRuntime.fire("onMouse", () -> LuaValue.varargsOf(LuaValue.valueOf(button), LuaValue.valueOf(st)));
   }

   public static void entityJoined(Entity entity) {
      if (entity == net.minecraft.client.Minecraft.getInstance().player) {
         Raven.Access.resetCache(false);
      }

      if (RavenRuntime.any("onWorldJoin")) {
         RavenRuntime.fire("onWorldJoin", () -> RavenRuntime.wrap(entity));
      }
   }

   /** onChat(formattedMessage)：返回 false = 不显示。overlay（1.8 type 2，快捷栏上方的消息）不算聊天。 */
   public static boolean chat(Component message, boolean overlay) {
      if (overlay || message == null || !RavenRuntime.any("onChat")) {
         return true;
      }

      String text = Legacy18.formatted(message);
      return RavenRuntime.fire("onChat", () -> LuaValue.valueOf(text));
   }

   /** 移动输入算完之后（MovementInputFromOptions.updatePlayerMoveState 结尾）。 */
   public static void postPlayerInput() {
      if (RavenRuntime.any("onPostPlayerInput")) {
         RavenRuntime.fire0("onPostPlayerInput");
      }
   }

   public static void antiCheatFlag(String check, Player player) {
      if (RavenRuntime.any("onAntiCheatFlag")) {
         RavenRuntime.fire("onAntiCheatFlag", () -> LuaValue.varargsOf(LuaValue.valueOf(check), RavenRuntime.wrap(player)));
      }
   }
}
