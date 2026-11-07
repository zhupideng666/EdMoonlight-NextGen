package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSectionBlocksUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerData;
import wtf.moonlight.module.impl.misc.hackerdetector.PlayerUtil;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.AngleCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.AutoBlockCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.AutoClickerCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.FlyCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.KillAuraCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.LegitScaffoldCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.MotionCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.NoFallCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.NoSlowCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.OmniSprintCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.ReachCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.ScaffoldCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.VelocityCheck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.TimerUtil;

@ModuleInfo(
   name = "HackerDetector",
   category = Categor.Misc
)
public class HackerDetector extends Module {
   private static final String[] TEMPLATES = new String[]{
      "{name}是外挂，拿着个刀一直追着我砍",
      "{name}包是挂，不然我怎么可能打不过",
      "{name}绝对是挂，居然敢还手",
      "{name}不是挂？他居然能打赢我",
      "{name}肯定开了，我都没摸到他",
      "{name}铁开子，我打他半天他都不死",
      "{name}是外挂，{action}",
      "{name}包是挂，{action}",
      "{name}肯定开了，{action}",
      "{name}不是挂？{action}",
      "{name}铁开子，{action}",
      "{name}不是挂我吃，{action}"
   };
   private static final Map<String, String[]> ACTIONS = new HashMap<>();

   static {
      ACTIONS.put("Angle", new String[]{"背对着我都能打到", "我在他后面他都知道"});
      ACTIONS.put("Auto Block", new String[]{"一边砍我一边格挡", "刀都抡出残影了还在防"});
      ACTIONS.put("Legit Scaffold", new String[]{"搭个路手速快得离谱", "一边搭路一边还能转头看我"});
      ACTIONS.put("Invalid motion", new String[]{"一眨眼人就跑没影了", "这腿是装了马达吧"});
      ACTIONS.put("No Fall", new String[]{"这么高跳下来跟没事人一样", "摔地上连血都不掉"});
      ACTIONS.put("No Slow", new String[]{"吃着东西还能跑这么快", "举着盾都不影响他追我"});
      ACTIONS.put("Scaffold", new String[]{"搭个路都不带停的", "一边跑一边往脚下放方块"});
      ACTIONS.put("Velocity", new String[]{"我打他一下他动都不动", "怎么打都纹丝不动", "击退被他吃了"});
      ACTIONS.put("Omni Sprint", new String[]{"倒着跑都比我快", "横着走都不带减速的"});
      ACTIONS.put("Reach", new String[]{"隔着老远都能砍到我", "手比刀还长"});
      ACTIONS.put("Kill Aura", new String[]{"看都不看就能打到人", "一刀砍好几个"});
      ACTIONS.put("Auto Clicker", new String[]{"点击稳得跟机器一样", "手速快得不像人"});
      ACTIONS.put("Fly", new String[]{"在天上飘着不下来", "会飞了"});
   }

