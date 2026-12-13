package wtf.moonlight.script;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import net.minecraft.client.Minecraft;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.ImporterTopLevel;
import org.mozilla.javascript.RhinoException;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.ScriptableObject;
import org.mozilla.javascript.WrappedException;
import wtf.moonlight.Client;
import wtf.moonlight.command.Command;
import wtf.moonlight.module.Module;

/**
 * 一个已加载的 JavaScript 脚本：独立的全局作用域、看门狗、注册的模块 / HUD / 命令 / 定时器 / 存储。
 * 所有 Java→JS 调用走 {@link #invoke}：加锁（网络线程只等 50ms）、限时、出错只报告不抛出。
 */
public final class Script {
   static final long LOAD_BUDGET = 10_000L;
   static final long FRAME_BUDGET = 2_000L;
   static final long CALL_BUDGET = 5_000L;
   final ScriptManager manager;
   final File file;
   final String name;
   final File dir;
  /** 脚本的全局作用域（ImporterTopLevel：Packages / java / importClass 都能用）。 */
   ScriptableObject scope;
  /** invoke 出错 / 超时 / 已挂起时的返回值（和 JS 的 undefined、null 区分开）。 */
   static final Object FAILED = new Object();
   private static final String OWNER_KEY = "edmoonlight.script";
   ScriptWatchdog watchdog;
   final ReentrantLock lock = new ReentrantLock();
   final ScriptListeners listeners = new ScriptListeners();
   final List<ScriptModule> modules = new ArrayList<>();
  /** Brisk B4 风格脚本的模块（名字 = 脚本名）；不是 Brisk 风格时为 null。 */
   ScriptModule briskModule;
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
      if (n.equalsIgnoreCase("main.js") && file.getParentFile() != null) {
         n = file.getParentFile().getName();
      } else if (n.toLowerCase().endsWith(".js")) {
         n = n.substring(0, n.length() - 3);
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

  /** 最近一次运行时错误（没有时 null）。 */
   public String getLastError() {
      return this.lastErrorText;
   }

   public List<ScriptHud> getHuds() {
      return this.huds;
   }

  // ---------------------------------------------------------------- 加载 / 卸载

  /** 作用域所属的脚本（Rhino 从外面回调 JS 函数时用，见 {@link Js.Factory#doTopCall}）。 */
   static Script owner(Scriptable scope) {
      if (scope == null) {
         return null;
      }

      Scriptable top = ScriptableObject.getTopLevelScope(scope);
      return top instanceof ScriptableObject so && so.getAssociatedValue(OWNER_KEY) instanceof Script s ? s : null;
   }

   ScriptableObject createScope(Context cx) {
      ImporterTopLevel top = new ImporterTopLevel(cx);
      top.associateValue(OWNER_KEY, this);
      this.watchdog = new ScriptWatchdog();
      this.scope = top;
      ScriptPrelude.polyfill(cx, top);
      ScriptApi.install(this, top);
      ScriptPrelude.run(cx, top);
      return top;
   }

  /**
  * 源码预处理：Rhino 1.9 还不支持 for (const x of ...)，换成 let（语义一样，循环体里本来也不能给它赋值）。
  * 去掉 UTF-8 BOM 和 #! 行。
  */
   static String preprocess(String src) {
      if (!src.isEmpty() && src.charAt(0) == 0xFEFF) {
         src = src.substring(1);
      }

      if (src.startsWith("#!")) {
         src = "//" + src.substring(2);
      }

      return CONST_FOR.matcher(src).replaceAll("$1let ");
   }

   private static final java.util.regex.Pattern CONST_FOR = java.util.regex.Pattern.compile("(\\bfor\\s*\\(\\s*)const\\s+");

  /** 编译并执行脚本文件。失败时清掉已注册的东西并记下错误。 */
   boolean load() {
      this.lastModified = this.file.lastModified();
      this.loadError = null;
      this.suspended = false;
  // 整个加载过程持锁：网络线程上的事件分发看不到半初始化的作用域
      this.lock.lock();
      Context cx = Js.enter();
      Script prev = BriskSupport.CURRENT.get();
      try {
         String src = preprocess(new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8));
         BriskSupport.CURRENT.set(this);
         ScriptableObject top = this.createScope(cx);
         this.depth++;
         this.watchdog.arm(LOAD_BUDGET);
         try {
            cx.evaluateString(top, src, this.file.getName(), 1, null);
            BriskRuntime.afterChunk(this);
         } finally {
            this.watchdog.disarm();
            this.depth--;
         }

         this.loaded = true;
         return true;
      } catch (ScriptWatchdog.Timeout t) {
         return this.fail("timed out while loading (infinite loop at top level?)");
      } catch (RhinoException e) {
         return this.fail(message(e));
      } catch (StackOverflowError e) {
         return this.fail("stack overflow while loading");
      } catch (Throwable t) {
         Client.LOGGER.error("[Script] {} failed to load", this.name, t);
         return this.fail(t.toString());
      } finally {
         BriskSupport.CURRENT.set(prev);
         Context.exit();
         this.lock.unlock();
      }
   }

