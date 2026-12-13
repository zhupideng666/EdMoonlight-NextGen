package wtf.moonlight.script;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.KeyValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * Brisk B4 兼容层（wtf.moonlight.script.brisk）调用的入口：当前脚本、脚本自己的模块（以脚本名命名，
 * modules.registerButton/Slider/... 往里加设置）、敌人列表。
 */
public final class BriskSupport {
   static final ThreadLocal<Script> CURRENT = new ThreadLocal<>();
   private static final Set<String> ENEMIES = ConcurrentHashMap.newKeySet();
  /** 滑块后缀（Moonlight 的 SliderValue 没有后缀字段）。 */
   private static final Map<SliderValue, String> SUFFIX = new ConcurrentHashMap<>();

   private BriskSupport() {
   }

   static Script current() {
      Script s = CURRENT.get();
      if (s == null) {
         throw Js.error("no script is running on this thread");
      }

      return s;
   }

   public static String scriptName() {
      Script s = CURRENT.get();
      return s == null ? "" : s.name;
   }

  /** 当前脚本的 Brisk 模块（第一次用时创建，名字 = 脚本名，分类 Scripts）。 */
   static ScriptModule module(Script s) {
      if (s.briskModule == null) {
         org.mozilla.javascript.Scriptable handle = Js.obj();
         ScriptModule m = new ScriptModule(s, s.name, Categor.Scripts, 0, "", handle);
         if (!Client.INSTANCE.getModuleManager().addModule(m)) {
            throw Js.error("a module named '" + s.name + "' already exists (rename the script file)");
         }

         Js.set(handle, "name", s.name);
         Js.set(handle, "raw", m);
         s.modules.add(m);
         s.briskModule = m;
      }

      return s.briskModule;
   }

   private static boolean has(Module m, String name) {
      for (Value v : m.getValues()) {
         if (v.getName().equals(name)) {
            return true;
         }
      }

      return false;
   }

   public static void registerButton(String name, boolean def) {
      ScriptModule m = module(current());
      if (!has(m, name)) {
         m.getValues().add(new BoolValue(name, def));
      }
   }

   public static void registerSlider(String name, String suffix, double def, double min, double max, double interval) {
      ScriptModule m = module(current());
      if (!has(m, name)) {
         SliderValue v = new SliderValue(name, (float)def, (float)min, (float)max, (float)interval, null, () -> true);
         m.getValues().add(v);
         if (suffix != null && !suffix.isEmpty()) {
            SUFFIX.put(v, suffix);
         }
      }
   }

   public static void registerSlider(String name, String suffix, int def, String[] modes) {
      ScriptModule m = module(current());
      if (!has(m, name) && modes != null && modes.length > 0) {
         String cur = modes[Math.max(0, Math.min(modes.length - 1, def))];
         m.getValues().add(new ListValue(name, modes.clone(), cur, null, () -> true));
      }
   }

   public static void registerDescription(String text) {
      ScriptModule m = module(current());
      m.getValues().add(new LabelValue(text, false));
   }

   public static void registerGroup(String text) {
      ScriptModule m = module(current());
      m.getValues().add(new LabelValue(text, true));
   }

   public static void registerKey(String name, int key) {
      ScriptModule m = module(current());
      if (!has(m, name)) {
         m.getValues().add(new KeyValue(name, key));
      }
   }

   public static String suffix(SliderValue v) {
      return SUFFIX.getOrDefault(v, "");
   }

  /** 模块名查找（不区分大小写、忽略空格）。 */
   public static Module find(String name) {
      if (name == null) {
         return null;
      }

      Module m = Client.INSTANCE.getModuleManager().getModule(name);
      if (m != null) {
         return m;
      }

      String n = name.replace(" ", "");
      for (Module x : Client.INSTANCE.getModuleManager().getModules()) {
         if (x.getName().replace(" ", "").equalsIgnoreCase(n)) {
            return x;
         }
      }

      return null;
   }

   public static Value value(String module, String setting) {
      Module m = find(module);
      if (m != null) {
         for (Value v : m.getValues()) {
            if (v.getName().equalsIgnoreCase(setting)) {
               return v;
            }
         }
      }

      return null;
   }

   public static void addEnemy(String name) {
      ENEMIES.add(name.toLowerCase());
   }

   public static void removeEnemy(String name) {
      ENEMIES.remove(name.toLowerCase());
   }

   public static boolean isEnemy(String name) {
      return name != null && ENEMIES.contains(name.toLowerCase());
   }

  /** client.async 等的线程：拿脚本锁时可以一直等（不会和主线程互等）。 */
   public static boolean asyncThread() {
      return Script.ASYNC.get() != null;
   }

   private static final java.util.concurrent.ExecutorService ASYNC_POOL = java.util.concurrent.Executors.newCachedThreadPool(r -> {
      Thread t = new Thread(r, "EdMoonlight-JS-Async");
      t.setDaemon(true);
      return t;
   });

  /** client.async：在后台线程上跑（线程标记为这个脚本的，拿脚本锁时一直等；脚本卸载后不再执行）。 */
   public static void async(Runnable task) {
      Script s = CURRENT.get();
      ScriptWatchdog dog = s == null ? null : s.watchdog;
      ASYNC_POOL.execute(() -> {
         if (dog != null && dog.killed) {
            return;
         }

         Script.ASYNC.set(s);
         try {
            task.run();
         } catch (ScriptWatchdog.Timeout ignored) {
         } catch (Throwable t) {
            if (s != null) {
               s.report("client.async", t.toString());
            }
         } finally {
            Script.ASYNC.remove();
         }
      });
   }

  /** Image 的下载（不碰脚本，单独的线程池）。 */
   public static void download(Runnable task) {
      ScriptHttp.POOL.submit(task);
   }

   public static void movementFix() {
      BriskRuntime.movementFix = true;
   }

   public static float partialTicks() {
      return ScriptRenderLib.partialTicks;
   }

  /** 阻塞操作（sleep、HTTP）期间放开当前脚本的锁，免得卡住主线程。 */
   public static <T> T blocking(java.util.concurrent.Callable<T> task) throws Exception {
      Script s = CURRENT.get();
      return s == null ? task.call() : s.blocking(task);
   }
}
