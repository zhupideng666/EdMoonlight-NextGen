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

  /**
  * 1.8 S02PacketChat.getChatComponent()：26.2 的系统 / 玩家 / 伪装聊天包里显示出来的那行（玩家聊天带 chat type 装饰，
  * 和聊天栏里一样，例如 "<名字> 消息"）。不是聊天包返回 null。
  */
   public static Component chatComponent(Object packet) {
      if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket p) {
         return p.content();
      } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundPlayerChatPacket p) {
         Component body = p.unsignedContent() != null ? p.unsignedContent() : Component.literal(p.body().content());
         return p.chatType().decorate(body);
      } else if (packet instanceof net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket p) {
         return p.chatType().decorate(p.message());
      }

      return null;
   }

  /** 1.8 S02 的 type：0 聊天，1 系统，2 动作栏。 */
   public static int chatType(Object packet) {
      if (packet instanceof net.minecraft.network.protocol.game.ClientboundSystemChatPacket p) {
         return p.overlay() ? 2 : 1;
      }

      return 0;
   }

  /** 1.8 Keyboard.getEventCharacter()：按键对应的字符（按当前键盘布局），不可打印的键返回 0。 */
   public static char keyChar(int glfwKey) {
      if (glfwKey == org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE) {
         return ' ';
      }

      String name = glfwKey > 0 ? org.lwjgl.glfw.GLFW.glfwGetKeyName(glfwKey, 0) : null;
      if (name == null || name.length() != 1) {
         return 0;
      }

      boolean shift = wtf.moonlight.util.input.Keyboard.isKeyDown(org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT)
         || wtf.moonlight.util.input.Keyboard.isKeyDown(org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT_SHIFT);
      return shift ? Character.toUpperCase(name.charAt(0)) : name.charAt(0);
   }

   private static final java.util.Map<String, String> SOUNDS = java.util.Map.ofEntries(
      java.util.Map.entry("random.orb", "entity.experience_orb.pickup"), java.util.Map.entry("random.click", "ui.button.click"),
      java.util.Map.entry("note.pling", "block.note_block.pling"), java.util.Map.entry("note.harp", "block.note_block.harp"),
      java.util.Map.entry("note.bass", "block.note_block.bass"), java.util.Map.entry("note.hat", "block.note_block.hat"),
      java.util.Map.entry("note.snare", "block.note_block.snare"), java.util.Map.entry("note.bd", "block.note_block.basedrum"),
      java.util.Map.entry("random.successful_hit", "entity.arrow.hit_player"), java.util.Map.entry("random.bow", "entity.arrow.shoot"),
      java.util.Map.entry("random.anvil_land", "block.anvil.land"), java.util.Map.entry("random.levelup", "entity.player.levelup"),
      java.util.Map.entry("random.pop", "entity.item.pickup"), java.util.Map.entry("random.explode", "entity.generic.explode"),
      java.util.Map.entry("random.chestopen", "block.chest.open"), java.util.Map.entry("random.chestclosed", "block.chest.close"),
      java.util.Map.entry("random.break", "entity.item.break"), java.util.Map.entry("random.hurt", "entity.player.hurt"),
      java.util.Map.entry("game.player.hurt", "entity.player.hurt"), java.util.Map.entry("mob.endermen.portal", "entity.enderman.teleport"),
      java.util.Map.entry("fireworks.blast", "entity.firework_rocket.blast"), java.util.Map.entry("fireworks.launch", "entity.firework_rocket.launch"),
      java.util.Map.entry("random.door_open", "block.wooden_door.open"), java.util.Map.entry("random.fizz", "block.fire.extinguish"),
      java.util.Map.entry("mob.villager.yes", "entity.villager.yes"), java.util.Map.entry("mob.villager.no", "entity.villager.no"),
      java.util.Map.entry("mob.cat.meow", "entity.cat.ambient"), java.util.Map.entry("mob.wither.spawn", "entity.wither.spawn"),
      java.util.Map.entry("ambient.weather.thunder", "entity.lightning_bolt.thunder")
   );

  /** 1.8 声音名（"random.orb"）→ 26.2 声音（"entity.experience_orb.pickup"）；已经是新名字的原样用。 */
   public static net.minecraft.sounds.SoundEvent sound(String name) {
      String n = name.startsWith("minecraft:") ? name.substring(10) : name;
      Identifier id = Identifier.tryParse(SOUNDS.getOrDefault(n, name));
      return id == null ? null : net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id);
   }

   private static final java.util.Map<String, String> ENCHANTS = java.util.Map.ofEntries(
      java.util.Map.entry("protection", "protect.all"), java.util.Map.entry("fire_protection", "protect.fire"),
      java.util.Map.entry("feather_falling", "protect.fall"), java.util.Map.entry("blast_protection", "protect.explosion"),
      java.util.Map.entry("projectile_protection", "protect.projectile"), java.util.Map.entry("respiration", "oxygen"),
      java.util.Map.entry("aqua_affinity", "waterWorker"), java.util.Map.entry("depth_strider", "waterWalker"),
      java.util.Map.entry("sharpness", "damage.all"), java.util.Map.entry("smite", "damage.undead"),
      java.util.Map.entry("bane_of_arthropods", "damage.arthropods"), java.util.Map.entry("fire_aspect", "fire"),
      java.util.Map.entry("looting", "lootBonus"), java.util.Map.entry("efficiency", "digging"),
      java.util.Map.entry("silk_touch", "untouching"), java.util.Map.entry("unbreaking", "durability"),
      java.util.Map.entry("fortune", "lootBonusDigger"), java.util.Map.entry("power", "arrowDamage"),
      java.util.Map.entry("punch", "arrowKnockback"), java.util.Map.entry("flame", "arrowFire"),
      java.util.Map.entry("infinity", "arrowInfinite"), java.util.Map.entry("luck_of_the_sea", "lootBonusFishing"),
      java.util.Map.entry("lure", "fishingSpeed")
   );

  /** 附魔的 1.8 名字（Enchantment.getName() 去掉 "enchantment."：sharpness → "damage.all"）；1.8 没有的附魔用 26.2 的 ID 路径。 */
   public static String enchantName(net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> e) {
      String path = e.unwrapKey().map(k -> k.identifier().getPath()).orElse("unknown");
      return ENCHANTS.getOrDefault(path, path);
   }

  /** 1.8 的物品分类（inventory 物品表的 type）。 */
   public static String itemType(net.minecraft.world.item.ItemStack s) {
      if (wtf.moonlight.util.player.InventoryUtil.isSword(s)) {
         return "sword";
      } else if (wtf.moonlight.util.player.InventoryUtil.isTool(s)) {
         return "tool";
      } else if (wtf.moonlight.util.player.InventoryUtil.isArmor(s)) {
         return "armor";
      } else if (s.getItem() instanceof net.minecraft.world.item.BlockItem) {
         return "block";
      } else {
         return s.has(net.minecraft.core.component.DataComponents.FOOD) ? "food" : "item";
      }
   }

  /** BufferedImage → NativeImage（26.2 的 DynamicTexture 只收 NativeImage；像素都是 ARGB）。 */
   public static com.mojang.blaze3d.platform.NativeImage nativeImage(java.awt.image.BufferedImage img) {
      com.mojang.blaze3d.platform.NativeImage out = new com.mojang.blaze3d.platform.NativeImage(img.getWidth(), img.getHeight(), false);
      for (int y = 0; y < img.getHeight(); y++) {
         for (int x = 0; x < img.getWidth(); x++) {
            out.setPixel(x, y, img.getRGB(x, y));
         }
      }

      return out;
   }

   private static int textureCounter;

  /** 1.8 TextureManager.getDynamicTextureLocation(name, texture)：注册一张动态纹理，返回它的 Identifier。 */
   public static Identifier registerDynamic(String name, java.awt.image.BufferedImage img) {
      Identifier id = wtf.moonlight.Client.id("dynamic/" + name + "_" + (++textureCounter));
      Minecraft.getInstance().getTextureManager().register(id, new net.minecraft.client.renderer.texture.DynamicTexture(id::toString, nativeImage(img)));
      return id;
   }

   static Minecraft mc() {
      return Minecraft.getInstance();
   }
}
