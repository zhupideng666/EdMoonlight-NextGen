package wtf.moonlight.module.impl.combat;

import com.cubk.EventTarget;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.crystal.CrystalDamage;
import wtf.moonlight.module.impl.combat.crystal.CrystalRate;
import wtf.moonlight.module.impl.combat.crystal.KeptCrystals;
import wtf.moonlight.module.impl.combat.crystal.PastKeptCrystal;
import wtf.moonlight.module.impl.combat.crystal.SequencedLevel;
import wtf.moonlight.module.values.impl.SliderValue;

/**
 * Crystal Optimizer.
 *
 * <p><b>Marlow part</b> (等价实现, MIT): a crystal we hit that the hit breaks is hidden
 * right away ("kept") instead of waiting for the server's removal packet, so the next right click places on the
 * obsidian under it and the next left click hits a crystal behind it. Kept crystals are released when the server acks
 * a later block sequence, or after 30 ticks.
 *
 * <p><b>Speed</b>: once the player placed and broke a crystal by hand and then clicks again (left click, crystals in
 * hand, crosshair on a crystal or on obsidian / bedrock), the module tops the place + break rate up to
 * {@code Crystals/s}, evenly spaced. With one base the hard ceiling is one cycle per tick (20/s) and lower with ping. When the ping cannot keep up with that rate
 * (one crystal per place-to-spawn round trip) the schedule follows the ping instead, and the player's own crystal
 * hits that come ahead of the schedule are not sent (the module breaks that crystal on time). About two of the player's click gaps (4-8 ticks) without a click
 * end it; a click within a second resumes it, after that a new manual place + break is needed. It never rotates; it only acts on what the player
 * is looking at, with the vanilla attack / use-item-on calls and a swing for each, after vanilla handled the player's
 * own clicks ({@code handleKeybinds} return). The rate drifts by up to ±1/s
 * and breaks are spread evenly over the second ({@link CrystalRate}); the player's own hits count toward it but are
 * never cancelled. A place on a base is not repeated until its crystal spawned or a ping-based timeout passed.
 *
 * <p>Debug log: {@code -Dedmoonlight.crystalDebug=true} (logger EdCrystal).
 */
@ModuleInfo(
   name = "CrystalOptimizer",
   category = Categor.Combat
)
public class CrystalOptimizer extends Module {
   private static final Logger LOGGER = LogManager.getLogger("EdCrystal");
   private static CrystalOptimizer instance;

  /** place + break cycles per second while the player is crystalling; above 20 = more than one per tick */
   private final SliderValue crystalsPerSecond = new SliderValue("Crystals/s", 12.0F, 1.0F, 40.0F, 1.0F, this);
   private static final int DETECT_WINDOW = 20;

  /** ticks of the player's last crystal clicks (their rhythm decides how long the session lasts without a click) */
   private final int[] hits = new int[5];
   private int hitCount;
   private int interval;

   private final KeptCrystals keptCrystals = new KeptCrystals();
   private final PastKeptCrystal pastKeptCrystal = new PastKeptCrystal(this.keptCrystals);
   private final CrystalRate rate = new CrystalRate();
  /** base block pos -> tick of the place packet, until its crystal spawns or the timeout passes */
   private final Long2IntOpenHashMap pending = new Long2IntOpenHashMap();

   private int tick;
   private int lastManualBreak = Integer.MIN_VALUE / 2;
   private int lastManualPlace = Integer.MIN_VALUE / 2;
  /** tick of the player's last manual break that followed a manual place (one whole cycle by hand) */
   private int lastCycle = Integer.MIN_VALUE / 2;
   private boolean session;
   private boolean acting;
   private boolean placingCrystal;
  /** the tag text last set: recomputing it every tick rebuilds a string and looks the ArrayList module up */
   private String lastTag = "";

   public CrystalOptimizer() {
      instance = this;
   }

  // ---- static entry points for the mixins (Level.getEntities is a hot path: keep the disabled check cheap) ----

   public static CrystalOptimizer active() {
      CrystalOptimizer module = instance;
      return module != null && module.isEnabled() ? module : null;
   }

