package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.RangeValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.click.ClickScheduler;
import wtf.moonlight.util.input.Keys;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.player.PlayerUtil;

/**
 * Left click auto clicker.
 *
 * <p>Clicks are queued as vanilla click counts ({@code KeyMapping.click}), which {@code Minecraft.handleKeybinds}
 * drains with {@code while (keyAttack.consumeClick()) startAttack();} on the same tick, so every click the scheduler
 * produces is a real attack / block hit rather than a synthetic packet. On a block the module instead holds the attack
 * key down, because vanilla only accumulates destroy progress while the key is held — clicking cannot break it.
 *
 * <p>TickEvent runs on Fabric's {@code START_CLIENT_TICK}, before {@code handleKeybinds}, so a click queued here is
 * handled by the game this tick.
 */
@ModuleInfo(
   name = "AutoClicker",
   category = Categor.Combat
)
public class AutoClicker extends Module {
   private final RangeValue cps = new RangeValue("CPS", 8.0F, 13.0F, 1.0F, 20.0F, 1.0F, this);
   private final ListValue technique = new ListValue(
      "Technique",
      new String[]{
         ClickScheduler.Technique.STABILIZED.label,
         ClickScheduler.Technique.EFFICIENT.label,
         ClickScheduler.Technique.SPAMMING.label,
         ClickScheduler.Technique.NORMAL.label,
         ClickScheduler.Technique.DOUBLE_CLICK.label,
         ClickScheduler.Technique.DRAG.label,
         ClickScheduler.Technique.BUTTERFLY.label
      },
      ClickScheduler.Technique.STABILIZED.label,
      this
   );
   private final BoolValue humanize = new BoolValue("Humanize", true, this);
   private final BoolValue requireHold = new BoolValue("Require Hold", true, this);
   private final BoolValue weaponOnly = new BoolValue("Weapon Only", false, this);
   private final BoolValue attackCooldown = new BoolValue("Attack Cooldown", true, this);
   private final SliderValue cooldownCharge = new SliderValue("Cooldown Charge", 0.95F, 0.5F, 1.0F, 0.05F, this, this.attackCooldown::get);
   private final BoolValue pauseOnUse = new BoolValue("Pause On Use", true, this);

   // 挖方块：准星对着方块时按住攻击键（原版只有按住才会累积挖掘进度，连点无法破坏方块）
   private final BoolValue mineBlocks = new BoolValue("Mine Blocks", true, this);
   private final SliderValue breakDelay = new SliderValue("Break Delay", 3.0F, 0.0F, 20.0F, 1.0F, this, this.mineBlocks::get);
   private final SliderValue jitter = new SliderValue("Rotation Jitter", 0.0F, 0.0F, 2.0F, 0.1F, this);

   private final ClickScheduler scheduler = new ClickScheduler();
   private int tick;
   private int lastBreakTick = Integer.MIN_VALUE / 2;
   private boolean holdingAttack;
   private String lastTag = "";

   /**
    * The coordinator's in-game smoke test runs in a window that never takes focus and never grabs the mouse, so the
    * activation gate is skipped there; only the test sets this.
    */
   public static boolean testBypassActivation;

   @Override
   public void onEnable() {
      this.scheduler.reset();
      this.lastBreakTick = Integer.MIN_VALUE / 2;
   }

   @Override
   public void onDisable() {
      this.scheduler.reset();
      this.releaseAttack();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      this.tick++;
      this.updateTag();
      if (mc.player == null || mc.level == null || mc.gameMode == null) {
         this.releaseAttack();
         return;
      }
      if (!this.isActive()) {
         this.releaseAttack();
         return;
      }
      if (this.pauseOnUse.get() && mc.player.isUsingItem()) {
         this.releaseAttack();
         return;
      }

      if (this.mineBlocks.get() && this.crosshairBlock() != null) {
         this.mine();
         return;
      }
      this.releaseAttack();
      if (this.tick - this.lastBreakTick <= this.breakDelay.getValue().intValue()) {
         return;
      }
      if (mc.missTime > 0) {
         // vanilla drops a click while its miss cooldown runs, so queueing one here would only be consumed unused
         return;
      }
      if (this.attackCooldown.get() && mc.hitResult instanceof EntityHitResult && !this.cooldownReady()) {
         return;
      }
      this.click();
   }