   public final MultiBoolValue options = new MultiBoolValue(
      "Detects",
      Arrays.asList(
         new BoolValue("Angle", false),
         new BoolValue("Auto Block", false),
         new BoolValue("Legit Scaffold", false),
         new BoolValue("Invalid motion", false),
         new BoolValue("No Fall", false),
         new BoolValue("No Slow", false),
         new BoolValue("Scaffold", false),
         new BoolValue("Velocity", false),
         new BoolValue("Omni Sprint", false),
         new BoolValue("Reach", false),
         new BoolValue("Kill Aura", false),
         new BoolValue("Auto Clicker", false),
         new BoolValue("Fly", false)
      ),
      this
   );
   public final BoolValue selfCheck = new BoolValue("Self", false, this);
   public final BoolValue autoMessage = new BoolValue("Auto Message", false, this);
   public final SliderValue messageDelay = new SliderValue("Message Delay", 5.0F, 1.0F, 60.0F, 1.0F, this, this.autoMessage::get);
   public final SliderValue minVL = new SliderValue("Min VL", 3.0F, 1.0F, 20.0F, 1.0F, this, this.autoMessage::get);
   private final Set<String> hackers = new HashSet<>();
   private final ArrayList<Check> checks = new ArrayList<>();
   private final Map<Integer, PlayerData> data = new HashMap<>();
   private final Map<Integer, Integer> selfAttacks = new HashMap<>();
   private final Map<Integer, Integer> pendingHurts = new HashMap<>();
   private final ArrayList<PendingHit> pendingHits = new ArrayList<>();
   private final ArrayList<BlockPos> pendingPlaces = new ArrayList<>();
   private final TimerUtil messageTimer = new TimerUtil();
   private Level lastWorld;
   private int tick;
   private int lastExplosionTick = -1000;
   private double explosionX;
   private double explosionY;
   private double explosionZ;
   /** 本服是否真的有摔落伤害/击退（见过一次正常的才开始判，防止关伤害的服误判）。 */
   public boolean fallDamageObserved;
   public boolean fallDamageDisabled;
   public boolean knockbackObserved;

   public HackerDetector() {
      this.addChecks(
         new AngleCheck(),
         new AutoBlockCheck(),
         new LegitScaffoldCheck(),
         new MotionCheck(),
         new NoFallCheck(),
         new NoSlowCheck(),
         new ScaffoldCheck(),
         new VelocityCheck(),
         new OmniSprintCheck(),
         new ReachCheck(),
         new KillAuraCheck(),
         new AutoClickerCheck(),
         new FlyCheck()
      );
   }

   public int tick() {
      return this.tick;
   }

