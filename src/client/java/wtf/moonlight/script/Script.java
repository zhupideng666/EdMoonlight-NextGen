package wtf.moonlight.script;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.Minecraft;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.CoroutineLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.jse.JseBaseLib;
import org.luaj.vm2.lib.jse.JseIoLib;
import org.luaj.vm2.lib.jse.JseMathLib;
import org.luaj.vm2.lib.jse.JseOsLib;
import org.luaj.vm2.lib.jse.LuajavaLib;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.module.Module;

/**
 * 一个已加载的 Lua 脚本：独立的 Globals、看门狗、注册的模块 / HUD / 命令 / 定时器 / 存储。
 * 所有 Java→Lua 调用走 {@link #invoke}：加锁（网络线程只等 50ms）、限时、出错只报告不抛出。
 */
public final class Script {
   static final long LOAD_BUDGET = 10_000L;
   static final long FRAME_BUDGET = 2_000L;
   static final long CALL_BUDGET = 5_000L;
   final ScriptManager manager;
   final File file;
   final String name;
   final File dir;
   Globals globals;
   ScriptWatchdog watchdog;
   final ReentrantLock lock = new ReentrantLock();
   final ScriptListeners listeners = new ScriptListeners();
   final List<ScriptModule> modules = new ArrayList<>();
   /** Raven B4 风格脚本的模块（名字 = 脚本名）；不是 Raven 风格时为 null。 */
   ScriptModule ravenModule;
   /** client.async 等的线程（值 = 所属脚本），拿锁时可以一直等。 */
   static final ThreadLocal<Script> ASYNC = new ThreadLocal<>();
   final List<ScriptHud> huds = new ArrayList<>();
   final List<Command> commands = new ArrayList<>();
   /** animations.block / scaffold.counter 注册的模式：{ScriptModes.Slot, ScriptModes.Entry}。 */
   final List<Object[]> modes = new ArrayList<>();
   final ScriptScheduler scheduler = new ScriptScheduler(this);
   ScriptStorage storage;
   long lastModified;
   boolean loaded;
   volatile boolean suspended;
   String loadError;
   String info = "";
   String author = "";
   String version = "";
   private int depth;
   private int errorCount;
   private long errorWindow;
   private long lastChatError;
   private long lastLogError;
   private String lastErrorText;

   Script(ScriptManager manager, File file) {
      this.manager = manager;
      this.file = file;
      String n = file.getName();
      if (n.equalsIgnoreCase("main.lua") && file.getParentFile() != null) {
         n = file.getParentFile().getName();
      } else if (n.toLowerCase().endsWith(".lua")) {
         n = n.substring(0, n.length() - 4);
      }

      this.name = n;
      this.dir = file.getParentFile();
   }

   /** 控制台 / eval 用的临时脚本（不对应文件）。 */
   Script(ScriptManager manager, String name, File dir) {
      this.manager = manager;
      this.file = null;
      this.name = name;
      this.dir = dir;
   }

   public String getName() {
      return this.name;
   }

   public boolean isLoaded() {
      return this.loaded;
   }

   public boolean isSuspended() {
      return this.suspended;
   }

   public String getLoadError() {
      return this.loadError;
   }

   public List<ScriptModule> getModules() {
      return this.modules;
   }

   public List<ScriptHud> getHuds() {
      return this.huds;
   }

   // ---------------------------------------------------------------- 加载 / 卸载

   Globals createGlobals() {
      Globals g = new Globals();
      g.load(new JseBaseLib());
      g.load(new PackageLib());
      g.load(new Bit32Lib());
      g.load(new TableLib());
      g.load(new StringLib());
      g.load(new CoroutineLib());
      g.load(new JseMathLib());
      g.load(new JseIoLib());
      g.load(new JseOsLib());
      g.load(new LuajavaLib());
      LoadState.install(g);
      LuaC.install(g);
      this.watchdog = new ScriptWatchdog();
      g.load(this.watchdog);
      // 没有控制台：读 stdin 立刻得到 EOF，不会卡死游戏；print 走聊天栏（见 ScriptApi）
      g.STDIN = new ByteArrayInputStream(new byte[0]);
      g.STDOUT = new PrintStream(new ScriptLog.Stream(this), true, java.nio.charset.StandardCharsets.UTF_8);
      g.STDERR = g.STDOUT;
      g.finder = filename -> {
         File f = new File(filename);
         if (!f.isAbsolute() && this.dir != null) {
            f = new File(this.dir, filename);
         }

         try {
            if (f.isFile()) {
               return Files.newInputStream(f.toPath());
            }
         } catch (Exception ignored) {
         }

         return null;
      };
      this.globals = g;
      ScriptApi.install(this, g);
      return g;
   }

