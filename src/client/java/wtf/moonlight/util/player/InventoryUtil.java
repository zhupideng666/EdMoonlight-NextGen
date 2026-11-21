package wtf.moonlight.util.player;

import com.google.common.util.concurrent.AtomicDouble;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.world.entity.player.Input;
import wtf.moonlight.Client;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.packet.PacketUtils;

public class InventoryUtil implements InstanceAccess {
   public static final int INCLUDE_ARMOR_BEGIN = 5;
   public static final int EXCLUDE_ARMOR_BEGIN = 9;
   public static final int END = 45;
   private static final Set<Holder<MobEffect>> BAD_EFFECTS = Set.of(
      MobEffects.POISON, MobEffects.WEAKNESS, MobEffects.WITHER, MobEffects.BLINDNESS, MobEffects.MINING_FATIGUE, MobEffects.INSTANT_DAMAGE
   );

   public static void forEachInventorySlot(int var0, int var1, InventoryUtil.SlotConsumer var2) {
      for (int var3 = var0; var3 < var1; var3++) {
         ItemStack var4 = mc.player.inventoryMenu.getSlot(var3).getItem();
         if (!var4.isEmpty()) {
            var2.accept(var3, var4);
         }
      }
   }

   /** 1.8 ItemAppleGold (golden and enchanted golden apple). */
   public static boolean isGoldenApple(ItemStack stack) {
      return stack != null && (stack.is(net.minecraft.world.item.Items.GOLDEN_APPLE) || stack.is(net.minecraft.world.item.Items.ENCHANTED_GOLDEN_APPLE));
   }

   public static boolean isSword(ItemStack stack) {
      return stack != null && stack.is(ItemTags.SWORDS);
   }

   public static boolean isAxe(ItemStack stack) {
      return stack != null && stack.is(ItemTags.AXES);
   }

   public static boolean isPickaxe(ItemStack stack) {
      return stack != null && stack.is(ItemTags.PICKAXES);
   }