   @EventTarget
   public final void onPacket(PacketEvent event) {
      if (mc.level == null || mc.player == null) {
         return;
      }

      Packet<?> packet = event.getPacket();
      if (event.getState() == PacketEvent.State.OUTGOING) {
         if (packet instanceof ServerboundAttackPacket use) {
            int id = use.entityId();
            this.runMain(() -> this.selfAttacks.put(id, this.tick + 1));
         } else if (packet instanceof ServerboundMovePlayerPacket move) {
            boolean rotating = move.hasRotation();
            float yaw = move.getYRot(mc.player.getYRot());
            float pitch = move.getXRot(mc.player.getXRot());
            boolean ground = move.isOnGround();
            this.runMain(() -> {
               PlayerData self = this.data.get(mc.player.getId());
               if (self != null) {
                  self.serverGround = ground;
                  if (rotating) {
                     self.serverYaw = yaw;
                     self.serverPitch = pitch;
                     self.hasServerRotation = true;
                  }
               }
            });
         }

         return;
      }

      // 收包事件在 netty 线程，数据包本身随后才被排进主线程。这里同样排进主线程，
      // 保证读到的是该包生效前的世界（方块旧状态）且不并发访问实体列表。
      if (packet instanceof ClientboundMoveEntityPacket move) {
         boolean ground = move.isOnGround();
         boolean rot = move.hasRotation();
         float yaw = move.getYRot();
         float pitch = move.getXRot();
         this.runMain(() -> {
            Entity entity = move.getEntity(mc.level);
            if (entity != null) {
               this.onServerMove(entity.getId(), ground, rot, yaw, pitch, false);
            }
         });
      } else if (packet instanceof ClientboundTeleportEntityPacket teleport) {
         int id = teleport.id();
         boolean ground = teleport.onGround();
         this.runMain(() -> {
            PlayerData d = this.data.get(id);
            if (d != null) {
               PositionMoveRotation absolute = PositionMoveRotation.calculateAbsolute(
                  PositionMoveRotation.of(d.player), teleport.change(), teleport.relatives()
               );
               this.onServerMove(id, ground, true, absolute.yRot(), absolute.xRot(), true);
            }
         });
      } else if (packet instanceof ClientboundEntityEventPacket status) {
         if (status.getEventId() == 2) {
            this.runMain(() -> {
               Entity entity = status.getEntity(mc.level);
               if (entity != null) {
                  this.pendingHurts.putIfAbsent(entity.getId(), this.tick + 1);
               }
            });
         }
      } else if (packet instanceof ClientboundAnimatePacket animation) {
         if (animation.getAction() == ClientboundAnimatePacket.SWING_MAIN_HAND) {
            int id = animation.getId();
            long now = System.currentTimeMillis();
            this.runMain(() -> {
               PlayerData d = this.data.get(id);
               if (d != null) {
                  d.lastSwingTick = this.tick + 1;
                  d.swingTimes.addLast(now);

                  for (Check check : this.checks) {
                     if (this.options.isEnabled(check.getName())) {
                        check.onSwing(d);
                     }
                  }
               }
            });
         }
      } else if (packet instanceof ClientboundSetEntityMotionPacket motion) {
         int id = motion.id();
         this.runMain(() -> {
            PlayerData d = this.data.get(id);
            if (d != null) {
               d.lastVelocityTick = this.tick + 1;
            }
         });
      } else if (packet instanceof ClientboundExplodePacket explosion) {
         Vec3 center = explosion.center();
         this.runMain(() -> {
            this.lastExplosionTick = this.tick + 1;
            this.explosionX = center.x;
            this.explosionY = center.y;
            this.explosionZ = center.z;
         });
      } else if (packet instanceof ClientboundBlockDestructionPacket destruction) {
         int id = destruction.getId();
         this.runMain(() -> {
            PlayerData d = this.data.get(id);
            if (d != null) {
               d.lastBreakTick = this.tick + 1;
            }
         });
      } else if (packet instanceof ClientboundBlockUpdatePacket update) {
         BlockPos pos = update.getPos();
         BlockState state = update.getBlockState();
         this.runMain(() -> this.onBlockChange(pos, state));
      } else if (packet instanceof ClientboundSectionBlocksUpdatePacket updates) {
         ArrayList<BlockUpdate> changes = new ArrayList<>();
         updates.runUpdates((pos, state) -> changes.add(new BlockUpdate(pos.immutable(), state)));
         // 一次改很多块的是结构/小游戏机制（起床战争速建塔等），不是玩家放的
         if (changes.size() > 4) {
            return;
         }

         this.runMain(() -> {
            for (BlockUpdate change : changes) {
               this.onBlockChange(change.pos(), change.state());
            }
         });
      }
   }

   private void runMain(Runnable task) {
      if (mc.isSameThread()) {
         task.run();
      } else {
         mc.execute(() -> {
            if (mc.level != null && mc.level == this.lastWorld) {
               task.run();
            }
         });
      }
   }

   private void onServerMove(int id, boolean ground, boolean rot, float yaw, float pitch, boolean teleport) {
      PlayerData d = this.data.get(id);
      if (d == null) {
         return;
      }

      d.serverGround = ground;
      if (rot) {
         d.serverYaw = yaw;
         d.serverPitch = pitch;
         d.hasServerRotation = true;
         // 服务端（任何版本）都会把 pitch 夹到 ±90
         if (pitch > 90.0F || pitch < -90.0F) {
            d.state("badPitch", pitch);
         }
      }

      if (teleport) {
         d.lastTeleportTick = this.tick + 1;
      }
   }