   /** 编译并执行脚本文件。失败时清掉已注册的东西并记下错误。 */
   boolean load() {
      this.lastModified = this.file.lastModified();
      this.loadError = null;
      this.suspended = false;
      // 整个加载过程持锁：网络线程上的事件分发看不到半初始化的 Globals
      this.lock.lock();
      try {
         byte[] src = Files.readAllBytes(this.file.toPath());
         if (src.length >= 3 && (src[0] & 0xFF) == 0xEF && (src[1] & 0xFF) == 0xBB && (src[2] & 0xFF) == 0xBF) {
            src = java.util.Arrays.copyOfRange(src, 3, src.length);
         }

         Globals g = this.createGlobals();
         LuaValue chunk;
         try (InputStream in = new ByteArrayInputStream(src)) {
            chunk = g.load(in, this.file.getName(), "t", g);
         }

         this.depth++;
         this.watchdog.arm(LOAD_BUDGET);
         Script prev = RavenSupport.CURRENT.get();
         RavenSupport.CURRENT.set(this);
         try {
            chunk.call();
            RavenRuntime.afterChunk(this);
         } finally {
            RavenSupport.CURRENT.set(prev);
            this.watchdog.disarm();
            this.depth--;
         }

         this.loaded = true;
         return true;
      } catch (ScriptWatchdog.Timeout t) {
         return this.fail("timed out while loading (infinite loop at top level?)");
      } catch (LuaError e) {
         return this.fail(e.getMessage());
      } catch (StackOverflowError e) {
         return this.fail("stack overflow while loading");
      } catch (Throwable t) {
         Client.LOGGER.error("[Script] {} failed to load", this.name, t);
         return this.fail(t.toString());
      } finally {
         this.lock.unlock();
      }
   }

   /** 控制台脚本：只建 Globals，不读文件。 */
   void initConsole() {
      this.lock.lock();
      try {
         this.createGlobals();
         this.loaded = true;
      } finally {
         this.lock.unlock();
      }
   }

   /** 控制台：执行一段代码（先试着当表达式求值），返回结果的字符串。 */
   String eval(String code) {
      this.lock.lock();
      try {
         LuaValue chunk;
         try {
            chunk = this.globals.load("return " + code, "console");
         } catch (LuaError e) {
            chunk = this.globals.load(code, "console");
         }

         Varargs r = this.invoke("console", chunk, LuaValue.NONE, CALL_BUDGET);
         if (r == null) {
            return null;
         }

         StringBuilder sb = new StringBuilder();
         LuaValue tostring = this.globals.get("dump").isfunction() ? this.globals.get("dump") : this.globals.get("tostring");
         for (int i = 1; i <= r.narg(); i++) {
            if (i > 1) {
               sb.append(", ");
            }

            sb.append(tostring.call(r.arg(i)).tojstring());
         }

         return sb.toString();
      } finally {
         this.lock.unlock();
      }
   }

   private boolean fail(String error) {
      this.loadError = error;
      this.loaded = false;
      this.cleanup();
      return false;
   }

   /** 卸载：先给脚本发 unload，关掉它的模块，再撤销注册。 */
   void unload() {
      this.lock.lock();
      boolean quiet = Module.quietToggle;
      try {
         if (this.loaded && !this.suspended) {
            this.fire("unload", LuaValue.NONE);
         }

         Module.quietToggle = true;
         for (ScriptModule m : this.modules) {
            if (m.isEnabled()) {
               m.setEnabled(false);
            }
         }

         this.loaded = false;
         this.cleanup();
      } finally {
         Module.quietToggle = quiet;
         this.lock.unlock();
      }
   }

