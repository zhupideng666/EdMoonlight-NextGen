package wtf.moonlight.module.impl.movement;
import wtf.moonlight.util.input.Keys;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.MotionEvent;
import wtf.moonlight.events.player.MoveInputEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.invmove.Grim2Bypass;
import wtf.moonlight.module.impl.movement.invmove.GrimInventoryMove;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.ProtocolUtil;
import wtf.moonlight.util.ServerUtil;

@ModuleInfo(
   name = "InvMove",
   category = Categor.Movement
)
public class InvMove extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Basic", "Hypixel", "Last Packet", "Grim", "Grim 2", "Edge"}, "Basic", this);
   public final BoolValue noChestValue = new BoolValue("Chest", false, this);
   public final BoolValue noInventoryValue = new BoolValue("Inventory", false, this);
  /** 打开容器时保持疾跑（同 Edge InvMove 的 Sprint）；关掉则 Grim / Grim 2 模式在背包、箱子里停疾跑。 */
   public final BoolValue sprintValue = new BoolValue("Sprint", true, this);
  // PrimeGrim 子模式（须声明在所有自有设置之后）
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimInventoryMove("Grim", this));
      this.riseModes.add(new Grim2Bypass("Grim 2", this));
  // Edge 3.0.0 ShiftRecode: movement keys off in the PlayerInput packet while a container is open
      this.riseModes.add(new wtf.moonlight.module.impl.movement.invmove.EdgeInventoryMove("Edge", this));
   }
   int tick = 0;
   double dist = 0.0;
   private boolean c16 = false;
   private boolean c0d = false;
   private boolean OpenInventory = false;
   ServerboundContainerClosePacket pc = null;
   ServerboundClientCommandPacket c16C = null;
   public static List<Packet<?>> InvPacketList = new ArrayList<>();

   @EventTarget
   private void onPacket(PacketEvent event) {
      if (this.mode.is("Last Packet")) {
         if (ServerUtil.isHypixelLobby()) {
            return;
         }

  // EdMoonlight: 1.9+ 客户端不再发送 C16 OPEN_INVENTORY_ACHIEVEMENT，无需截获（c16C 保持 null）

         if (event.getPacket() instanceof ServerboundContainerClickPacket p && this.pc == null) {
            InvPacketList.add(p);
            event.setCancelled(true);
         }

         if (event.getPacket() instanceof ServerboundContainerClosePacket && this.pc == null) {
            this.pc = (ServerboundContainerClosePacket)event.getPacket();
            event.setCancelled(true);
         }
      }

      if (this.mode.is("Hypixel")) {
         if (event.getPacket() instanceof ServerboundMovePlayerPacket && mc.gui.screen() instanceof ContainerScreen && this.tick > 0) {
            InvPacketList.add(event.getPacket());
            event.setCancelled(true);
         }

         if (event.getPacket() instanceof ServerboundClientCommandPacket) {
  // EdMoonlight: 1.8 在这里取消重复的 C16 打开背包包；1.9+ 客户端不会发它
            this.c16 = true;
         }

         if (event.getPacket() instanceof ServerboundContainerClickPacket p && (this.tick > 0 || this.OpenInventory)) {
            InvPacketList.add(p);
            event.setCancelled(true);
         }

         if (event.getPacket() instanceof ServerboundContainerClosePacket) {
            if (this.c0d && this.tick <= 1 && this.OpenInventory) {
               event.setCancelled(true);
            } else if (!InvPacketList.isEmpty()) {
               event.setCancelled(true);

               for (Packet<?> p : InvPacketList) {
                  mc.getConnection().sendPacketNoEvent(p);
               }

               InvPacketList.clear();
               mc.getConnection().sendPacketNoEvent(event.getPacket());
            }

            this.c0d = true;
         }
      }
   }

   @EventTarget
   public void onUpdate(MotionEvent e) {
      this.setTag(this.mode.getValue());
      if (this.mode.is("Last Packet") && e.isPre()) {
         if (ServerUtil.isHypixelLobby()) {
            return;
         }

         if (mc.gui.screen() == null) {
            if (this.pc != null) {
               if (this.c16C != null && !InvPacketList.isEmpty()) {
                  mc.getConnection().sendPacketNoEvent(this.c16C);
               }

               if (!InvPacketList.isEmpty()) {
                  for (Packet<?> p : InvPacketList) {
                     mc.getConnection().send(p);
                  }
               }

               if (this.c16C == null || !InvPacketList.isEmpty()) {
                  mc.getConnection().sendPacketNoEvent(this.pc);
               }
            }

            InvPacketList.clear();
            this.c16C = null;
            this.pc = null;
         }
      }

      if (this.mode.is("Hypixel") && e.isPre()) {
         this.c16 = false;
         this.c0d = false;
         this.OpenInventory = false;
  // 箱子等外部容器已打开时不能走背包分支：该分支会发 C0D，原版服务端忽略 windowId 直接关掉箱子，
  // ChestStealer 之后的点击全部被丢弃并一直等确认（InvManager.isOpen 可能在箱子打开的同一 tick 还没复位）。
         if (mc.gui.screen() instanceof InventoryScreen
            || this.isEnabled(InvManager.class) && this.getModule(InvManager.class).isOpen() && mc.player.containerMenu == mc.player.inventoryMenu) {
            double xDist = mc.player.getX() - mc.player.xo;
            double zDist = mc.player.getZ() - mc.player.zo;
            double lastDist = Math.sqrt(xDist * xDist + zDist * zDist);
            this.OpenInventory = true;
            if (this.tick == 1) {
  // EdMoonlight: 只有 1.8 服务器认识这个包，按 1.8 协议原样发出
               ProtocolUtil.sendLegacyOpenInventory();
            }

            if (this.dist / this.tick > 0.0) {
               if (this.tick == (this.dist / this.tick > 0.45 ? 2 : 3) && !InvPacketList.isEmpty()) {
                  for (Packet<?> p : InvPacketList) {
                     mc.getConnection().sendPacketNoEvent(p);
                  }

                  InvPacketList.clear();
               }

               if (this.tick > (this.dist / this.tick > 0.45 ? 2 : 3)) {
                  mc.getConnection().sendPacketNoEvent(new ServerboundContainerClosePacket(mc.player.inventoryMenu.containerId));
                  this.tick = 0;
                  this.dist = 0.0;
               }
            } else if (this.tick > 0) {
               if (!InvPacketList.isEmpty()) {
                  for (Packet<?> p : InvPacketList) {
                     mc.getConnection().sendPacketNoEvent(p);
                  }

                  InvPacketList.clear();
               }

               this.tick = 1;
               this.dist = 0.0;
            }

            this.tick++;
            this.dist += lastDist;
         } else if (mc.gui.screen() instanceof ContainerScreen) {
            double xDistx = mc.player.getX() - mc.player.xo;
            double zDistx = mc.player.getZ() - mc.player.zo;
            double lastDistx = Math.sqrt(xDistx * xDistx + zDistx * zDistx);
            this.tick++;
            this.dist += lastDistx;
         } else {
            this.tick = 0;
            this.dist = 0.0;
         }
      }
   }

  /**
  * 1.8 GuiScreen.GuiInvMove()：true = 这个界面不允许边开边走。
  * 背包/创造背包看 Inventory 选项，箱子看 Chest 选项，ClickGUI 在输入时禁止，其它界面一律禁止。
  */
   public static boolean screenBlocksMovement(net.minecraft.client.gui.screens.Screen screen) {
      InvMove module = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(InvMove.class);
      if (screen instanceof ContainerScreen) {
         return !module.noChestValue.get();
      }
      if (screen instanceof InventoryScreen || screen instanceof net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen) {
         return !module.noInventoryValue.get();
      }
      if (screen instanceof wtf.moonlight.util.render.legacy.LegacyScreen legacy) {
         return legacy.GuiInvMove();
      }
      return true;
   }

   @EventTarget
   public final void onUpdate(UpdateEvent event) {
      if (mc.gui.screen() != null && !screenBlocksMovement(mc.gui.screen())) {
         KeyMapping[] moveKeys = new KeyMapping[]{
            mc.options.keyUp, mc.options.keyDown, mc.options.keyLeft, mc.options.keyRight, mc.options.keyJump
         };

         for (KeyMapping bind : moveKeys) {
            Keys.setState(Keys.code(bind), Keyboard.isKeyDown(Keys.code(bind)));
         }

  // 疾跑键：物理按着就按；开了 Sprint 时，进容器前已经在疾跑的话也保持按住（开界面时 unPressAllKeys 会把它松开）
         int sprintKey = Keys.code(mc.options.keySprint);
  // 开着 Sprint 模块时也要按住：Chest Aura 开箱前的静默转头会让 fixMovement 把前进量改小，原版因此先取消疾跑；
  // 若只看 isSprinting()，这里每 tick 都会把 Sprint 模块刚按下的疾跑键改回松开，整个开箱期间都无法重新疾跑。
         boolean sprintModule = this.isEnabled(Sprint.class);
         Keys.setState(sprintKey, Keyboard.isKeyDown(sprintKey) || this.sprintValue.get() && (mc.player.isSprinting() || sprintModule));
      }
   }

   @EventTarget
  // 先于 RotationUtil 的静默转头移动修正执行，避免开着界面时覆盖掉移动修正
   @com.cubk.EventPriority(5)
   public final void onMoveInput(MoveInputEvent event) {
      if (mc.gui.screen() != null && !screenBlocksMovement(mc.gui.screen())) {
         float moveStrafe = 0.0F;
         float moveForward = 0.0F;
         if (Keyboard.isKeyDown(Keys.code(mc.options.keyUp))) {
            moveForward++;
         }

         if (Keyboard.isKeyDown(Keys.code(mc.options.keyDown))) {
            moveForward--;
         }

         if (Keyboard.isKeyDown(Keys.code(mc.options.keyLeft))) {
            moveStrafe++;
         }

         if (Keyboard.isKeyDown(Keys.code(mc.options.keyRight))) {
            moveStrafe--;
         }

         if (this.mode.is("Hypixel") && mc.gui.screen() instanceof ContainerScreen) {
            if (this.dist / this.tick > 0.05) {
               if (!InvPacketList.isEmpty()) {
                  for (Packet<?> p : InvPacketList) {
                     mc.getConnection().sendPacketNoEvent(p);
                  }

                  InvPacketList.clear();
               }

               this.tick = 0;
               this.dist = 0.0;
            } else if (this.tick > 0) {
               if (!InvPacketList.isEmpty()) {
                  for (Packet<?> p : InvPacketList) {
                     mc.getConnection().sendPacketNoEvent(p);
                  }

                  InvPacketList.clear();
               }

               this.tick = 1;
               this.dist = 0.0;
            }
         }

         event.setForward(moveForward);
         event.setStrafe(moveStrafe);
      }
   }
}