   public static boolean isTool(ItemStack stack) {
      return stack != null && (isAxe(stack) || isPickaxe(stack) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES));
   }

   public static boolean isBlock(ItemStack stack) {
      return stack != null && stack.getItem() instanceof BlockItem;
   }

   public static boolean isFood(ItemStack stack) {
      return stack != null && stack.has(DataComponents.FOOD);
   }

   public static boolean isPotion(ItemStack stack) {
      return stack != null && (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION));
   }

   public static boolean isArmor(ItemStack stack) {
      if (stack == null) return false;
      Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
      return equippable != null && (equippable.slot() == EquipmentSlot.HEAD || equippable.slot() == EquipmentSlot.CHEST
         || equippable.slot() == EquipmentSlot.LEGS || equippable.slot() == EquipmentSlot.FEET);
   }

   public static int enchantLevel(ItemStack stack, ResourceKey<Enchantment> enchantment) {
      if (stack == null || mc.level == null) return 0;
      return mc.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(enchantment)
         .map(holder -> stack.getEnchantments().getLevel(holder)).orElse(0);
   }

   /** Argument order of 1.8 EnchantmentHelper.getEnchantmentLevel(id, stack). */
   public static int enchantLevel(ResourceKey<Enchantment> enchantment, ItemStack stack) {
      return enchantLevel(stack, enchantment);
   }

   public static void click(int containerId, int slot, int button, ContainerInput type) {
      mc.gameMode.handleContainerInput(containerId, slot, button, type, mc.player);
   }

   public static boolean isValid(ItemStack var0) {
      if (var0 == null || var0.isEmpty()) {
         return false;
      } else if (isBlock(var0)) {
         return isGoodBlockStack(var0);
      } else if (!isSword(var0)) {
         if (var0.getItem() instanceof BowItem) {
            return isBestBow(var0);
         } else if (isTool(var0)) {
            return isBestTool(var0);
         } else if (isArmor(var0)) {
            return isBestArmor(var0);
         } else if (isPotion(var0)) {
            return isBuffPotion(var0);
         } else if (isFood(var0)) {
            return isGoodFood(var0);
         } else {
            return var0.getItem() instanceof EnderpearlItem || isGoodItem(var0);
         }
      } else {
         return Client.INSTANCE.getModuleManager().getModule(InvManager.class).keepMultiSword.get() || isBestSword(var0);
      }
   }

   public static float calculateSwordScore(ItemStack var0) {
      if (var0 != null && isSword(var0)) {
         float var4 = (float)getItemDamage(var0);
         var4 += enchantLevel(var0, Enchantments.SHARPNESS) * 1.25F;
         int var6 = enchantLevel(var0, Enchantments.FIRE_ASPECT);
         if (var6 > 0) var4 += var6 * 1.5F;
         int var1 = enchantLevel(var0, Enchantments.LOOTING);
         if (var1 > 0) var4 += var1 * 0.3F;
         float var7 = 1.0F - (float)var0.getDamageValue() / Math.max(1, var0.getMaxDamage());
         return var4 + var7;
      } else {
         return -1.0F;
      }
   }

   public static float mineSpeed(ItemStack var0) {
      int var2 = enchantLevel(var0, Enchantments.EFFICIENCY);
      var2 = switch (var2) {
         case 1 -> 30;
         case 2 -> 69;
         case 3 -> 120;
         case 4 -> 186;
         case 5 -> 271;
         default -> 0;
      };
      if (!isTool(var0)) return 0.0F;
      net.minecraft.world.item.component.Tool tool = var0.get(DataComponents.TOOL);
      float speed = tool == null ? 1.0F : tool.defaultMiningSpeed();
      if (tool != null) {
         for (net.minecraft.world.item.component.Tool.Rule rule : tool.rules()) {
            if (rule.speed().isPresent()) speed = Math.max(speed, rule.speed().get());
         }
      }
      return speed + var2;
   }

   public static boolean isGoodFood(ItemStack var0) {
      InvManager var2 = INSTANCE.getModuleManager().getModule(InvManager.class);
      if (var0.is(Items.GOLDEN_APPLE) || var0.is(Items.ENCHANTED_GOLDEN_APPLE)) {
         return true;
      }
      var food = var0.get(DataComponents.FOOD);
      return food != null && (var2.isEnabled() && var2.keepOtherFood.get() || food.nutrition() >= 4 && food.saturation() >= 0.3F);
   }

   public static boolean isGoodBlockStack(ItemStack var0) {
      return var0.getCount() >= 1 && isValidBlock(((BlockItem)var0.getItem()).getBlock(), true);
   }

   public static boolean isOre(ItemStack var0) {
      Item var1 = var0.getItem();
      if (var1 instanceof BlockItem blockItem) {
         BlockState state = blockItem.getBlock().defaultBlockState();
         return state.is(net.minecraft.tags.BlockItemTags.COAL_ORES.block()) || state.is(net.minecraft.tags.BlockItemTags.IRON_ORES.block()) || state.is(net.minecraft.tags.BlockItemTags.GOLD_ORES.block())
            || state.is(net.minecraft.tags.BlockItemTags.DIAMOND_ORES.block()) || state.is(net.minecraft.tags.BlockItemTags.EMERALD_ORES.block()) || state.is(net.minecraft.tags.BlockItemTags.LAPIS_ORES.block())
            || state.is(net.minecraft.tags.BlockItemTags.REDSTONE_ORES.block()) || state.is(net.minecraft.world.level.block.Blocks.NETHER_QUARTZ_ORE);
      }
      return var0.is(Items.COAL) || var0.is(Items.LAPIS_LAZULI) || var0.is(Items.DIAMOND) || var0.is(Items.IRON_INGOT)
         || var0.is(Items.GOLD_INGOT) || var0.is(Items.REDSTONE) || var0.is(Items.GLOWSTONE_DUST)
         || var0.is(Items.GOLD_NUGGET) || var0.is(Items.EMERALD) || var0.is(Items.QUARTZ);
   }

   public static boolean isRightClickableItem(ItemStack var0) {
      if (var0 == null || var0.isEmpty()) return false;
      Item var1 = var0.getItem();
      return var1 instanceof EnderpearlItem || isPotion(var0) || var1 instanceof BowItem || isFood(var0)
         || var1 instanceof EggItem || var1 instanceof SnowballItem || var1 instanceof FishingRodItem || var1 instanceof ExperienceBottleItem;
   }

   public static boolean isValidBlock(Block var0, boolean var1) {
      BlockState state = var0.defaultBlockState();
      return !(var0 instanceof BaseEntityBlock) && !(var0 instanceof TntBlock) && state.isSolidRender()
         && state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO)
         && (!var1 || !(var0 instanceof FallingBlock)) && state.getFluidState().isEmpty() && state.isSolid();
   }

   public static boolean isBestSword(ItemStack var0) {
      AtomicDouble var1 = new AtomicDouble(0.0);
      AtomicReference<ItemStack> var2 = new AtomicReference<>(null);
      forEachInventorySlot(9, 45, (slot, stack) -> {
         double score;
         if (isSword(stack) && (score = getItemDamage(stack)) > var1.get()) {
            var1.set(score);
            var2.set(stack);
         }
      });
      return var2.get() == var0 || var1.get() < getItemDamage(var0);
   }

   public static boolean isBestBow(ItemStack var0) {
      AtomicDouble var1 = new AtomicDouble(0.0);
      AtomicReference<ItemStack> var2 = new AtomicReference<>(null);
      forEachInventorySlot(9, 45, (slot, stack) -> {
         double score;
         if (stack.getItem() instanceof BowItem && (score = enchantLevel(stack, Enchantments.POWER) * 5
            + (double)(stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage()) > var1.get()) {
            var1.set(score);
            var2.set(stack);
         }
      });
      return var2.get() == var0 || var1.get() < enchantLevel(var0, Enchantments.POWER);
   }

   public static boolean isBuffPotion(ItemStack var0) {
      PotionContents contents = var0.get(DataComponents.POTION_CONTENTS);
      if (contents == null || !contents.hasEffects()) {
         return false;
      }
      for (MobEffectInstance effect : contents.getAllEffects()) {
         if (BAD_EFFECTS.contains(effect.getEffect())) return false;
      }
      return true;
   }

   public static boolean isGoodItem(ItemStack var0) {
      Item var1 = var0.getItem();
      InvManager var2 = INSTANCE.getModuleManager().getModule(InvManager.class);
      if (var1 instanceof BucketItem) return var2.isEnabled() && var2.keepBucket.get();
      if (var1 instanceof ExperienceBottleItem) return false;
      // 以前只在不保留时返回 false，保留时落到最后的兜底规则，又被判成垃圾（ChestStealer 因此从不拿雪球/鸡蛋）
      if (var1 instanceof EggItem || var1 instanceof SnowballItem) return var2 != null && var2.isEnabled() && var2.keepProjectiles.get();
      if (var1 instanceof FishingRodItem) return var2 != null && var2.isEnabled() && var2.keepFishingRod.get();
      if (var1 instanceof net.minecraft.world.item.WindChargeItem) return var2 != null && var2.isEnabled() && var2.keepProjectiles.get();
      // 箭数量由 Keep Arrows 控制；以前落到下面的兜底规则直接判为垃圾，所以箭永远被丢
      if (var0.is(ItemTags.ARROWS)) return true;
      // 1.9+ 物品：不死图腾/盾牌/弩/三叉戟/重锤（老版本服务器上不会出现）
      if (var2 != null && var2.isEnabled() && var2.keepsModernItem(var0)) return true;
      if (var1 instanceof BlockItem blockItem && blockItem.getBlock() instanceof SkullBlock) return false;
      // 兜底规则：不在前面明确规则（剑、斧、药水、食物、方块、弓、工具、珍珠、上述物品）中的，
      // 只认游戏内可直接使用的工具类（钓鱼竿、剪刀、打火石被前面拦过）或消耗品（瓶子、刷怪蛋），
      // 其他一律算垃圾（时钟、指南针、空地图、绊线钩、拴绳、马铠等）。
      return var1 instanceof ShearsItem || var1 instanceof FlintAndSteelItem || var1 instanceof SpawnEggItem;
   }

   public static boolean isBestArmor(ItemStack var0) {
      EquipmentSlot slot = var0.get(DataComponents.EQUIPPABLE).slot();
      AtomicDouble var2 = new AtomicDouble(0.0);
      AtomicReference<ItemStack> var3 = new AtomicReference<>(null);
      forEachInventorySlot(5, 45, (index, stack) -> {
         double score;
         if (isArmor(stack) && stack.get(DataComponents.EQUIPPABLE).slot() == slot && (score = getArmorScore(stack)) > var2.get()) {
            var2.set(score);
            var3.set(stack);
         }
      });
      return var3.get() == var0 || var2.get() < getArmorScore(var0);
   }

   public static boolean isBestTool(ItemStack var0) {
      int var1 = getToolType(var0);
      AtomicReference<InventoryUtil.Tool> var2 = new AtomicReference<>(new InventoryUtil.Tool(-1, -1.0, null));
      forEachInventorySlot(9, 45, (slot, stack) -> {
         double score;
         if (isTool(stack) && var1 == getToolType(stack) && (score = getToolScore(stack)) > var2.get().efficiency()) {
            var2.set(new InventoryUtil.Tool(slot, score, stack));
         }
      });
      // 与背包里最好的同类工具比同一个分数（都算耐久损耗）；以前比的是不扣耐久的 efficiency，最好那把有磨损时同材质的都算"更好"。
      return var2.get().stack() == var0 || var2.get().efficiency() < getToolScore(var0);
   }

   public static double getToolScore(ItemStack var0) {
      double var1 = enchantLevel(var0, Enchantments.EFFICIENCY);
      double var3 = getToolEfficiency(var0);
      double var5 = var0.getDamageValue() / 10000.0F;
      return var1 + var3 - var5;
   }

   public static int getToolType(ItemStack var0) {
      if (isPickaxe(var0)) return 0;
      if (isAxe(var0)) return 1;
      return var0.is(ItemTags.SHOVELS) ? 2 : -1;
   }

   public static float getToolEfficiency(ItemStack var0) {
      float var1 = 4.0F;
      int var2 = enchantLevel(var0, Enchantments.EFFICIENCY);
      int var3 = enchantLevel(var0, Enchantments.SHARPNESS);
      var1 += var0.getMaxDamage();
      if (var2 > 0) var1 += var2 * var2 + 1;
      if (var3 > 0) var1 += var3 * var3 + 1;
      return var1;
   }

   public static double getItemDamage(ItemStack var0) {
      double damage = 0.0;
      ItemAttributeModifiers modifiers = var0.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
      for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
         if (entry.attribute().is(Attributes.ATTACK_DAMAGE)) {
            AttributeModifier modifier = entry.modifier();
            if (modifier.operation() == AttributeModifier.Operation.ADD_VALUE) damage += modifier.amount();
         }
      }
      if (var0.isEnchanted()) {
         damage += enchantLevel(var0, Enchantments.FIRE_ASPECT);
         damage += enchantLevel(var0, Enchantments.SHARPNESS) * 1.25;
      }
      return damage;
   }

   public static double getArmorScore(ItemStack var0) {
      double durability = var0.getMaxDamage() == 0 ? 0.0 : (double)var0.getDamageValue() / var0.getMaxDamage();
      ItemAttributeModifiers modifiers = var0.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
      EquipmentSlot slot = var0.get(DataComponents.EQUIPPABLE).slot();
      double armor = modifiers.compute(Attributes.ARMOR, 0.0, slot);
      // <=1.8 has no generic.armor attribute. Via removes it from translated stacks,
      // so all undamaged armor otherwise scores zero and an equipped piece is never upgraded.
      if (armor == 0.0 && ProtocolUtil.isOlderThanOrEqual1_8()) {
         armor = var0.getItem().components().getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
            .compute(Attributes.ARMOR, 0.0, slot);
      }
      armor -= durability;
      if (var0.isEnchanted()) armor += enchantLevel(var0, Enchantments.PROTECTION) * 0.25;
      return armor;
   }

   public static int pickHotarBlock(boolean var0) {
      if (var0) {
         int count = 0;
         int selected = 36;
         for (int i = 36; i < 45; i++) {
            ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
            if (isBlock(stack) && stack.getCount() > count && ((BlockItem)stack.getItem()).getBlock().defaultBlockState().isSolidRender()
               && !ScaffoldUtil.isBlacklisted(((BlockItem)stack.getItem()).getBlock())) {
               count = stack.getCount();
               selected = i;
            }
         }
         return count > 0 ? selected - 36 : -1;
      } else {
         for (int i = 36; i < 45; i++) {
            ItemStack stack = mc.player.inventoryMenu.getSlot(i).getItem();
            if (isBlock(stack) && !stack.isEmpty() && ((BlockItem)stack.getItem()).getBlock().defaultBlockState().isSolidRender()
               && !ScaffoldUtil.isBlacklisted(((BlockItem)stack.getItem()).getBlock())) return i - 36;
         }
         return -1;
      }
   }

   /**
    * 容器点击（C0E）的统一出口。Grim MultiActionsC（"Clicked in inventory while moving"）会直接取消服务器认为在
    * 疾跑 / 潜行时发出的点击：服务器不执行、也不回 S32，客户端却按预测把物品挪走了（箱子里的东西"拿了但没拿到"、背包整理白点）。
    * 做法同 Disabler 的 Grim Inventory Move：点击前发停止，点击后恢复。走发包事件，Disabler 的 BadPackets F/G
    * 与 Grim Inventory Move 能跟踪到这两次状态切换，不会重复发。
    */
   public static void windowClickNoSprint(int windowId, int slotId, int button, int mode) {
      runNoSprint(() -> click(windowId, slotId, button, ContainerInput.values()[mode]));
   }

   /** 同 windowClickNoSprint，但一组连续点击只切换一次疾跑/潜行状态。 */
   public static void runNoSprint(Runnable clicks) {
      boolean sprint = mc.player.isSprinting();
      boolean sneak = mc.player.isShiftKeyDown();
      sendState(sprint, sneak, false);
      clicks.run();
      sendState(sprint, sneak, true);
   }

   private static void sendState(boolean sprint, boolean sneak, boolean restore) {
      if (sprint) {
         PacketUtils.sendPacket(new ServerboundPlayerCommandPacket(mc.player,
            restore ? ServerboundPlayerCommandPacket.Action.START_SPRINTING : ServerboundPlayerCommandPacket.Action.STOP_SPRINTING));
      }
      if (sneak || !restore && mc.player.input != null) {
         Input old = mc.player.input.keyPresses;
         PacketUtils.sendPacket(new ServerboundPlayerInputPacket(new Input(old.forward(), old.backward(), old.left(), old.right(), old.jump(), restore && sneak, old.sprint())));
      }
   }

   /**
    * 让服务器重发整个窗口：点在 GUI 空白处（slot -1，双方都不做任何事），却声称拿到了一根木棍，
    * 服务器比对不一致 -> S32(false) + S30。返回这次点击的 actionNumber。
    */
   /** Asks the server to resend the whole window (version-specific click claiming a stick, see ChestStealer.sendResyncClick). */
   public static short requestWindowResync(AbstractContainerMenu container) {
      short[] id = new short[1];
      runNoSprint(() -> id[0] = wtf.moonlight.module.impl.player.ChestStealer.sendResyncClick(container));
      return id[0];
   }

   @FunctionalInterface
   public interface SlotConsumer {
      void accept(int var1, ItemStack var2);
   }

   public record Tool(int slot, double efficiency, ItemStack stack) {
   }

   private static final net.minecraft.world.entity.EquipmentSlot[] ARMOR_SLOTS = {
      net.minecraft.world.entity.EquipmentSlot.FEET, net.minecraft.world.entity.EquipmentSlot.LEGS,
      net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.entity.EquipmentSlot.HEAD
   };

   /** 1.8 getCurrentArmor(i) / armorInventory[i]: 0 = boots … 3 = helmet. */
   public static ItemStack armorSlot(net.minecraft.world.entity.LivingEntity entity, int index) {
      return entity.getItemBySlot(ARMOR_SLOTS[index]);
   }

   /** 1.8 inventory.armorInventory as a snapshot array (0 = boots). */
   public static ItemStack[] armor(net.minecraft.world.entity.LivingEntity entity) {
      ItemStack[] out = new ItemStack[4];
      for (int i = 0; i < 4; i++) {
         out[i] = armorSlot(entity, i);
      }
      return out;
   }

   /** 1.8 getEquipmentInSlot(i): 0 = held item, 1 = boots … 4 = helmet. */
   public static ItemStack equipment(net.minecraft.world.entity.LivingEntity entity, int index) {
      return index == 0 ? entity.getMainHandItem() : armorSlot(entity, index - 1);
   }

   /** 1.8 enchantment effect ids → 1.21 keys. */
   public static ResourceKey<Enchantment> legacyEnchantment(int id) {
      return switch (id) {
         case 0 -> net.minecraft.world.item.enchantment.Enchantments.PROTECTION;
         case 1 -> net.minecraft.world.item.enchantment.Enchantments.FIRE_PROTECTION;
         case 2 -> net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING;
         case 3 -> net.minecraft.world.item.enchantment.Enchantments.BLAST_PROTECTION;
         case 4 -> net.minecraft.world.item.enchantment.Enchantments.PROJECTILE_PROTECTION;
         case 5 -> net.minecraft.world.item.enchantment.Enchantments.RESPIRATION;
         case 6 -> net.minecraft.world.item.enchantment.Enchantments.AQUA_AFFINITY;
         case 7 -> net.minecraft.world.item.enchantment.Enchantments.THORNS;
         case 8 -> net.minecraft.world.item.enchantment.Enchantments.DEPTH_STRIDER;
         case 16 -> net.minecraft.world.item.enchantment.Enchantments.SHARPNESS;
         case 17 -> net.minecraft.world.item.enchantment.Enchantments.SMITE;
         case 18 -> net.minecraft.world.item.enchantment.Enchantments.BANE_OF_ARTHROPODS;
         case 19 -> net.minecraft.world.item.enchantment.Enchantments.KNOCKBACK;
         case 20 -> net.minecraft.world.item.enchantment.Enchantments.FIRE_ASPECT;
         case 21 -> net.minecraft.world.item.enchantment.Enchantments.LOOTING;
         case 32 -> net.minecraft.world.item.enchantment.Enchantments.EFFICIENCY;
         case 33 -> net.minecraft.world.item.enchantment.Enchantments.SILK_TOUCH;
         case 34 -> net.minecraft.world.item.enchantment.Enchantments.UNBREAKING;
         case 35 -> net.minecraft.world.item.enchantment.Enchantments.FORTUNE;
         case 48 -> net.minecraft.world.item.enchantment.Enchantments.POWER;
         case 49 -> net.minecraft.world.item.enchantment.Enchantments.PUNCH;
         case 50 -> net.minecraft.world.item.enchantment.Enchantments.FLAME;
         case 51 -> net.minecraft.world.item.enchantment.Enchantments.INFINITY;
         case 61 -> net.minecraft.world.item.enchantment.Enchantments.LUCK_OF_THE_SEA;
         case 62 -> net.minecraft.world.item.enchantment.Enchantments.LURE;
         default -> throw new IllegalArgumentException("unknown 1.8 enchantment id " + id);
      };
   }
}