  /** Rhino 错误的可读文本：消息（带 文件#行号）+ 脚本调用栈。 */
   static String message(RhinoException e) {
      Throwable cause = e instanceof WrappedException w ? w.getWrappedException() : null;
      String msg = cause != null ? cause.toString() + " (" + e.sourceName() + "#" + e.lineNumber() + ")" : e.getMessage();
      String stack = e.getScriptStackTrace();
      if (stack != null && !stack.isBlank()) {
         msg = msg + "\n" + stack.strip();
      }

      return msg;
   }

  /** 控制台脚本：只建作用域，不读文件。 */
   void initConsole() {
      this.lock.lock();
      Context cx = Js.enter();
      Script prev = BriskSupport.CURRENT.get();
      try {
         BriskSupport.CURRENT.set(this);
         this.createScope(cx);
         this.loaded = true;
      } finally {
         BriskSupport.CURRENT.set(prev);
         Context.exit();
         this.lock.unlock();
      }
   }

  /** 控制台：执行一段代码，返回结果的字符串（dump 格式化）。 */
   String eval(String code) {
      String src = preprocess(code);
      Object r = this.guarded("console", () -> Js.with(cx -> cx.evaluateString(this.scope, src, "console", 1, null)));
      if (r == FAILED) {
         return null;
      }

      Object dump = Js.get(this.scope, "dump");
      Object text = dump instanceof Function ? this.invoke("console", dump, null, new Object[]{r}) : r;
      return text == FAILED ? Js.str(r) : Js.str(text);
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
            this.fire("unload");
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

      this.briskModule = null;
      for (ScriptModule m : this.modules) {
         Client.INSTANCE.getModuleManager().removeModule(m);
      }

      if (Client.INSTANCE.getCommandManager() != null) {
         Client.INSTANCE.getCommandManager().cmd.removeAll(this.commands);
      }

      ScriptLoadoutLib.unregister(this);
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
      ScriptIpc.release(this);
      ScriptScreens.release(this);
      ScriptSettingWatch.release(this);
      ScriptApi.release(this);
   }

  // ---------------------------------------------------------------- 调用

   boolean active() {
      return this.loaded && !this.suspended;
   }