   public static boolean seeingPast() {
      CrystalOptimizer module = instance;
      return module != null && module.keptCrystals.isSeeingPast();
   }

   public KeptCrystals keptCrystals() {
      return this.keptCrystals;
   }

   public PastKeptCrystal pastKeptCrystal() {
      return this.pastKeptCrystal;
   }

   public boolean keepRender() {
      return false;
   }

   @Override
   public void onEnable() {
      this.reset();
   }

   @Override
   public void onDisable() {
      this.reset();
   }

   private void reset() {
      this.keptCrystals.clear();
      this.pending.clear();
      this.rate.reset();
      this.session = false;
      this.acting = false;
      this.lastManualBreak = Integer.MIN_VALUE / 2;
      this.lastManualPlace = Integer.MIN_VALUE / 2;
      this.lastCycle = Integer.MIN_VALUE / 2;
      this.lastSessionEnd = Integer.MIN_VALUE / 2;
      this.hitCount = 0;
      this.interval = 0;
      this.placingCrystal = false;
      this.lastTag = "";
      this.setTag("");
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.reset();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      this.tick++;
      if (mc.level != null && !mc.isPaused()) {
         this.keptCrystals.ticked();
      }
      this.rate.tick(this.tick);
      this.measureSpawns();
      this.updateSession();
      String limit = this.rate.pingLimited(this.target()) ? " ping " + (int) Math.round(this.rate.pingLimit()) : "";
      String tag = (this.session ? this.rate.lastSecond(this.tick) + "/s" : String.valueOf((int) this.target())) + limit;
      if (!tag.equals(this.lastTag)) {
         this.lastTag = tag;
         this.setTag(tag);
      }
   }

