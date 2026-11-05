package wtf.moonlight.script;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.network.Packet;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.lwjglx.input.Keyboard;
import org.lwjglx.input.Mouse;

/** input.*（键盘 / 鼠标 / 原版按键绑定）和 packet.*（按名字识别、读写字段）。 */
final class ScriptInputLib {
   private static final Minecraft mc = Minecraft.getMinecraft();
   private static final String[] PACKET_PACKAGES = {
      "net.minecraft.network.play.client.", "net.minecraft.network.play.server.", "net.minecraft.network.login.client.",
      "net.minecraft.network.login.server.", "net.minecraft.network.status.client.", "net.minecraft.network.status.server.",
      "net.minecraft.network.handshake.client."
   };

   private ScriptInputLib() {
   }

   /** 键：数字（LWJGL 键码）或名字（"R"、"LSHIFT"、"SPACE"...）。 */
   static int key(LuaValue v) {
      if (v.type() == LuaValue.TNUMBER) {
         return v.toint();
      }

      int k = Keyboard.getKeyIndex(v.checkjstring().toUpperCase(Locale.ROOT));
      if (k == 0 && !v.tojstring().equalsIgnoreCase("NONE")) {
         throw new LuaError("unknown key '" + v.tojstring() + "'");
      }

      return k;
   }

   static KeyBinding binding(String name) {
      GameSettings s = mc.gameSettings;
      return switch (name.toLowerCase(Locale.ROOT)) {
         case "forward" -> s.keyBindForward;
         case "back" -> s.keyBindBack;
         case "left" -> s.keyBindLeft;
         case "right" -> s.keyBindRight;
         case "jump" -> s.keyBindJump;
         case "sneak" -> s.keyBindSneak;
         case "sprint" -> s.keyBindSprint;
         case "attack" -> s.keyBindAttack;
         case "use" -> s.keyBindUseItem;
         case "drop" -> s.keyBindDrop;
         case "inventory" -> s.keyBindInventory;
         case "pick" -> s.keyBindPickBlock;
         case "playerlist", "tab" -> s.keyBindPlayerList;
         default -> throw new LuaError("unknown binding '" + name + "' (forward/back/left/right/jump/sneak/sprint/attack/use/drop/inventory/pick/tab)");
      };
   }

   static LuaTable input() {
      LuaTable t = new LuaTable();
      t.set("keyDown", Lua.fn("keyDown", a -> LuaValue.valueOf(Keyboard.isKeyDown(key(a.arg1())))));
      // mouseDown(0 左 / 1 右 / 2 中)
      t.set("mouseDown", Lua.fn("mouseDown", a -> LuaValue.valueOf(Mouse.isButtonDown(Lua.i(a, 1, 0)))));
      t.set("keyName", Lua.fn("keyName", a -> LuaValue.valueOf(Keyboard.getKeyName(Lua.i(a, 1, 0)))));
      t.set("keyCode", Lua.fn("keyCode", a -> LuaValue.valueOf(key(a.arg1()))));
      // binding("jump") -> 是否按下；setBinding("jump", true) 模拟按住
      t.set("binding", Lua.fn("binding", a -> LuaValue.valueOf(binding(a.checkjstring(1)).isKeyDown())));
      t.set("setBinding", Lua.proc("setBinding", a -> binding(a.checkjstring(1)).setPressed(Lua.b(a, 2, true))));
      t.set("bindingKey", Lua.fn("bindingKey", a -> LuaValue.valueOf(binding(a.checkjstring(1)).getKeyCode())));
      t.set("chatOpen", Lua.fn("chatOpen", a -> LuaValue.valueOf(mc.currentScreen instanceof GuiChat)));
      t.set("inGui", Lua.fn("inGui", a -> LuaValue.valueOf(mc.currentScreen != null)));
      return t;
   }

   static String packetName(Object p) {
      String n = p.getClass().getSimpleName();
      // C03PacketPlayer$C04PacketPlayerPosition 的简单名就是 C04PacketPlayerPosition
      return n;
   }

   static Class<?> packetClass(String name) {
      if (name.contains(".")) {
         try {
            return Class.forName(name);
         } catch (ClassNotFoundException e) {
            throw new LuaError("no class " + name);
         }
      }

      for (String pkg : PACKET_PACKAGES) {
         try {
            return Class.forName(pkg + name);
         } catch (ClassNotFoundException ignored) {
         }
      }

      for (String outer : new String[]{"C03PacketPlayer", "S14PacketEntity"}) {
         for (String pkg : PACKET_PACKAGES) {
            try {
               return Class.forName(pkg + outer + "$" + name);
            } catch (ClassNotFoundException ignored) {
            }
         }
      }

      throw new LuaError("unknown packet '" + name + "'");
   }

   /** 包名匹配：完整简单名（"C03PacketPlayer"）或前缀（"C03"、"S12"）；C03 也匹配 C04/C05/C06（它们是 C03 的子类）。 */
   static boolean matches(Object p, String q) {
      for (Class<?> c = p.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
         String n = c.getSimpleName();
         if (n.equalsIgnoreCase(q) || n.length() > q.length() && n.regionMatches(true, 0, q, 0, q.length()) && !Character.isDigit(n.charAt(q.length()))) {
            return true;
         }
      }

      return false;
   }

   static LuaTable packet() {
      LuaTable t = new LuaTable();
      t.set("name", Lua.fn("name", a -> LuaValue.valueOf(packetName(Lua.userdata(a.arg1(), Packet.class, "packet")))));
      t.set("raw", Lua.fn("raw", a -> Lua.of(Lua.userdata(a.arg1(), Packet.class, "packet"))));
      // is(packet, "C03" | "S12PacketEntityVelocity" | ...)：可以给多个名字
      t.set("is", Lua.fn("is", a -> {
         Object p = Lua.userdata(a.arg1(), Packet.class, "packet");
         for (int i = 2; i <= a.narg(); i++) {
            if (matches(p, a.checkjstring(i))) {
               return LuaValue.TRUE;
            }
         }

         return LuaValue.FALSE;
      }));
      t.set("outgoing", Lua.fn("outgoing", a -> LuaValue.valueOf(packetName(Lua.userdata(a.arg1(), Packet.class, "packet")).startsWith("C"))));
      // get / set：按字段名读写（包括 private 字段），例：packet.get(p, "motionY")
      t.set("get", Lua.fn("get", a -> Lua.of(ScriptJavaLib.getField(Lua.java(a.arg1()), a.checkjstring(2)))));
      t.set("set", Lua.proc("set", a -> ScriptJavaLib.setField(Lua.java(a.arg1()), a.checkjstring(2), a.arg(3))));
      t.set("fields", Lua.fn("fields", a -> ScriptJavaLib.fieldTable(Lua.java(a.arg1()))));
      // class("C08PacketPlayerBlockPlacement") -> 类，可以 .new(...) 构造
      t.set("class", Lua.fn("class", a -> Lua.of(packetClass(a.checkjstring(1)))));
      return t;
   }
}