  /** 加锁。主线程一直等；其他线程（网络）最多等 50ms，拿不到就跳过这次调用，避免和主线程互相等死。 */
   boolean acquire() {
      if (this.lock.isHeldByCurrentThread() || Minecraft.getInstance().isSameThread() || ASYNC.get() == this) {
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
  * 在脚本锁、看门狗和 Context 里执行 body。出错 / 超时 / 已挂起时返回 {@link #FAILED}（错误已报告）。
  * 嵌套调用（脚本 → Java → 脚本）共用最外层的时间预算。
  */
   Object guarded(String where, Callable<Object> body, long budgetMs) {
      if (this.suspended || this.scope == null) {
         return FAILED;
      }

      if (!this.acquire()) {
         return FAILED;
      }

      boolean outer = this.depth++ == 0;
      if (outer) {
         this.watchdog.arm(budgetMs);
      }

      ScriptWatchdog dog = this.watchdog;
      Script prev = BriskSupport.CURRENT.get();
      BriskSupport.CURRENT.set(this);
      Js.enter();
      try {
         if (dog.killed) {
            return FAILED;
         }

         return body.call();
      } catch (ScriptWatchdog.Timeout t) {
         return this.timedOut(t, outer, dog, where, budgetMs);
      } catch (RhinoException e) {
         Throwable cause = e instanceof WrappedException w ? w.getWrappedException() : null;
         if (cause instanceof ScriptWatchdog.Timeout t) {
            return this.timedOut(t, outer, dog, where, budgetMs);
         }

         this.report(where, message(e));
         if (cause != null && !(cause instanceof RhinoException)) {
            Client.LOGGER.warn("[Script] {} {} threw", this.name, where, cause);
         }

         return FAILED;
      } catch (StackOverflowError e) {
         this.report(where, "stack overflow");
         return FAILED;
      } catch (Throwable t) {
         this.report(where, t.toString());
         Client.LOGGER.warn("[Script] {} {} threw", this.name, where, t);
         return FAILED;
      } finally {
         Context.exit();
         BriskSupport.CURRENT.set(prev);
         if (--this.depth == 0) {
            dog.disarm();
         }

         this.lock.unlock();
      }
   }

   private Object timedOut(ScriptWatchdog.Timeout t, boolean outer, ScriptWatchdog dog, String where, long budgetMs) {
      if (dog.killed) {
         return FAILED;
      }

      if (!outer) {
         throw t;
      }

      this.suspend(where + ": took more than " + budgetMs + " ms (infinite loop?)");
      return FAILED;
   }

   Object guarded(String where, Callable<Object> body) {
      return this.guarded(where, body, CALL_BUDGET);
   }

  /**
  * 调用一个 JS 函数。返回结果（JS 值），出错 / 超时 / 已挂起时返回 {@link #FAILED}。
  * self 是函数里的 this（模块 / HUD 句柄），null 时为全局作用域；args 是 Java 值（自动转换）。
  */
   Object invoke(String where, Object fn, Object self, Object[] args, long budgetMs) {
      if (!(fn instanceof Function)) {
         return FAILED;
      }

      return this.guarded(where, () -> Js.call(fn, this.scope, self, args), budgetMs);
   }

   Object invoke(String where, Object fn, Object self, Object[] args) {
      return this.invoke(where, fn, self, args, CALL_BUDGET);
   }

  /** 调用成功且返回了真值。 */
   static boolean ok(Object r) {
      return r != FAILED && Js.truthy(r);
   }

  /**
  * 阻塞操作（client.sleep、HTTP）：完全放开锁和看门狗，做完再拿回来并重新计时。
  * 别的线程（主线程的渲染 / tick）在这期间可以正常调用脚本。
  */
   <T> T blocking(Callable<T> task) throws Exception {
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

  /** 脚本级事件：script.on 注册的函数。返回 false 表示有处理函数返回了 false（取消）。 */
   boolean fire(String event, Object... args) {
      boolean keep = true;
      List<Function> list = this.listeners.get(event);
      if (list != null) {
         for (Function fn : list) {
            Object r = this.invoke(event, fn, null, args, FRAME_BUDGET);
            keep &= !Js.isFalse(r);
         }
      }

      return keep;
   }

  /** 模块事件：m.on 注册的函数 + 句柄上的 onXxx（this = 模块句柄）。 */
   boolean fireModule(ScriptModule m, String event, Object... args) {
      if (this.suspended || this.scope == null) {
         return true;
      }

      boolean keep = true;
      List<Function> list = m.listeners.get(event);
      if (list != null) {
         for (Function fn : list) {
            Object r = this.invoke(m.getName() + " " + event, fn, m.handle, args, FRAME_BUDGET);
            keep &= !Js.isFalse(r);
         }
      }

      Object h = Js.own(m.handle, ScriptListeners.handlerName(event));
      if (h instanceof Function) {
         Object r = this.invoke(m.getName() + " " + event, h, m.handle, args, FRAME_BUDGET);
         keep &= !Js.isFalse(r);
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
         String handler = ScriptListeners.handlerName(event);
         for (ScriptModule m : this.modules) {
            if (m.isEnabled() && (m.listeners.has(event) || Js.own(m.handle, handler) instanceof Function)) {
               return true;
            }
         }
      } catch (RuntimeException ignored) {
  // 句柄正被主线程修改（网络线程上读）：当作有监听，进去后加锁再看
         return true;
      }

      return false;
   }

  /** 分发一个事件给脚本和它开着的模块；返回 false 表示要取消。 */
   boolean dispatch(String event, Object... args) {
      if (!this.acquire()) {
         return true;
      }

      try {
         if (!this.active()) {
            return true;
         }

         boolean keep = this.fire(event, args);
         for (ScriptModule m : this.modules.toArray(new ScriptModule[0])) {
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
      if (Minecraft.getInstance().isSameThread()) {
         off.run();
      } else {
         Minecraft.getInstance().execute(off);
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
