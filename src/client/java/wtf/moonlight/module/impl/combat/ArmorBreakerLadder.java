package wtf.moonlight.module.impl.combat;
import wtf.moonlight.util.player.InventoryUtil;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * ArmorBreaker 的武器梯子（候选槽位按评分升序），复用数组、无装箱、无 stream/lambda。
 * 与旧 {@code getSwordArr()} 逐项等价：同样的扫描顺序（0..35）、同样的评分公式与浮点运算顺序、
 * 同样的 {@code Float.equals} 去重（保留先扫到的槽位）、同样的稳定升序（{@code Float.compare}）。
 * 只在主线程（AttackEvent / UpdateEvent）使用，非线程安全。
 */
final class ArmorBreakerLadder {
  /** 背包 0..35 每格最多贡献一个候选（剑和斧互斥），36 足够。 */
   final int[] slots = new int[36];
   final float[] scores = new float[36];
   int size;

   void build(Inventory inventory, boolean includeAxe, boolean keepEqual, boolean onlyDiamondAxe, float minSharpness) {
      this.build(inventory, includeAxe, keepEqual, onlyDiamondAxe, minSharpness, false);
   }

  /**
  * @param serverKey false = 旧评分（材质值 + 锋利*1.25，斧 +100 强制排在剑后）；
  *  true = 服务端实际结算值（1 + 物品攻击修饰 + 锋利*1.25，见 {@link #serverDamage}），剑斧混排
  */
   void build(Inventory inventory, boolean includeAxe, boolean keepEqual, boolean onlyDiamondAxe, float minSharpness, boolean serverKey) {
      this.size = 0;

      for (int i = 0; i < 36; i++) {
         ItemStack stack = inventory.getItem(i);
         if (!stack.isEmpty()) {
            if (InventoryUtil.isSword(stack)) {
               this.offer(i, serverKey ? serverDamage(stack) : NewArmorBreaker.calculateWeaponScore(stack), keepEqual);
            }

            if (InventoryUtil.isAxe(stack)
               && includeAxe
               && (!onlyDiamondAxe || stack.is(Items.DIAMOND_AXE))
               && !(InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) < minSharpness)) {
               this.offer(
                  i,
                  serverKey ? serverDamage(stack) : legacyMaterialDamage(stack) + InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) * 1.25F + 100.0F,
                  keepEqual
               );
            }
         }
      }

  // 稳定插入排序：只在严格大于时后移，相等元素保持扫描顺序（等价 Arrays.sort 的稳定性 + Float.compare）
      for (int i = 1; i < this.size; i++) {
         float key = this.scores[i];
         int slot = this.slots[i];
         int j = i - 1;

         while (j >= 0 && Float.compare(this.scores[j], key) > 0) {
            this.scores[j + 1] = this.scores[j];
            this.slots[j + 1] = this.slots[j];
            j--;
         }

         this.scores[j + 1] = key;
         this.slots[j + 1] = slot;
      }
   }

   private void offer(int slot, float score, boolean keepEqual) {
      if (!keepEqual) {
  // 等价 ArrayList<Float>.contains：Float.equals 按 floatToIntBits 比较
         int bits = Float.floatToIntBits(score);

         for (int k = 0; k < this.size; k++) {
            if (Float.floatToIntBits(this.scores[k]) == bits) {
               return;
            }
         }
      }

      this.scores[this.size] = score;
      this.slots[this.size] = slot;
      this.size++;
   }

  /** 只保留评分最高的 n 个（n <= 0 不裁剪）；裁掉的是低端，顺序不变。 */
   void keepTop(int n) {
      if (n > 0 && this.size > n) {
         int from = this.size - n;
         System.arraycopy(this.slots, from, this.slots, 0, n);
         System.arraycopy(this.scores, from, this.scores, 0, n);
         this.size = n;
      }
   }

  /**
  * 服务端 C02 结算时的基础伤害（不含暴击/药水）：玩家基础 1.0 + 物品 attackDamage 加法修饰 + 锋利 1.25/级。
  * 对应 Player.attackTargetEntityWithCurrentItem（attr + EnchantmentHelper.getModifierForCreature）。
  * 无自定义 AttributeModifiers NBT 时直接用原版常量（剑 4+材质，斧 3+材质），避免每次构造 Multimap。
  */
   static float serverDamage(ItemStack stack) {
      return itemAttr(stack) + InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) * 1.25F;
   }

  /**
  * 手持该物品时服务端玩家 attackDamage 属性值（不含药水）：基础 1.0 + 物品加法修饰。空手 = 1.0。
  * 服务端只在处理 C03（onUpdateEntity → 装备比对）时把它换成当前手持的值，C02 结算读的是上一次 C03 时的值。
  */
   static float itemAttr(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return 1.0F;
      }

      float itemMod;
      ItemAttributeModifiers modifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
      ItemAttributeModifiers defaults = stack.getItem().components().get(DataComponents.ATTRIBUTE_MODIFIERS);
      if (!java.util.Objects.equals(modifiers, defaults)) {
         itemMod = 0.0F;
         if (modifiers != null) {
            for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
               AttributeModifier modifier = entry.modifier();
               if (entry.slot().test(EquipmentSlot.MAINHAND)
                  && entry.attribute() == Attributes.ATTACK_DAMAGE
                  && modifier.operation() == AttributeModifier.Operation.ADD_VALUE) {
                  itemMod += (float)modifier.amount();
               }
            }
         }
      } else if (InventoryUtil.isSword(stack)) {
         itemMod = 4.0F + legacyMaterialDamage(stack);
      } else if (InventoryUtil.isAxe(stack)) {
         itemMod = 3.0F + legacyMaterialDamage(stack);
      } else if (InventoryUtil.isPickaxe(stack)) {
         itemMod = 2.0F + legacyMaterialDamage(stack);
      } else if (stack.is(ItemTags.SHOVELS)) {
         itemMod = 1.0F + legacyMaterialDamage(stack);
      } else {
         itemMod = 0.0F;
      }

      return 1.0F + itemMod;
   }

   static float legacyMaterialDamage(ItemStack stack) {
      String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
      if (name.startsWith("stone_")) return 1.0F;
      if (name.startsWith("iron_")) return 2.0F;
      if (name.startsWith("diamond_") || name.startsWith("netherite_")) return 3.0F;
      return 0.0F;
   }

  /** 等价 {@code removeIf(stack != null && InventoryUtil.isAxe(stack))}，保持相对顺序。 */
   void removeAxes(Inventory inventory) {
      int w = 0;

      for (int r = 0; r < this.size; r++) {
         ItemStack stack = inventory.getItem(this.slots[r]);
         if (!(stack != null && InventoryUtil.isAxe(stack))) {
            this.slots[w] = this.slots[r];
            this.scores[w] = this.scores[r];
            w++;
         }
      }

      this.size = w;
   }

  /**
  * 手持是否是"梯子候选武器"（剑，或满足 Include Axe 过滤条件的斧），与去重 / keepTop 裁剪无关。
  * 门控用它而不用 {@link #containsStack}：同分去重只保留先扫到的那把、Auto/Max Ladder Size 会裁掉低级，
  * 手里那把一旦被去重或裁掉，containsStack 恒为 false，模块就再也不换手（直到手动切武器）。
  */
   static boolean isCandidate(ItemStack stack, boolean includeAxe, boolean onlyDiamondAxe, float minSharpness) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }

      if (InventoryUtil.isSword(stack)) {
         return true;
      }

      return InventoryUtil.isAxe(stack)
         && includeAxe
         && (!onlyDiamondAxe || stack.is(Items.DIAMOND_AXE))
         && !(InventoryUtil.enchantLevel(InventoryUtil.legacyEnchantment(16), stack) < minSharpness);
   }

  /**
  * Attr Dip 候选：拿着过一个 C03 只为把服务端 attackDamage 压低（方块/空手 1、锹 2–5、镐 3–6），不能是剑/斧（已在梯子里），
  * 也不能是右键有动作的（食物/药水/珍珠/弓/桶/打火石/锄等：KillAura 或玩家的右键会用掉它）。方块右键只在看着方块且按住右键时放置，
  * 调用方已在按住右键时整体关掉 Dip。
  */
   static boolean isDipItem(ItemStack stack) {
      if (stack == null || stack.isEmpty()) {
         return false;
      }

      Item item = stack.getItem();
      if (InventoryUtil.isSword(stack) || InventoryUtil.isAxe(stack)) {
         return false;
      }

      return item instanceof BlockItem || InventoryUtil.isPickaxe(stack) || stack.is(ItemTags.SHOVELS) || item instanceof ShearsItem || item.getClass() == Item.class;
   }

  /** 等价 {@code stream().anyMatch(x -> getStackInSlot(x) == held)}（引用比较）。 */
   boolean containsStack(Inventory inventory, ItemStack held) {
      for (int k = 0; k < this.size; k++) {
         if (inventory.getItem(this.slots[k]) == held) {
            return true;
         }
      }

      return false;
   }
}
