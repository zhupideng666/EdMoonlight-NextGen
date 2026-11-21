package wtf.moonlight.script;

/**
 * 死循环保护：Rhino 每执行 10000 条指令回调一次 {@link Js.Factory#observeInstructionCount}，这里检查本次调用的截止时间，超时抛 {@link Timeout}。
 * Timeout 是 Error，脚本里的 try/catch 拦不住（Rhino 只把 JS 错误和 Java 异常交给 catch）。
 */
final class ScriptWatchdog {
   /** 本次 Java→JS 调用的截止时间（nanoTime）；0 = 不限时。 */
   volatile long deadline;
   /** 脚本已卸载：在其他线程上还没结束的代码（client.async）下一次检查时停掉。 */
   volatile boolean killed;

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

   void check() {
      if (this.killed) {
         throw new Timeout("script unloaded");
      }

      long d = this.deadline;
      if (d != 0L && System.nanoTime() - d > 0L) {
         throw new Timeout("script took too long (infinite loop?)");
      }
   }
}
