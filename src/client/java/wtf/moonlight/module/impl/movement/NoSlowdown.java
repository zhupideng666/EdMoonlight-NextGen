package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.player.InventoryUtil;
import net.minecraft.world.InteractionHand;
import wtf.moonlight.util.packet.PacketUtils;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;

import com.cubk.EventTarget;
import wtf.moonlight.component.BlinkComponent;
import wtf.moonlight.component.SpoofSlotComponent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.SlowDownEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.noslow.Grim19NoSlow;
import wtf.moonlight.module.impl.movement.noslow.Grim30NoSlow;
import wtf.moonlight.module.impl.movement.noslow.GrimNoSlow;
import wtf.moonlight.module.rise.ModeHost;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.MovementUtil;

@ModuleInfo(
   name = "NoSlowdown",
   category = Categor.Movement
)
public class NoSlowdown extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Vanilla", "HYT", "Grim2365", "UpdatedNCP", "Blink", "Grim", "Grim 1.9+", "Grim 3.0"}, "Vanilla", this);
   public final BoolValue sprint = new BoolValue("Sprint", false, this);
   public final BoolValue swordValue = new BoolValue("Sword", false, this);
   public final BoolValue foodValue = new BoolValue("Food", false, this);
   public final BoolValue potionValue = new BoolValue("Potion", false, this);
   public final BoolValue bowValue = new BoolValue("Bow", false, this);
   // RiseGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimNoSlow("Grim", this));
      this.riseModes.add(new Grim19NoSlow("Grim 1.9+", this));
      this.riseModes.add(new Grim30NoSlow("Grim 3.0", this));
   }
   boolean usingItem;
   boolean shouldSwap = false;
   int usingItemTick = 0;

   @EventTarget
   public void onMotion(MotionEvent event) {
      this.setTag(this.mode.getValue());
      String var2 = this.mode.getValue();
      switch (var2) {
         case "Blink":
            if (event.isPre()) {
               if (mc.player.getMainHandItem() == null) {
                  return;
               }

               ItemStack held = mc.player.getMainHandItem();
               if (mc.player.isUsingItem()) {
                  if (InventoryUtil.isFood(held) && this.foodValue.get()
                     || InventoryUtil.isPotion(held) && this.potionValue.get()
                     || held.getItem() instanceof BowItem && this.bowValue.get()) {
                     BlinkComponent.blinking = true;
                  }

                  this.usingItem = true;
               } else if (this.usingItem) {
                  this.usingItem = false;
                  BlinkComponent.blinking = false;
               }
               break;
            }
         case "HYT":
            if (event.isPre()) {
               if (mc.player.isUsingItem()) {
                  this.usingItemTick++;
               } else {
                  this.usingItemTick = 0;
               }

               if (this.mode.is("HYT")) {
                  if (mc.player.isUsingItem() && !isEating() && mc.player.getUseItemRemainingTicks() < 25) {
                     mc.player.stopUsingItem();
                  }

                  if (mc.player.getMainHandItem() != null
                     && InventoryUtil.isSword(mc.player.getMainHandItem())
                     && mc.player.isUsingItem()
                     && !this.getModule(KillAura.class).isBlocking) {
                     mc.getConnection()
                        .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM, BlockPos.ZERO, Direction.DOWN));
                  }

                  if (mc.player.getMainHandItem() != null
                     && mc.player.getMainHandItem().getItem() instanceof BowItem
                     && mc.player.isUsingItem()
                     && MovementUtil.isMoving()) {
                     mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot() % 8 + 1));
                     mc.getConnection().send(new ServerboundCustomPayloadPacket(new net.minecraft.network.protocol.common.custom.DiscardedPayload(net.minecraft.resources.Identifier.withDefaultNamespace("test"))));
                     mc.getConnection().send(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
                  }
               }
            } else if (mc.player.getMainHandItem() != null
               && InventoryUtil.isSword(mc.player.getMainHandItem())
               && mc.player.isUsingItem()
               && !this.getModule(KillAura.class).isBlocking) {
               mc.getConnection()
                  .send(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
               if (!mc.hasSingleplayerServer()) {
                  // EdMoonlight: 1.8 客户端经 ViaRewind 补发 1.9 副手 USE_ITEM；1.21 客户端直接发原生包
                  PacketUtils.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.OFF_HAND));
               }
            }
            break;
         case "Grim2365":
            if (event.isPre() && mc.player.isUsingItem()) {
               for (int i = 0; i < 8; i++) {
                  if (mc.player.getInventory().getSelectedSlot() != i) {
                     ItemStack slotStack = mc.player.getInventory().getNonEquipmentItems().get(i);
                     Item item = slotStack.isEmpty() ? null : slotStack.getItem();

                     if (!InventoryUtil.isFood(slotStack)
                        && !InventoryUtil.isPotion(slotStack)
                        && !InventoryUtil.isSword(slotStack)
                        && !(item instanceof EggItem)
                        && !(item instanceof SnowballItem)
                        && !(item instanceof EnderpearlItem)) {
                        this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(i));
                        this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
                        this.sendPacketNoEvent(new ServerboundSetCarriedItemPacket(mc.player.getInventory().getSelectedSlot()));
                        return;
                     }
                  }
               }
            }
            break;
         case "UpdatedNCP":
            if (this.swordValue.get()
               && InventoryUtil.isSword(mc.player.getMainHandItem())
               && (mc.player.isUsingItem() || this.getModule(KillAura.class).isBlocking)
               && event.isPost()) {
               this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
            }

            if ((
                  this.bowValue.get() && mc.player.getMainHandItem().getItem() instanceof BowItem
                     || this.foodValue.get() && InventoryUtil.isFood(mc.player.getMainHandItem())
                     || this.potionValue.get() && InventoryUtil.isPotion(mc.player.getMainHandItem())
               )
               && mc.player.isUsingItem()
               && event.isPre()
               && this.shouldSwap) {
               this.updateSlot();
               this.sendPacketNoEvent(PacketUtils.useItemPacket(InteractionHand.MAIN_HAND));
               this.shouldSwap = false;
            }
      }
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      Packet<?> packet = event.getPacket();
      if (mc.player != null) {
         if (this.mode.is("HYT")) {
            ItemStack heldItem = mc.player.getMainHandItem();
            if (heldItem != null && InventoryUtil.isFood(heldItem) && this.foodValue.get()) {
               // 1.8 的"使用物品" C08（坐标 -1、朝向 255）在 1.21 是 ServerboundUseItemPacket
               if (packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket
                  && heldItem.getCount() >= 2
                  && heldItem.getDamageValue() == 0) {
                  mc.getConnection()
                     .getConnection()
                     .send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM, BlockPos.ZERO, Direction.DOWN));
               }

               if (packet instanceof ServerboundPlayerActionPacket currentPacket
                  && heldItem.getDamageValue() == 0
                  && currentPacket.getAction() == ServerboundPlayerActionPacket.Action.RELEASE_USE_ITEM) {
                  event.setCancelled(true);
               }

               // 只拦截玩家背包(windowId=0)的同步包；
               // 箱子界面的 S30/S2F 若被吞掉，ChestStealer 永远拿不到箱内物品，
               // 会在 1500ms 空箱超时后直接关箱，造成整箱漏拿。
               if (packet instanceof ClientboundContainerSetContentPacket s30 && s30.containerId() == 0 && mc.player.isUsingItem()) {
                  event.setCancelled(true);
               }

               if (packet instanceof ClientboundContainerSetSlotPacket s2f && s2f.getContainerId() == 0 && mc.player.isUsingItem()) {
                  event.setCancelled(true);
               }
            }
         }

         if (this.mode.is("UpdatedNCP") && packet instanceof net.minecraft.network.protocol.game.ServerboundUseItemPacket) {
            this.shouldSwap = true;
         }
      }
   }

   @EventTarget
   public void onSlowDown(SlowDownEvent event) {
      // Rise 子模式自己决定哪些 tick 取消减速（如 Grim 3.0 只在特定 on/offGround tick 取消），
      // 父模块的通用逻辑会每 tick 无条件去减速并强制关疾跑，破坏原逻辑，必须跳过
      if (this.riseModes.isAnySelected()) {
         return;
      }

      event.setSprinting(this.sprint.get());
      if (this.mode.is("HYT")) {
         if (mc.player.getMainHandItem() != null && mc.player.getMainHandItem().getItem() instanceof BowItem && this.usingItemTick > 1 && this.bowValue.get()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (mc.player.getMainHandItem() != null
            && InventoryUtil.isFood(mc.player.getMainHandItem())
            && mc.player.getMainHandItem().getDamageValue() == 0
            && this.foodValue.get()
            && mc.player.getMainHandItem().getCount() >= 2
            && isEating()
            && this.usingItemTick > 1) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (mc.player.isUsingItem() && InventoryUtil.isSword(mc.player.getMainHandItem()) && this.swordValue.get()) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }
      } else {
         if (this.foodValue.get() && mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getMainHandItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.potionValue.get() && mc.player.isUsingItem() && InventoryUtil.isPotion(mc.player.getMainHandItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.swordValue.get() && mc.player.isUsingItem() && InventoryUtil.isSword(mc.player.getMainHandItem())) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }

         if (this.bowValue.get() && mc.player.isUsingItem() && mc.player.getMainHandItem().getItem() instanceof BowItem) {
            event.setForward(1.0F);
            event.setStrafe(1.0F);
         }
      }
   }

   /** 1.8 EntityPlayer.isEating(): using a food item right now. */
   private static boolean isEating() {
      return mc.player.isUsingItem() && InventoryUtil.isFood(mc.player.getUseItem());
   }

   private void updateSlot() {
      SpoofSlotComponent.startSpoofing(this, (mc.player.getInventory().getSelectedSlot() + 1) % 9);
      SpoofSlotComponent.stopSpoofing(this);
   }
}
