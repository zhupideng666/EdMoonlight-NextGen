package wtf.moonlight.script;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.protocol.Packet;
import org.mozilla.javascript.Scriptable;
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
   static int key(Object v) {
      if (v instanceof Number n) {
         return Legacy18.toGlfw(n.intValue());
      }

      if (Js.str(v).equalsIgnoreCase("NONE")) {
         return 0;
      }

      int k = Keyboard.getKeyIndex(Js.str(v).toUpperCase(Locale.ROOT));
      if (k <= 0) {
         throw Js.error("unknown key '" + Js.str(v) + "'");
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
         default -> throw Js.error("unknown binding '" + name + "' (forward/back/left/right/jump/sneak/sprint/attack/use/drop/inventory/pick/tab)");
      };
   }

   static Scriptable input() {
      Scriptable t = Js.obj();
      Js.def(t, "keyDown", a -> Keyboard.isKeyDown(key(a.arg1())));
      // mouseDown(0 左 / 1 右 / 2 中)
      Js.def(t, "mouseDown", a -> Mouse.isButtonDown(a.i(1, 0)));
      // keyName(1.8 键码) / keyCode(名字) -> 1.8 键码（脚本里比较 key 事件的键码用）
      Js.def(t, "keyName", a -> Keyboard.getKeyName(Legacy18.toGlfw(a.i(1, 0))));
      Js.def(t, "keyCode", a -> Legacy18.toLwjgl(key(a.arg1())));
      // binding("jump") -> 是否按下；setBinding("jump", true) 模拟按住
      Js.def(t, "binding", a -> binding(a.str(1)).isDown());
      Js.defProc(t, "setBinding", a -> binding(a.str(1)).setDown(a.b(2, true)));
      // bindingKey(name) -> 1.8 键码；鼠标键和 1.8 一样是 按钮 - 100
      Js.def(t, "bindingKey", a -> {
         KeyMapping k = binding(a.str(1));
         return k.key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE ? k.key.getValue() - 100 : Legacy18.toLwjgl(Keys.code(k));
      });
      Js.def(t, "chatOpen", a -> mc.gui.screen() instanceof ChatScreen);
      Js.def(t, "inGui", a -> mc.gui.screen() != null);
      return t;
   }

   /** 1.8 包名（"C04PacketPlayerPosition"、"S12PacketEntityVelocity"），没有 1.8 对应的用 26.2 类名。 */
   static String packetName(Object p) {
      return PacketNames.name(p);
   }

   static Class<?> packetClass(String name) {
      return PacketNames.forName(name);
   }

   /** 包名匹配：完整名字（"C03PacketPlayer"）或前缀（"C03"、"S12"）；C03 也匹配 C04/C05/C06；26.2 类名也可以。 */
   static boolean matches(Object p, String q) {
      return PacketNames.matches(p, q);
   }

   static Scriptable packet() {
      Scriptable t = Js.obj();
      Js.def(t, "name", a -> packetName(a.java(1, Packet.class, "packet")));
      Js.def(t, "raw", a -> a.java(1, Packet.class, "packet"));
      // is(packet, "C03" | "S12PacketEntityVelocity" | ...)：可以给多个名字
      Js.def(t, "is", a -> {
         Object p = a.java(1, Packet.class, "packet");
         for (int i = 2; i <= a.n(); i++) {
            if (matches(p, a.str(i))) {
               return true;
            }
         }

         return false;
      });
      Js.def(t, "outgoing", a -> PacketNames.outgoing(a.java(1, Packet.class, "packet")));
      // get / set：按字段名读写（包括 private 字段），例：packet.get(p, "motionY")
      Js.def(t, "get", a -> ScriptJavaLib.getField(a.java(1), a.str(2)));
      Js.defProc(t, "set", a -> ScriptJavaLib.setField(a.java(1), a.str(2), a.arg(3)));
      Js.def(t, "fields", a -> ScriptJavaLib.fieldTable(a.java(1)));
      // class("C08PacketPlayerBlockPlacement") -> 类，可以 .new(...) 构造
      Js.def(t, "class", a -> packetClass(a.str(1)));
      return t;
   }
}