   /**
    * Queues this tick's clicks and returns how many. {@code KeyMapping.click} only increments the vanilla click count;
    * {@code Minecraft.handleKeybinds} drains it with {@code startAttack()} later in the same tick.
    */
   public int click() {
      int clicks = this.scheduler.next(
         Math.max(1, (int)this.cps.getLow()),
         Math.max(1, (int)this.cps.getHigh()),
         this.technique(),
         this.humanize.get()
      );
      for (int i = 0; i < clicks; i++) {
         KeyMapping.click(mc.options.keyAttack.key);
      }
      if (clicks > 0 && this.jitter.getValue() > 0.0F) {
         this.applyJitter();
      }
      return clicks;
   }

   @EventTarget
   public void onPacket(PacketEvent event) {
      // a finished block records when the clicker may resume, so the next swing does not eat the fresh destroy delay
      if (event.getState() == PacketEvent.State.OUTGOING
         && event.getPacket() instanceof ServerboundPlayerActionPacket action
         && action.getAction() == ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK) {
         this.lastBreakTick = this.tick;
      }
   }

   /** Crosshair, screens, gamemode, item and the physical hold the user configured. */
   private boolean isActive() {
      if (mc.player.isSpectator() || !mc.player.isAlive() || mc.gui.screen() != null || mc.gui.overlay() != null) {
         return false;
      }
      if (!testBypassActivation && (!mc.isWindowActive() || !mc.mouseHandler.isMouseGrabbed())) {
         return false;
      }
      if (this.weaponOnly.get()) {
         ItemStack held = mc.player.getMainHandItem();
         if (!InventoryUtil.isSword(held) && !InventoryUtil.isAxe(held) && !held.is(Items.TRIDENT) && !held.is(Items.MACE)) {
            return false;
         }
      }
      return !this.requireHold.get() || Keys.isPhysicallyDown(mc.options.keyAttack);
   }

   /** The block under the crosshair that is actually breakable by holding the attack key, or null. */
   private BlockHitResult crosshairBlock() {
      if (!(mc.hitResult instanceof BlockHitResult hit) || mc.player.isHandsBusy()) {
         return null;
      }
      return mc.level.getBlockState(hit.getBlockPos()).isAir() ? null : hit;
   }

   private void mine() {
      // vanilla accumulates destroy progress in continueAttack only while keyAttack is down
      this.holdAttack();
      if (this.jitter.getValue() > 0.0F && this.tick % 4 == 0) {
         this.applyJitter();
      }
   }

   private boolean cooldownReady() {
      return !PlayerUtil.hasCooldown() || PlayerUtil.attackCooldownProgress() >= this.cooldownCharge.getValue();
   }

   private ClickScheduler.Technique technique() {
      String mode = this.technique.getValue();
      for (ClickScheduler.Technique candidate : ClickScheduler.Technique.values()) {
         if (candidate.label.equals(mode)) {
            return candidate;
         }
      }
      return ClickScheduler.Technique.STABILIZED;
   }

   private void applyJitter() {
      float amount = this.jitter.getValue();
      float yaw = (float)MathUtil.getRandom(-amount, amount);
      float pitch = (float)MathUtil.getRandom(-amount * 0.45, amount * 0.45);
      mc.player.setYRot(mc.player.getYRot() + yaw);
      mc.player.setXRot(Mth.clamp(mc.player.getXRot() + pitch, -90.0F, 90.0F));
   }

   /**
    * Holds the attack key by hand. With Attack in its Toggle mode a press flips the state instead of setting it, so the
    * key is only flipped here, and only when it was not already down.
    */
   private void holdAttack() {
      if (!mc.options.keyAttack.isDown()) {
         mc.options.keyAttack.setDown(true);
         this.holdingAttack = true;
      }
   }

   /** Only undoes a hold this module started, and leaves a button the user is still holding down. */
   private void releaseAttack() {
      if (!this.holdingAttack) {
         return;
      }
      this.holdingAttack = false;
      if (mc.options.toggleAttack().get()) {
         if (mc.options.keyAttack.isDown()) {
            mc.options.keyAttack.setDown(true);
         }
      } else {
         mc.options.keyAttack.setDown(Keys.isPhysicallyDown(mc.options.keyAttack));
      }
   }

   private void updateTag() {
      String tag = this.technique.getValue();
      if (!tag.equals(this.lastTag)) {
         this.lastTag = tag;
         this.setTag(tag);
      }
   }
}
