package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import wtf.moonlight.util.render.RenderUtil;

/**
 * 1.8 写法在 26.2 上的对照：脚本 API 保持 1.8 的数字 / 名字（药水 ID、维度 -1/0/1、方块名不带命名空间、§ 格式文本）。
 */
public final class Legacy18 {
   private Legacy18() {
   }

   /** 1.8 的 dimension：下界 -1，主世界 0，末地 1；其他维度 2。 */
   public static int dimension(Level level) {
      if (level == null) {
         return 0;
      } else if (level.dimension() == Level.NETHER) {
         return -1;
      } else if (level.dimension() == Level.OVERWORLD) {
         return 0;
      } else {
         return level.dimension() == Level.END ? 1 : 2;
      }
   }

   /** 1.8 Potion.potionTypes[id]：1..23 与 26.2 MobEffect 注册顺序一致（注册 ID = 1.8 ID - 1）。 */
   public static Holder<MobEffect> potion(int legacyId) {
      if (legacyId <= 0) {
         return null;
      }

      return BuiltInRegistries.MOB_EFFECT.get(legacyId - 1).orElse(null);
   }

   public static int potionId(Holder<MobEffect> effect) {
      return effect == null ? 0 : BuiltInRegistries.MOB_EFFECT.getId(effect.value()) + 1;
   }

   /** 方块名（"stone"、"air"，不带命名空间；非原版方块带 "命名空间:"）。 */
   public static String blockName(Block b) {
      Identifier id = BuiltInRegistries.BLOCK.getKey(b);
      return id == null ? "unknown" : path(id);
   }

   public static String itemName(Item item) {
      Identifier id = BuiltInRegistries.ITEM.getKey(item);
      return id == null ? "unknown" : path(id);
   }

   private static String path(Identifier id) {
      return "minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString();
   }

   /** 1.8 Block.getIdFromBlock：26.2 没有固定的数字 ID，用注册表顺序。 */
   public static int blockId(Block b) {
      return BuiltInRegistries.BLOCK.getId(b);
   }

   public static int itemId(Item item) {
      return BuiltInRegistries.ITEM.getId(item);
   }

   /** 1.8 IChatComponent.getFormattedText()。 */
   public static String formatted(Component c) {
      return c == null ? "" : RenderUtil.legacyText(c);
   }

   /** 1.8 IChatComponent.getUnformattedText()。 */
   public static String plain(Component c) {
      return c == null ? "" : c.getString();
   }

   // ---------------------------------------------------------------- 键码：脚本看到的是 1.8 LWJGL2 键码，客户端内部是 GLFW

   private static int[] glfwToLwjgl;

   /** LWJGL2 键码 → GLFW（0 = NONE）。 */
   public static int toGlfw(int lwjgl) {
      return lwjgl <= 0 ? 0 : wtf.moonlight.config.impl.ModuleConfig.lwjgl2ToGlfw(lwjgl);
   }

   /** GLFW 键码 → LWJGL2（没有对应的键返回 0）。 */
   public static int toLwjgl(int glfw) {
      if (glfw <= 0) {
         return 0;
      }

      int[] table = glfwToLwjgl;
      if (table == null) {
         table = new int[org.lwjgl.glfw.GLFW.GLFW_KEY_LAST + 1];
         for (int k = 1; k < 256; k++) {
            int g = toGlfw(k);
            if (g > 0 && g < table.length && table[g] == 0) {
               table[g] = k;
            }
         }

         glfwToLwjgl = table;
      }

      return glfw < table.length ? table[glfw] : 0;
   }

   static Minecraft mc() {
      return Minecraft.getInstance();
   }
}