   private void onBlockChange(BlockPos pos, BlockState newState) {
      if (mc.level == null || !mc.level.isLoaded(pos)) {
         return;
      }

      BlockState oldState = mc.level.getBlockState(pos);
      if ((oldState.isAir() || oldState.canBeReplaced()) && newState.isSolid() && newState.blocksMotion() && !newState.canBeReplaced()) {
         this.pendingPlaces.add(pos);
      }
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      if (mc.level == null || mc.player == null) {
         return;
      }

      if (mc.level != this.lastWorld) {
         this.lastWorld = mc.level;
         this.resetState();
      }

      this.tick++;
      for (Player player : mc.level.players()) {
         PlayerData d = this.data.get(player.getId());
         if (d == null || d.player != player) {
            d = new PlayerData(player);
            this.data.put(player.getId(), d);
         }

         this.sample(d);
      }

      this.data.values().removeIf(d -> mc.level.getEntity(d.entityId) != d.player || !d.player.isAlive());

      for (BlockPos pos : this.pendingPlaces) {
         this.attributePlace(pos);
      }

      this.pendingPlaces.clear();
      this.attributeHurts();
      Iterator<PendingHit> it = this.pendingHits.iterator();

      while (it.hasNext()) {
         PendingHit hit = it.next();
         if (this.tick >= hit.info.tick + 3) {
            it.remove();
            if (mc.level.getEntity(hit.victim.entityId) == hit.victim.player) {
               for (Check check : this.checks) {
                  if (this.options.isEnabled(check.getName())) {
                     check.onHit(hit.attacker, hit.victim, hit.info);
                  }
               }
            }
         }
      }

      for (PlayerData d : this.data.values()) {
         for (Check check : this.checks) {
            if (this.options.isEnabled(check.getName())) {
               check.onTick(d);
            }
         }
      }
   }

   private void sample(PlayerData d) {
      Player p = d.player;
      PlayerData.Sample prev = d.latest();
      PlayerData.Sample s = new PlayerData.Sample();
      s.tick = this.tick;
      if (p == mc.player) {
         s.x = p.getX();
         s.y = p.getY();
         s.z = p.getZ();
         s.yaw = d.hasServerRotation ? d.serverYaw : p.getYRot();
         s.pitch = d.hasServerRotation ? d.serverPitch : p.getXRot();
      } else {
         Vec3 serverPos = PositionMoveRotation.of(p).position();
         s.x = serverPos.x;
         s.y = serverPos.y;
         s.z = serverPos.z;
         s.yaw = d.hasServerRotation ? d.serverYaw : p.getYRot();
         s.pitch = d.hasServerRotation ? d.serverPitch : p.getXRot();
      }

      s.ground = d.serverGround;
      s.moved = prev == null || prev.x != s.x || prev.y != s.y || prev.z != s.z;
      s.sneaking = p.isShiftKeyDown();
      s.sprinting = p.isSprinting();
      s.using = p.isUsingItem();
      s.riding = p.isPassenger() || p.getVehicle() != null;
      // 0x80 = 1.9+ 鞘翅滑翔（Via 映射后可能保留也可能被清掉，另有启发式兜底）
      s.gliding = p.isFallFlying();
      s.potion = !p.getActiveEffects().isEmpty();
      PlayerUtil.scanEnvironment(mc.level, s);
      // 1.13+ 的游泳姿态与 0x10 位冲突，泡在水里时不把它当成"使用物品"
      s.swimming = s.liquid && s.sprinting;
      if (s.liquid) {
         s.using = false;
      }

      if (prev != null && Math.abs(s.x - prev.x) + Math.abs(s.y - prev.y) + Math.abs(s.z - prev.z) > 4.0) {
         d.lastTeleportTick = this.tick;
      }

      if (this.lastExplosionTick >= this.tick - 1 && p.distanceToSqr(this.explosionX, this.explosionY, this.explosionZ) < 100.0) {
         d.lastVelocityTick = this.tick;
      }

      if (s.ice) {
         d.lastIceTick = this.tick;
      }

      if (s.liquid || s.web) {
         d.lastLiquidTick = this.tick;
      }

      if (s.climb) {
         d.lastClimbTick = this.tick;
      }

      if (s.riding) {
         d.lastRidingTick = this.tick;
      }

      if (s.gliding) {
         d.lastGlideTick = this.tick;
      }

      if (prev != null && s.sneaking && !prev.sneaking) {
         d.sneakEdges.addLast(this.tick);
      }

      while (!d.sneakEdges.isEmpty() && d.sneakEdges.peekFirst() < this.tick - 80) {
         d.sneakEdges.pollFirst();
      }

      long now = System.currentTimeMillis();
      while (!d.swingTimes.isEmpty() && now - d.swingTimes.peekFirst() > 3000L) {
         d.swingTimes.pollFirst();
      }

      // 摔落：记录腾空最高点，落地时算落差
      if (!s.ground) {
         if (Double.isNaN(d.airPeakY) || s.y > d.airPeakY) {
            d.airPeakY = s.y;
         }

         if (s.liquid || s.climb || s.web || s.riding || s.gliding || d.lastTeleportTick >= this.tick - 1) {
            d.airPeakY = s.y;
         }
      } else if (prev != null && !prev.ground && !Double.isNaN(d.airPeakY)) {
         d.landDrop = d.airPeakY - s.y;
         d.landSoft = s.soft || s.liquid || s.web || s.climb;
         d.lastLandTick = this.tick;
         d.airPeakY = Double.NaN;
      } else {
         d.airPeakY = Double.NaN;
      }

      d.push(s);
   }

