package wtf.moonlight.script;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.protocol.Packet;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.input.Mouse;

/** input.*（键盘 / 鼠标 / 原版按键绑定）和 packet.*（按名字识别、读写字段）。 */
final class ScriptInputLib {
   private static final Minecraft mc = Minecraft.getInstance();
   private ScriptInputLib() {
   }

   /**
    * 键：数字（1.8 LWJGL 键码，和 1.8 脚本一样）或名字（"R"、"LSHIFT"、"SPACE"...）。返回客户端内部用的 GLFW 键码（0 = NONE）。
    */
   static int key(LuaValue v) {
      if (v.type() == LuaValue.TNUMBER) {
         return Legacy18.toGlfw(v.toint());
      }

      if (v.tojstring().equalsIgnoreCase("NONE")) {
         return 0;
      }

      int k = Keyboard.getKeyIndex(v.checkjstring().toUpperCase(Locale.ROOT));
      if (k <= 0) {
         throw new LuaError("unknown key '" + v.tojstring() + "'");
      }

      return k;
   }

   static KeyMapping binding(String name) {
      Options s = mc.options;
      return switch (name.toLowerCase(Locale.ROOT)) {
         case "forward" -> s.keyUp;
         case "back" -> s.keyDown;
         case "left" -> s.keyLeft;
         case "right" -> s.keyRight;
         case "jump" -> s.keyJump;
         case "sneak" -> s.keyShift;
         case "sprint" -> s.keySprint;
         case "attack" -> s.keyAttack;
         case "use" -> s.keyUse;
         case "drop" -> s.keyDrop;
         case "inventory" -> s.keyInventory;
         case "pick" -> s.keyPickItem;
         case "playerlist", "tab" -> s.keyPlayerList;
         default -> throw new LuaError("unknown binding '" + name + "' (forward/back/left/right/jump/sneak/sprint/attack/use/drop/inventory/pick/tab)");
      };
   }

   static LuaTable input() {
      LuaTable t = new LuaTable();
      t.set("keyDown", Lua.fn("keyDown", a -> LuaValue.valueOf(Keyboard.isKeyDown(key(a.arg1())))));
      // mouseDown(0 左 / 1 右 / 2 中)
      t.set("mouseDown", Lua.fn("mouseDown", a -> LuaValue.valueOf(Mouse.isButtonDown(Lua.i(a, 1, 0)))));
      // keyName(1.8 键码) / keyCode(名字) -> 1.8 键码（脚本里比较 key 事件的键码用）
      t.set("keyName", Lua.fn("keyName", a -> LuaValue.valueOf(Keyboard.getKeyName(Legacy18.toGlfw(Lua.i(a, 1, 0))))));
      t.set("keyCode", Lua.fn("keyCode", a -> LuaValue.valueOf(Legacy18.toLwjgl(key(a.arg1())))));
      // binding("jump") -> 是否按下；setBinding("jump", true) 模拟按住
      t.set("binding", Lua.fn("binding", a -> LuaValue.valueOf(binding(a.checkjstring(1)).isDown())));
      t.set("setBinding", Lua.proc("setBinding", a -> binding(a.checkjstring(1)).setDown(Lua.b(a, 2, true))));
      // bindingKey(name) -> 1.8 键码；鼠标键和 1.8 一样是 按钮 - 100
      t.set("bindingKey", Lua.fn("bindingKey", a -> {
         KeyMapping k = binding(a.checkjstring(1));
         return LuaValue.valueOf(k.key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE ? k.key.getValue() - 100 : Legacy18.toLwjgl(Keys.code(k)));
      }));
      t.set("chatOpen", Lua.fn("chatOpen", a -> LuaValue.valueOf(mc.gui.screen() instanceof ChatScreen)));
      t.set("inGui", Lua.fn("inGui", a -> LuaValue.valueOf(mc.gui.screen() != null)));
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
