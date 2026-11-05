package wtf.moonlight.script;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import wtf.moonlight.Client;

/** 脚本输出：聊天栏（带 [Lua] 前缀，限频）+ 日志。 */
final class ScriptLog {
   static final String PREFIX = "§d[Lua] §r";
   private static long window;
   private static int count;

   private ScriptLog() {
   }

   /** 在聊天栏显示一行（任意线程都可以调用，最终在主线程上加到聊天栏）。 */
   static void chat(String text) {
      Minecraft mc = Minecraft.getMinecraft();
      Runnable r = () -> {
         if (mc.thePlayer != null && mc.ingameGUI != null) {
            mc.ingameGUI.getChatGUI().printChatMessage(new ChatComponentText(PREFIX + text));
         } else {
            Client.LOGGER.info("[Lua] {}", text.replaceAll("§.", ""));
         }
      };
      if (mc.isCallingFromMinecraftThread()) {
         r.run();
      } else {
         mc.addScheduledTask(r);
      }
   }

   /** 脚本 print：每秒最多 40 行进聊天栏，其余只进日志（防止每帧 print 刷屏）。 */
   static synchronized void print(Script script, String text) {
      Client.LOGGER.info("[Lua:{}] {}", script.name, text);
      long now = System.currentTimeMillis();
      if (now - window > 1000L) {
         window = now;
         count = 0;
      }

      if (++count <= 40) {
         chat("§7" + script.name + ": §f" + text);
      } else if (count == 41) {
         chat("§7" + script.name + ": §8(print spam, see log)");
      }
   }

   /** 脚本的 io.write / STDOUT：按行转给 print。 */
   static final class Stream extends OutputStream {
      private final Script script;
      private final ByteArrayOutputStream line = new ByteArrayOutputStream();

      Stream(Script script) {
         this.script = script;
      }

      @Override
      public synchronized void write(int b) {
         if (b == '\n') {
            this.flushLine();
         } else if (b != '\r') {
            this.line.write(b);
         }
      }

      @Override
      public synchronized void flush() {
         if (this.line.size() > 0) {
            this.flushLine();
         }
      }

      private void flushLine() {
         String s = this.line.toString(StandardCharsets.UTF_8);
         this.line.reset();
         print(this.script, s);
      }
   }
}