   /** 方块从空气变成实心：找唯一一个站在它正上方附近的玩家。 */
   private void attributePlace(BlockPos pos) {
      PlayerData placer = null;
      int candidates = 0;

      for (PlayerData d : this.data.values()) {
         PlayerData.Sample s = d.latest();
         if (s == null || d.player == mc.player) {
            continue;
         }

         double dx = Math.abs(s.x - (pos.getX() + 0.5));
         double dz = Math.abs(s.z - (pos.getZ() + 0.5));
         double dy = s.y - (pos.getY() + 1);
         if (dx <= 1.3 && dz <= 1.3 && dy >= -0.6 && dy <= 1.6) {
            candidates++;
            placer = d;
         }
      }

      if (candidates == 1) {
         placer.lastPlaceTick = this.tick;

         for (Check check : this.checks) {
            if (this.options.isEnabled(check.getName())) {
               check.onPlace(placer, pos, this.tick);
            }
         }
      }
   }

   private void attributeHurts() {
      PlayerData self = this.data.get(mc.player.getId());
      Iterator<Map.Entry<Integer, Integer>> it = this.pendingHurts.entrySet().iterator();

      while (it.hasNext()) {
         Map.Entry<Integer, Integer> entry = it.next();
         int hurtTick = entry.getValue();
         // 晚 1 tick 归属：1.9+ 客户端先发攻击后发挥手，挥手可能下一 tick 才到
         if (hurtTick > this.tick - 1) {
            continue;
         }

         it.remove();
         PlayerData victim = this.data.get(entry.getKey());
         if (victim == null) {
            continue;
         }

         victim.lastHurtTick = hurtTick;
         if (hurtTick - victim.lastLandTick <= 4 && victim.landDrop >= 3.5) {
            this.fallDamageObserved = true;
            continue;
         }

         PlayerData attacker = null;
         Integer selfTick = this.selfAttacks.remove(entry.getKey());
         if (selfTick != null && self != null && hurtTick - selfTick <= self.pingTicks() + 4) {
            attacker = self;
         } else {
            int candidates = 0;

            for (PlayerData d : this.data.values()) {
               if (d == victim || d == self || d.latest() == null || victim.latest() == null) {
                  continue;
               }

               PlayerData.Sample a = d.latest();
               PlayerData.Sample v = victim.latest();
               double dist = Math.sqrt((a.x - v.x) * (a.x - v.x) + (a.y - v.y) * (a.y - v.y) + (a.z - v.z) * (a.z - v.z));
               if (Math.abs(hurtTick - d.lastSwingTick) <= 1 && dist < 7.0) {
                  candidates++;
                  attacker = d;
               }
            }

            if (candidates != 1 || !PlayerUtil.meleeItem(attacker.player) || attacker.player.isPassenger() || this.otherDamageSource(victim)) {
               continue;
            }
         }

         PlayerData.Sample before = victim.at(hurtTick - 1);
         boolean sweep = false;
         if (PlayerUtil.modern()) {
            for (PendingHit other : this.pendingHits) {
               if (other.attacker == attacker && Math.abs(other.info.tick - hurtTick) <= 1) {
                  sweep = true;
               }
            }
         }

         this.pendingHits.add(new PendingHit(attacker, victim, new Check.HitInfo(hurtTick, before != null && before.ground, sweep)));
      }

      this.selfAttacks.values().removeIf(t -> this.tick - t > 40);
   }

