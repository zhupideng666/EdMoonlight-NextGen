package wtf.moonlight.script;

import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.DebugLib;

/**
 * 死循环保护：替换标准 debug 库，每 4096 条字节码检查一次本次调用的截止时间，超时抛 {@link Timeout}。
 * Timeout 是 Error，脚本里的 pcall 只捕获 Exception，所以 pcall 包着死循环也拦得住。
 */
final class ScriptWatchdog extends DebugLib {
   /** 本次 Java→Lua 调用的截止时间（nanoTime）；0 = 不限时。 */
   volatile long deadline;
   /** 脚本已卸载：在其他线程上还没结束的代码（client.async）下一次检查时停掉。 */
   volatile boolean killed;
   private int counter;

   static final class Timeout extends Error {
      Timeout(String message) {
         super(message, null, false, false);
      }
   }

   void arm(long millis) {
      this.deadline = System.nanoTime() + millis * 1_000_000L;
   }

   void disarm() {
      this.deadline = 0L;
   }

   @Override
   public void onInstruction(int pc, Varargs v, int top) {
      if ((++this.counter & 4095) == 0) {
         if (this.killed) {
            throw new Timeout("script unloaded");
         }

         long d = this.deadline;
         if (d != 0L && System.nanoTime() - d > 0L) {
            throw new Timeout("script took too long (infinite loop?)");
         }
      }

      super.onInstruction(pc, v, top);
   }
}