   private void cleanup() {
      if (this.watchdog != null) {
         // client.async 里还在跑的循环下一条指令就停
         this.watchdog.killed = true;
      }

      this.ravenModule = null;
      for (ScriptModule m : this.modules) {
         Client.INSTANCE.getModuleManager().removeModule(m);
      }

      if (Client.INSTANCE.getCommandManager() != null) {
         Client.INSTANCE.getCommandManager().cmd.removeAll(this.commands);
      }

      this.modules.clear();
      this.huds.clear();
      this.commands.clear();
      this.listeners.clear();
      this.scheduler.clear();
      if (this.storage != null) {
         this.storage.save();
      }

      ScriptVanillaHud.release(this);
      ScriptModes.release(this);
      ScriptDraw.release(this);
   }

   // ---------------------------------------------------------------- 调用

   boolean active() {
      return this.loaded && !this.suspended;
   }

   /** 加锁。主线程一直等；其他线程（网络）最多等 50ms，拿不到就跳过这次调用，避免和主线程互相等死。 */
   boolean acquire() {
      if (this.lock.isHeldByCurrentThread() || Minecraft.getMinecraft().isCallingFromMinecraftThread() || ASYNC.get() == this) {
         this.lock.lock();
         return true;
      }

      try {
         return this.lock.tryLock(50L, TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
         Thread.currentThread().interrupt();
         return false;
      }
   }

   /**
    * 调用一个 Lua 函数。返回结果，出错 / 超时 / 已挂起时返回 null（错误已报告）。
    * 嵌套调用（脚本 → Java → 脚本）共用最外层的时间预算。
    */
   Varargs invoke(String where, LuaValue fn, Varargs args, long budgetMs) {
      if (fn == null || !fn.isfunction() || this.suspended || this.globals == null) {
         return null;
      }

      if (!this.acquire()) {
         return null;
      }

      boolean outer = this.depth++ == 0;
      if (outer) {
         this.watchdog.arm(budgetMs);
      }

      ScriptWatchdog dog = this.watchdog;
      Script prev = RavenSupport.CURRENT.get();
      RavenSupport.CURRENT.set(this);
      try {
         if (dog.killed) {
            return null;
         }

         return fn.invoke(args);
      } catch (ScriptWatchdog.Timeout t) {
         if (dog.killed) {
            return null;
         }

         if (outer) {
            this.suspend(where + ": took more than " + budgetMs + " ms (infinite loop?)");
         } else {
            throw t;
         }

         return null;
      } catch (LuaError e) {
         this.report(where, e.getMessage());
         return null;
      } catch (StackOverflowError e) {
         this.report(where, "stack overflow");
         return null;
      } catch (Throwable t) {
         this.report(where, t.toString());
         Client.LOGGER.warn("[Script] {} {} threw", this.name, where, t);
         return null;
      } finally {
         RavenSupport.CURRENT.set(prev);
         if (--this.depth == 0) {
            dog.disarm();
         }

         this.lock.unlock();
      }
   }

   /**
    * 阻塞操作（client.sleep、HTTP）：完全放开锁和看门狗，做完再拿回来并重新计时。
    * 别的线程（主线程的渲染 / tick）在这期间可以正常调用脚本。
    */
   <T> T blocking(java.util.concurrent.Callable<T> task) throws Exception {
      if (!this.lock.isHeldByCurrentThread()) {
         return task.call();
      }

      int holds = this.lock.getHoldCount();
      int savedDepth = this.depth;
      ScriptWatchdog dog = this.watchdog;
      this.depth = 0;
      dog.disarm();
      for (int i = 0; i < holds; i++) {
         this.lock.unlock();
      }

      try {
         return task.call();
      } finally {
         for (int i = 0; i < holds; i++) {
            this.lock.lock();
         }

         this.depth = savedDepth;
         if (dog.killed) {
            throw new ScriptWatchdog.Timeout("script unloaded");
         }

         dog.arm(CALL_BUDGET);
      }
   }

   Varargs invoke(String where, LuaValue fn, Varargs args) {
      return this.invoke(where, fn, args, CALL_BUDGET);
   }

   /** 脚本级事件：script.on 注册的函数 + 全局 onXxx 函数。返回 false 表示有处理函数返回了 false（取消）。 */
   boolean fire(String event, Varargs args) {
      boolean keep = true;
      List<LuaValue> list = this.listeners.get(event);
      if (list != null) {
         for (LuaValue fn : list) {
            Varargs r = this.invoke(event, fn, args, FRAME_BUDGET);
            keep &= r == null || r.arg1() != LuaValue.FALSE;
         }
      }

      return keep;
   }

   /** 模块事件：m:on 注册的函数 + 句柄上的 onXxx（以 m 为 self 调用）。 */
   boolean fireModule(ScriptModule m, String event, Varargs args) {
      if (this.suspended || this.globals == null) {
         return true;
      }

      boolean keep = true;
      List<LuaValue> list = m.listeners.get(event);
      if (list != null) {
         for (LuaValue fn : list) {
            Varargs r = this.invoke(m.getName() + " " + event, fn, args, FRAME_BUDGET);
            keep &= r == null || r.arg1() != LuaValue.FALSE;
         }
      }

      LuaValue h = m.handle.rawget(ScriptListeners.handlerName(event));
      if (h.isfunction()) {
         Varargs r = this.invoke(m.getName() + " " + event, h, LuaValue.varargsOf(m.handle, args), FRAME_BUDGET);
         keep &= r == null || r.arg1() != LuaValue.FALSE;
      }

      return keep;
   }

   /** 这个脚本（全局或开着的模块）有没有人监听 event。只读，不加锁。 */
   boolean listens(String event) {
      if (!this.active()) {
         return false;
      }

      if (this.listeners.has(event)) {
         return true;
      }

      try {
         for (ScriptModule m : this.modules) {
            if (m.isEnabled() && (m.listeners.has(event) || m.handle.rawget(ScriptListeners.handlerName(event)).isfunction())) {
               return true;
            }
         }
      } catch (RuntimeException ignored) {
         // 表正被主线程修改（网络线程上读）：当作有监听，进去后加锁再看
         return true;
      }

      return false;
   }

   /** 分发一个事件给脚本和它开着的模块；返回 false 表示要取消。 */
   boolean dispatch(String event, Varargs args) {
      if (!this.acquire()) {
         return true;
      }

      try {
         if (!this.active()) {
            return true;
         }

         boolean keep = this.fire(event, args);
         for (ScriptModule m : this.modules) {
            if (m.isEnabled() && !this.suspended) {
               keep &= this.fireModule(m, event, args);
            }
         }

         return keep;
      } finally {
         this.lock.unlock();
      }
   }

   // ---------------------------------------------------------------- 错误

   /** 超时：挂起脚本（不再收事件、模块关掉），等用户改完重载。 */
   void suspend(String reason) {
      if (this.suspended) {
         return;
      }

      this.suspended = true;
      this.loadError = reason;
      Client.LOGGER.warn("[Script] {} suspended: {}", this.name, reason);
      Runnable off = () -> {
         boolean quiet = Module.quietToggle;
         Module.quietToggle = true;
         try {
            for (ScriptModule m : this.modules) {
               if (m.isEnabled()) {
                  m.setEnabled(false);
               }
            }
         } finally {
            Module.quietToggle = quiet;
         }

         ScriptLog.chat("§c" + this.name + " stopped: §7" + reason + " §8(.script reload " + this.name + ")");
      };
      if (Minecraft.getMinecraft().isCallingFromMinecraftThread()) {
         off.run();
      } else {
         Minecraft.getMinecraft().addScheduledTask(off);
      }
   }

   /** 运行时错误：日志 / 聊天栏限频；5 秒内超过 100 次就挂起（多半是每帧都在报错）。 */
   synchronized void report(String where, String message) {
      long now = System.currentTimeMillis();
      String text = message == null ? "error" : message;
      if (now - this.errorWindow > 5000L) {
         this.errorWindow = now;
         this.errorCount = 0;
      }

      this.errorCount++;
      boolean repeat = text.equals(this.lastErrorText);
      this.lastErrorText = text;
      if (!repeat || now - this.lastLogError > 5000L) {
         this.lastLogError = now;
         Client.LOGGER.warn("[Script] {} ({}): {}", this.name, where, text);
      }

      if (!repeat || now - this.lastChatError > 3000L) {
         this.lastChatError = now;
         String first = text.split("\n", 2)[0];
         ScriptLog.chat("§c" + this.name + " §7(" + where + ")§c: §f" + first);
      }

      if (this.errorCount > 100) {
         this.suspend("too many errors (" + where + "): " + text.split("\n", 2)[0]);
      }
   }
}
