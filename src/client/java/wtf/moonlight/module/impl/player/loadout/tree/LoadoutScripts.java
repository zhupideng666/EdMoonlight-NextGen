package wtf.moonlight.module.impl.player.loadout.tree;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.item.ItemStack;

/**
 * 脚本注册的 InvManager 节点：过滤器（物品节点的匹配方式）、评分（排序方式）、条件（条件节点）。
 * 由脚本线程注册、主线程求值，所以整个表加锁；同名后注册的覆盖先注册的。
 * 脚本卸载时 {@link #unregisterAll} 清掉它注册的全部条目，引用它们的节点求值时当作不匹配 / 0 / 不成立。
 */
public final class LoadoutScripts {
   public enum Kind {
      FILTER,
      SCORE,
      CONDITION
   }

   @FunctionalInterface
   public interface Filter {
      boolean test(ItemStack stack, String arg);
   }

   @FunctionalInterface
   public interface Score {
      double score(ItemStack stack, String arg);
   }

   @FunctionalInterface
   public interface Condition {
      boolean test(String arg);
   }

   private record Entry(Object owner, Object fn) {
   }

   private static final Map<String, Entry> FILTERS = new LinkedHashMap<>();
   private static final Map<String, Entry> SCORES = new LinkedHashMap<>();
   private static final Map<String, Entry> CONDITIONS = new LinkedHashMap<>();
   private static volatile int revision;

   private LoadoutScripts() {
   }

   private static Map<String, Entry> map(Kind kind) {
      return switch (kind) {
         case FILTER -> FILTERS;
         case SCORE -> SCORES;
         case CONDITION -> CONDITIONS;
      };
   }

   private static synchronized void put(Kind kind, Object owner, String name, Object fn) {
      if (name == null || name.isBlank() || fn == null) {
         return;
      }
      map(kind).put(name.trim(), new Entry(owner, fn));
      revision++;
   }

   public static void registerFilter(Object owner, String name, Filter fn) {
      put(Kind.FILTER, owner, name, fn);
   }

   public static void registerScore(Object owner, String name, Score fn) {
      put(Kind.SCORE, owner, name, fn);
   }

   public static void registerCondition(Object owner, String name, Condition fn) {
      put(Kind.CONDITION, owner, name, fn);
   }

   public static synchronized void unregisterAll(Object owner) {
      boolean changed = false;
      for (Kind kind : Kind.values()) {
         changed |= map(kind).values().removeIf(e -> e.owner() == owner);
      }
      if (changed) {
         revision++;
      }
   }

   public static synchronized Filter filter(String name) {
      Entry e = name == null ? null : FILTERS.get(name.trim());
      return e == null ? null : (Filter)e.fn();
   }

   public static synchronized Score score(String name) {
      Entry e = name == null ? null : SCORES.get(name.trim());
      return e == null ? null : (Score)e.fn();
   }

   public static synchronized Condition condition(String name) {
      Entry e = name == null ? null : CONDITIONS.get(name.trim());
      return e == null ? null : (Condition)e.fn();
   }

   public static synchronized boolean has(Kind kind, String name) {
      return name != null && map(kind).containsKey(name.trim());
   }

   public static synchronized List<String> names(Kind kind) {
      return new ArrayList<>(map(kind).keySet());
   }

   /** 注册表每变一次加一，求值缓存用它判断要不要重算。 */
   public static int revision() {
      return revision;
   }
}
