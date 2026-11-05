package wtf.moonlight.module.values.impl;

import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import java.util.function.Supplier;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.values.Value;

/**
 * 序号 → 文本的消息列表（KillSay 的连杀消息）。只是 ClickGUI 的编辑入口：数据不进模块配置，由 loader / saver 读写自己的文件。
 */
public class MessageListValue extends Value {
   private final Supplier<TreeMap<Integer, String>> loader;
   private final Predicate<Map<Integer, String>> saver;
   private final BiFunction<String, String, String> preview;
   private final String[] preset;

   public MessageListValue(
      String name,
      Module module,
      Supplier<Boolean> visible,
      Supplier<TreeMap<Integer, String>> loader,
      Predicate<Map<Integer, String>> saver,
      BiFunction<String, String, String> preview,
      String[] preset
   ) {
      super(name, module, visible);
      this.loader = loader;
      this.saver = saver;
      this.preview = preview;
      this.preset = preset;
   }

   public TreeMap<Integer, String> load() {
      return this.loader.get();
   }

   public boolean save(Map<Integer, String> entries) {
      return this.saver.test(entries);
   }

   /** 文本展开占位符后的样子；name 为示例玩家名。 */
   public String preview(String text, String name) {
      return this.preview.apply(text, name);
   }

   public String[] getPreset() {
      return this.preset;
   }
}