   /** 受害者附近有怪物/弹射物/着火，伤害不一定来自近战。 */
   private boolean otherDamageSource(PlayerData victim) {
      Player v = victim.player;
      if (v.isOnFire() || victim.lastLiquidTick >= this.tick - 2) {
         return true;
      }

      for (Entity e : mc.level.entitiesForRendering()) {
         if (e instanceof Player || e.distanceToSqr(v) > 36.0) {
            continue;
         }

         if (e instanceof Enemy || e instanceof Projectile || e instanceof FishingHook || e instanceof AbstractHurtingProjectile) {
            return true;
         }
      }

      return false;
   }

   /** 是否对这个玩家出结论（采样/归属对所有人都做，只有出提示时过滤）。 */
   public boolean shouldCheck(PlayerData d) {
      Player player = d.player;
      if (player == mc.player ? !this.selfCheck.get() : false) {
         return false;
      }

      if (player.isDeadOrDying() || player.getHealth() <= 0.0F || PlayerUtil.exemptGameMode(player)) {
         return false;
      }

      if (Client.INSTANCE.getFriendManager().isFriend(player)) {
         return false;
      }

      if (this.isEnabled(AntiBot.class) && this.getModule(AntiBot.class).isBot(player)) {
         return false;
      }

      // 不在 Tab 里且刚生成的多半是 NPC/假人
      return player == mc.player || PlayerUtil.hasTabEntry(player) || player.tickCount > 100;
   }

   @Override
   public void onDisable() {
      this.hackers.clear();
      this.resetState();
   }

   private void resetState() {
      this.data.clear();
      this.selfAttacks.clear();
      this.pendingHurts.clear();
      this.pendingHits.clear();
      this.pendingPlaces.clear();
      this.fallDamageObserved = false;
      this.fallDamageDisabled = false;
      this.knockbackObserved = false;

      for (Check check : this.checks) {
         check.reset();
      }
   }

   public void addChecks(Check... checks) {
      this.checks.addAll(Arrays.asList(checks));
   }

   public void mark(Player ent) {
      this.hackers.add(ent.getGameProfile().name());
   }

   public void trySendMessage(String checkName, String playerName, int vl) {
      if (this.messageTimer.hasTimeElapsed((long)(this.messageDelay.getValue() * 1000.0F))) {
         mc.player.connection.sendChat(this.getAutoMessage(checkName, playerName, vl));
         this.messageTimer.reset();
      }
   }

   public String getAutoMessage(String checkName, String playerName, int vl) {
      String[] actions = ACTIONS.get(checkName);
      String action = actions == null ? checkName : actions[ThreadLocalRandom.current().nextInt(actions.length)];
      return TEMPLATES[ThreadLocalRandom.current().nextInt(TEMPLATES.length)]
         .replace("{name}", playerName)
         .replace("{action}", action);
   }

   public boolean isHacker(Player ent) {
      return this.hackers.contains(ent.getGameProfile().name());
   }

   private record BlockUpdate(BlockPos pos, BlockState state) {
   }

   private static final class PendingHit {
      final PlayerData attacker;
      final PlayerData victim;
      final Check.HitInfo info;

      PendingHit(PlayerData attacker, PlayerData victim, Check.HitInfo info) {
         this.attacker = attacker;
         this.victim = victim;
         this.info = info;
      }
   }
}