  /** A placed crystal appeared: its place-to-spawn delay sets how fast the ping lets crystals cycle. */
   private void measureSpawns() {
      if (mc.level == null || this.pending.isEmpty()) {
         return;
      }
      int timeout = this.pendingTimeout();
      var it = this.pending.long2IntEntrySet().iterator();
      while (it.hasNext()) {
         var entry = it.next();
  // a place the server never answered (rejected, or lost to a setback): drop it without a sample, or the next
  // crystal on that base seconds later would read as a huge spawn delay and throttle everything to 1/s
         if (this.tick - entry.getIntValue() > timeout) {
            it.remove();
            continue;
         }
         BlockPos above = BlockPos.of(entry.getLongKey()).above();
         AABB box = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0);
         if (!mc.level.getEntitiesOfClass(EndCrystal.class, box, crystal -> !this.keptCrystals.isHidden(crystal)).isEmpty()) {
            this.rate.spawned(this.tick - entry.getIntValue());
            it.remove();
         }
      }
   }

   private int sessionStart;
   private int lastSessionEnd = Integer.MIN_VALUE / 2;
   private int sessionBreaks;
   private int sessionOurs;
   private int sessionBlocked;

  /** One info line per session in latest.log: enough to tell from a user's log what the module did and why. */
   private void summary(String reason) {
      int ticks = Math.max(1, this.tick - this.sessionStart);
      LOGGER.info("[Crystal] session {} after {} ticks (your clicks every {} ticks, stops {} ticks after the last): {} breaks "
            + "({} by the module, {} of yours held back), {}/s, set {}/s, place-to-spawn {} ticks -> ping limit {}/s",
         reason, ticks, this.rhythm(), this.holdTicks(), this.sessionBreaks, this.sessionOurs, this.sessionBlocked,
         String.format("%.1f", this.sessionBreaks * 20.0 / ticks), (int) this.target(),
         String.format("%.1f", this.rate.spawnDelay()),
         this.rate.pingLimit() == Double.MAX_VALUE ? "-" : String.format("%.1f", this.rate.pingLimit()));
   }

   private float target() {
      return this.crystalsPerSecond.getValue();
   }

  /** 1 per tick up to 20/s; above that as many per tick as the target needs (plus the ±1 drift) */
   private int perTick() {
      return Math.max(1, (int) Math.ceil((this.target() + 1.0F) / 20.0F));
   }

   private void updateSession() {
      if (mc.player == null || mc.level == null) {
         this.session = false;
         return;
      }
      if (this.crystalHand() == null) {
         if (this.session) {
            this.summary("no crystal in hand");
         }
         this.session = false;
         return;
      }
      boolean wasActive = this.session;
      int sinceHit = this.tick - this.lastHit();
      if (this.session) {
  // keeps going while the player keeps clicking: about two of their click gaps (4-8 ticks) without a click ends it
         this.session = this.hitCount > 0 && sinceHit <= this.holdTicks();
      } else if (this.tick - this.lastSessionEnd <= DETECT_WINDOW && this.lastHit() > this.lastSessionEnd && sinceHit <= 1) {
  // a short pause in the clicking (under a second): the next click resumes without a new manual cycle
         this.session = true;
      } else {
  // starts only once the player did one whole cycle by hand (placed a crystal, then broke one) and then clicks
  // again: a single place + break on its own does nothing
  // (with right click held, vanilla places the next crystal right after the break, so "the break is the
  // latest action" is never true: the cycle is remembered at the break instead)
         boolean cycle = this.tick - this.lastCycle <= DETECT_WINDOW;
         this.session = cycle && this.lastHit() > this.lastCycle && sinceHit <= 1;
      }

      if (wasActive != this.session) {
         if (this.session) {
            this.sessionStart = this.tick;
            this.sessionBreaks = 0;
            this.sessionOurs = 0;
            this.sessionBlocked = 0;
         } else {
            this.lastSessionEnd = this.tick;
            this.summary("end");
         }
         this.log(this.session ? "session start" : "session end");
      }
   }

   private int lastHit() {
      return this.hitCount == 0 ? Integer.MIN_VALUE / 2 : this.hits[(this.hitCount - 1) % this.hits.length];
   }

  /**
  * A left click by the player ({@code startAttack} head) while holding crystals. It counts as trying to break a
  * crystal when the crosshair is on a crystal (kept ones included) or on obsidian / bedrock, where the crystal has
  * not spawned yet: with ping most spam clicks land there.
  */
   public void onAttackClick() {
      if (mc.player == null || mc.level == null || this.crystalHand() == null) {
         return;
      }
      HitResult hit = mc.hitResult;
      boolean onCrystal = hit instanceof EntityHitResult entityHit && entityHit.getEntity() instanceof EndCrystal;
      boolean onBase = hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK
         && PastKeptCrystal.isCrystalBlock(mc.level, blockHit.getBlockPos());
      if (onCrystal || onBase) {
         this.log("click " + (onCrystal ? "crystal" : "base") + " keyDown=" + mc.options.keyAttack.isDown());
         this.onManualCrystalHit();
      }
   }

  /** One crystal click by the player: re-estimates their rhythm (median of the last gaps). */
   public void onManualCrystalHit() {
      if (this.acting) {
         return;
      }
      int window = DETECT_WINDOW;
      int last = this.lastHit();
      if (this.tick == last) {
         return;
      }
      if (this.tick - last > window) {
         this.hitCount = 0;
         this.interval = 0;
      }
      this.hits[this.hitCount % this.hits.length] = this.tick;
      this.hitCount++;
      int n = Math.min(this.hitCount, this.hits.length);
      if (n >= 2) {
         int[] gaps = new int[n - 1];
         for (int i = 0; i < n - 1; i++) {
            int a = this.hits[(this.hitCount - n + i) % this.hits.length];
            int b = this.hits[(this.hitCount - n + i + 1) % this.hits.length];
            gaps[i] = b - a;
         }
         java.util.Arrays.sort(gaps);
         this.interval = Math.clamp(gaps[gaps.length / 2], 1, window);
      }
   }

   private int rhythm() {
      return this.interval > 0 ? this.interval : 4;
   }

  /** how long the module may keep acting after the player's last click */
   private int holdTicks() {
      return Math.clamp(this.rhythm() * 2, 4, 8);
   }


   private InteractionHand crystalHand() {
      if (PastKeptCrystal.isCrystal(mc.player.getMainHandItem())) {
         return InteractionHand.MAIN_HAND;
      }
      return PastKeptCrystal.isCrystal(mc.player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
   }

  // ---- top up (Minecraft.handleKeybinds return) ----

   public void afterKeybinds() {
      if (!this.session || mc.player == null || mc.level == null || mc.gameMode == null || mc.gui.screen() != null) {
         return;
      }
      if (mc.player.isSpectator() || mc.player.isUsingItem() || mc.player.isHandsBusy() || mc.gameMode.isDestroying()) {
         return;
      }
      int perTick = this.perTick();
      float target = this.target();
      HitResult hit = this.pastKeptCrystal.pickPast(mc);
  // break whatever crystal is there, as far as the rate allows (the session already ends 2-6 ticks after the
  // player's last click)
      for (int i = 0; i < perTick; i++) {
         if (!(hit instanceof EntityHitResult entityHit) || !(entityHit.getEntity() instanceof EndCrystal crystal)
            || !this.breakCrystal(crystal, target, perTick)) {
            break;
         }
         hit = this.pastKeptCrystal.pickPast(mc);
      }
  // place: keep a crystal on the base so the next hit (the player's or ours) has something to break.
  // The placed crystal only exists after the server's spawn packet.
      if (hit instanceof BlockHitResult blockHit && blockHit.getType() == HitResult.Type.BLOCK) {
         this.placeCrystal(blockHit);
      }
   }

   private boolean breakCrystal(EndCrystal crystal, float target, int perTick) {
      if (!this.rate.canBreak(this.tick) || !CrystalDamage.breaksCrystal(mc.player)
         || !mc.level.getWorldBorder().isWithinBounds(crystal.blockPosition())) {
         return false;
      }
      this.acting = true;
      try {
         mc.gameMode.attack(mc.player, crystal);
         mc.player.swing(InteractionHand.MAIN_HAND);
      } finally {
         this.acting = false;
      }
      this.log("break id=" + crystal.getId() + " rate=" + this.rate.lastSecond(this.tick) + "/s spawnDelay="
         + String.format("%.1f", this.rate.spawnDelay()));
  // the hit was cancelled (AttackEvent, IRC friend, ...) if the crystal is still visible: stop instead of looping on it
      return this.keptCrystals.isHidden(crystal);
   }

   private boolean placeCrystal(BlockHitResult hit) {
      InteractionHand hand = this.crystalHand();
      BlockPos pos = hit.getBlockPos();
      if (hand == null || !PastKeptCrystal.isBase(mc.level, pos) || this.isPending(pos) || this.obstructed(pos)) {
         return false;
      }
      this.acting = true;
      InteractionResult result;
      try {
         result = mc.gameMode.useItemOn(mc.player, hand, hit);
         if (result instanceof InteractionResult.Success success && success.swingSource() == InteractionResult.SwingSource.CLIENT) {
            mc.player.swing(hand);
         }
      } finally {
         this.acting = false;
      }
      this.pending.put(pos.asLong(), this.tick);
      this.log("place " + pos.toShortString() + " " + hand + " -> " + result);
      return true;
   }

   private boolean obstructed(BlockPos base) {
      BlockPos above = base.above();
      AABB box = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0);
      return !this.keptCrystals.withoutHidden(mc.level.getEntities((Entity) null, box)).isEmpty();
   }

   private boolean isPending(BlockPos base) {
      long key = base.asLong();
      if (!this.pending.containsKey(key)) {
         return false;
      }
      int placedAt = this.pending.get(key);
      BlockPos above = base.above();
      AABB box = new AABB(above.getX(), above.getY(), above.getZ(), above.getX() + 1.0, above.getY() + 2.0, above.getZ() + 1.0);
  // a kept crystal there is the one we just broke, not the one this place spawns
      boolean spawned = !mc.level.getEntitiesOfClass(EndCrystal.class, box, crystal -> !this.keptCrystals.isHidden(crystal)).isEmpty();
      if (spawned && this.tick - placedAt <= this.pendingTimeout()) {
         this.rate.spawned(this.tick - placedAt);
      }
      if (spawned || this.tick - placedAt > this.pendingTimeout()) {
         this.pending.remove(key);
         return false;
      }
      return true;
   }

  /** Round trip plus a few ticks of server slack: past this the place was lost (or rejected) and may be retried. */
   private int pendingTimeout() {
      int ping = 100;
      if (mc.getConnection() != null && mc.player != null) {
         PlayerInfo info = mc.getConnection().getPlayerInfo(mc.player.getUUID());
         if (info != null && info.getLatency() > 0) {
            ping = info.getLatency();
         }
      }
      return Math.clamp((ping + 49) / 50 + 3, 3, 20);
   }

  // ---- MultiPlayerGameMode hooks ----

  /** After {@code Player.attack} on a crystal (manual or ours). */
   public void onCrystalAttacked(EndCrystal crystal) {
      if (mc.player == null || mc.level == null) {
         return;
      }
      if (!mc.level.getWorldBorder().isWithinBounds(crystal.blockPosition()) || !CrystalDamage.breaksCrystal(mc.player)) {
         return;
      }
      if (this.keptCrystals.keep(crystal, ((SequencedLevel) mc.level).ed$blockSequence())) {
  // the place on this base resolved: the next one may go out right away
         this.pending.remove(crystal.blockPosition().below().asLong());
         this.rate.record(this.tick, this.target());
         if (this.session) {
            this.sessionBreaks++;
            if (this.acting) {
               this.sessionOurs++;
            }
         }
         if (!this.acting) {
            if (this.tick - this.lastManualPlace <= DETECT_WINDOW && this.lastManualPlace < this.tick) {
               this.lastCycle = this.tick;
            }
            this.lastManualBreak = this.tick;
            this.log("manual break id=" + crystal.getId());
         }
      }
   }

  /**
  * {@code startDestroyBlock} / {@code continueDestroyBlock} head: with crystals in the main hand a click on obsidian
  * or bedrock is a crystal click that came before the crystal spawned, not mining. Mining it would also block the
  * next place (vanilla skips use-item while destroying).
  */
   public boolean blockBaseMining(BlockPos pos) {
      return mc.player != null && mc.level != null && PastKeptCrystal.isCrystal(mc.player.getMainHandItem())
         && PastKeptCrystal.isCrystalBlock(mc.level, pos);
   }

  /**
  * {@code attack} head on a crystal by the player during a session: a hit ahead of the even schedule (including
  * every hit while Crystals/s is above what the ping allows) is not sent; the module breaks that crystal on time.
  */
   public boolean blockManualHit() {
      if (this.acting || !this.session || this.rate.canBreak(this.tick)) {
         return false;
      }
      this.sessionBlocked++;
      this.log("intercept manual hit, period " + String.format("%.2f", this.rate.period(this.target())) + " ticks");
      return true;
   }

  /** {@code useItemOn} head: true cancels it (a duplicate crystal place on a base whose crystal is on its way). */
   public boolean blockUseItemOn(InteractionHand hand, BlockHitResult hit) {
      this.placingCrystal = mc.player != null && PastKeptCrystal.isCrystal(mc.player.getItemInHand(hand));
      if (this.acting || !this.placingCrystal || !this.session || mc.level == null) {
         return false;
      }
      if (this.isPending(hit.getBlockPos())) {
         this.log("drop duplicate manual place " + hit.getBlockPos().toShortString());
         return true;
      }
      return false;
   }

  /** {@code useItemOn} return. */
   public void onUseItemOn(InteractionHand hand, BlockHitResult hit, InteractionResult result) {
      if (!this.placingCrystal || this.acting || !(result instanceof InteractionResult.Success)) {
         return;
      }
      this.placingCrystal = false;
      this.lastManualPlace = this.tick;
      this.log("manual place " + hit.getBlockPos().toShortString());
      this.pending.put(hit.getBlockPos().asLong(), this.tick);
   }

   private void log(String message) {
      if (Boolean.getBoolean("edmoonlight.crystalDebug")) {
         LOGGER.info("[Crystal] t={} {}", this.tick, message);
      }
   }
}
