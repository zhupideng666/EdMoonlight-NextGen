package wtf.moonlight.script;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector2f;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.PlayerUtil;
import wtf.moonlight.util.player.RaytraceUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * combat.*：瞄准、转头、射线、目标选择、攻击冷却、暴击判断、KillAura 目标。
 * 角度都是度；{yaw, pitch} 对象；距离按碰撞箱（和服务器的攻击距离判断一样，眼睛到箱子最近点）。
 */
final class ScriptCombatLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptCombatLib() {
   }

   private static LocalPlayer p() {
      LocalPlayer p = mc.player;
      if (p == null) {
         throw Js.error("not in game");
      }

      return p;
   }

   private static Scriptable rot(float yaw, float pitch) {
      Scriptable t = Js.obj();
      Js.set(t, "yaw", (double)yaw);
      Js.set(t, "pitch", (double)pitch);
      return t;
   }

   private static Scriptable vec(Vec3 v) {
      if (v == null) {
         return null;
      }

      Scriptable t = Js.obj();
      Js.set(t, "x", v.x);
      Js.set(t, "y", v.y);
      Js.set(t, "z", v.z);
      return t;
   }

   /** 参数里的旋转：{yaw, pitch}、[yaw, pitch] 或 (yaw, pitch) 两个数。i 是起始参数位置；返回 null = 没给。 */
   static float[] rotArg(Args a, int i) {
      if (a.isNum(i)) {
         return new float[]{a.f(i, 0), a.f(i + 1, 0)};
      }

      Object v = a.arg(i);
      if (Js.isNil(v)) {
         return null;
      }

      if (Js.isArr(v)) {
         List<Object> l = Js.list(v);
         return new float[]{(float)Js.num(l.get(0)), (float)Js.num(l.get(1))};
      }

      if (Js.isObj(v)) {
         return new float[]{Js.f(v, "yaw", 0), Js.f(v, "pitch", 0)};
      }

      throw Js.error("rotation expected ({yaw, pitch} or [yaw, pitch]), got " + Js.typeName(v));
   }

   /** 参数里的点：entity（用碰撞箱上离眼睛最近的点）、{x, y, z}、[x, y, z] 或 (x, y, z)。 */
   private static Vec3 point(Args a, int i, boolean nearest) {
      if (a.isNum(i)) {
         return new Vec3(a.d(i, 0), a.d(i + 1, 0), a.d(i + 2, 0));
      }

      Object v = a.arg(i);
      Object j = Js.java(v);
      if (j instanceof Entity e) {
         return nearest ? RotationUtil.getNearestPointBB(p().getEyePosition(), e.getBoundingBox()) : e.getBoundingBox().getCenter();
      }

      Object raw = j == null ? null : wtf.moonlight.script.raven.Raven.Access.unwrap(j);
      if (raw instanceof Entity e) {
         return nearest ? RotationUtil.getNearestPointBB(p().getEyePosition(), e.getBoundingBox()) : e.getBoundingBox().getCenter();
      }

      if (j instanceof Vec3 vv) {
         return vv;
      }

      if (Js.isArr(v)) {
         List<Object> l = Js.list(v);
         return new Vec3(Js.num(l.get(0)), Js.num(l.get(1)), Js.num(l.get(2)));
      }

      if (Js.isObj(v)) {
         return new Vec3(Js.d(v, "x", 0), Js.d(v, "y", 0), Js.d(v, "z", 0));
      }

      throw Js.error("entity or point expected, got " + Js.typeName(v));
   }

   private static Entity entity(Args a, int i) {
      return a.java(i, Entity.class, "entity");
   }

   /** 从眼睛看向 to 的 {yaw, pitch}（yaw 接在当前 yaw 附近，不会跳 360）。 */
   static float[] anglesTo(Vec3 to) {
      LocalPlayer pl = p();
      Vec3 eye = pl.getEyePosition();
      double dx = to.x - eye.x;
      double dy = to.y - eye.y;
      double dz = to.z - eye.z;
      double dist = Math.sqrt(dx * dx + dz * dz);
      float yaw = (float)(Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
      float pitch = (float)-(Math.atan2(dy, dist) * 180.0 / Math.PI);
      float base = pl.getYRot();
      return new float[]{base + Mth.wrapDegrees(yaw - base), Mth.clamp(pitch, -90.0F, 90.0F)};
   }

   /** 从当前（服务器）朝向转向目标，每次最多 maxYaw / maxPitch 度。 */
   static float[] limit(float[] from, float[] to, float maxYaw, float maxPitch) {
      float dy = Mth.wrapDegrees(to[0] - from[0]);
      float dp = to[1] - from[1];
      dy = Mth.clamp(dy, -maxYaw, maxYaw);
      dp = Mth.clamp(dp, -maxPitch, maxPitch);
      return new float[]{from[0] + dy, Mth.clamp(from[1] + dp, -90.0F, 90.0F)};
   }

   static float[] serverRot() {
      float[] r = RotationUtil.serverRotation;
      LocalPlayer pl = p();
      return r == null || r.length < 2 ? new float[]{pl.getYRot(), pl.getXRot()} : r;
   }

   /** 眼睛到实体碰撞箱的最近距离（服务器的攻击距离就是这么算的）。 */
   static double boxDistance(Entity e) {
      Vec3 eye = p().getEyePosition();
      AABB box = e.getBoundingBox();
      return RotationUtil.getNearestPointBB(eye, box).distanceTo(eye);
   }

   /** 实体在视线左右的夹角（度，0 = 正前方）。 */
   static float fovTo(Entity e, float yaw) {
      float[] r = anglesTo(e.getBoundingBox().getCenter());
      return Math.abs(Mth.wrapDegrees(r[0] - yaw));
   }

   private static boolean visible(Vec3 to) {
      LocalPlayer pl = p();
      Vec3 eye = pl.getEyePosition();
      HitResult r = mc.level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, pl));
      return r.getType() == HitResult.Type.MISS || r.getLocation().distanceToSqr(eye) >= to.distanceToSqr(eye) - 1.0E-4;
   }

   /** 能看见实体的任意一部分（眼睛、中心、脚、离眼睛最近的点）。 */
   static boolean canSee(Entity e) {
      AABB b = e.getBoundingBox();
      Vec3 eye = p().getEyePosition();
      return visible(e.getEyePosition()) || visible(b.getCenter()) || visible(new Vec3(e.getX(), b.minY + 0.1, e.getZ()))
         || visible(RotationUtil.getNearestPointBB(eye, b));
   }

   /** 在当前 Y 速度下这一刻打出去算不算暴击（原版规则：下落中、不在地面 / 梯子 / 水里、没失明、没骑乘、没疾跑之外的限制交给服务器）。 */
   static boolean canCrit() {
      LocalPlayer pl = p();
      return pl.fallDistance > 0.0F && !pl.onGround() && !pl.onClimbable() && !pl.isInWater() && !pl.hasEffect(MobEffects.BLINDNESS)
         && !pl.isPassenger() && pl.getDeltaMovement().y < 0.0;
   }

   static Scriptable create(Script script) {
      Scriptable t = Js.obj();
      // rotationTo(entity | {x,y,z} | x, y, z) -> {yaw, pitch}：看向实体碰撞箱上离眼睛最近的点（实体）或那个点
      Js.def(t, "rotationTo", a -> {
         float[] r = anglesTo(point(a, 1, true));
         return rot(r[0], r[1]);
      });
      // rotationToCenter(entity) / rotationToEyes(entity)
      Js.def(t, "rotationToCenter", a -> {
         float[] r = anglesTo(entity(a, 1).getBoundingBox().getCenter());
         return rot(r[0], r[1]);
      });
      Js.def(t, "rotationToEyes", a -> {
         float[] r = anglesTo(entity(a, 1).getEyePosition());
         return rot(r[0], r[1]);
      });
      // nearestPoint(entity) -> 碰撞箱上离眼睛最近的点 {x, y, z}
      Js.def(t, "nearestPoint", a -> vec(RotationUtil.getNearestPointBB(p().getEyePosition(), entity(a, 1).getBoundingBox())));
      Js.def(t, "bestHitVec", a -> vec(RotationUtil.getBestHitVec(entity(a, 1))));
      // limit(from, to, maxYaw, [maxPitch=maxYaw]) -> 每 tick 最多转这么多度
      Js.def(t, "limit", a -> {
         float[] from = rotArg(a, 1);
         float[] to = rotArg(a, 2);
         float my = a.f(3, 180);
         float[] r = limit(from, to, my, a.f(4, my));
         return rot(r[0], r[1]);
      });
      // smooth(to, [speed 0..1 = 0.5], [from = 服务器朝向]) -> 按比例靠近
      Js.def(t, "smooth", a -> {
         float[] to = rotArg(a, 1);
         float k = Mth.clamp(a.f(2, 0.5F), 0.0F, 1.0F);
         float[] from = a.nil(3) ? serverRot() : rotArg(a, 3);
         float dy = Mth.wrapDegrees(to[0] - from[0]);
         return rot(from[0] + dy * k, Mth.clamp(from[1] + (to[1] - from[1]) * k, -90.0F, 90.0F));
      });
      // gcd(rotation, [prev = 服务器朝向]) -> 按鼠标灵敏度取整（像真鼠标转出来的角度）
      Js.def(t, "gcd", a -> {
         float[] r = rotArg(a, 1);
         float[] prev = a.nil(2) ? serverRot() : rotArg(a, 2);
         float[] g = RotationUtil.applyGCDFix(prev, r);
         return rot(g[0], g[1]);
      });
      // difference(a, b) -> 两个朝向的夹角（度）
      Js.def(t, "difference", a -> (double)RotationUtil.getRotationDifference(rotArg(a, 1), rotArg(a, 2)));
      Js.def(t, "wrap", a -> (double)Mth.wrapDegrees(a.f(1, 0)));
      // rotate(rotation, [correction="silent"|"strict"|"off"], [keepTicks=1])：服务器朝向，不动视角（每 tick 调用）
      Js.defProc(t, "rotate", a -> {
         float[] r = rotArg(a, 1);
         int next = a.isNum(1) ? 3 : 2;
         MovementCorrection c = switch (a.s(next, "silent").toLowerCase()) {
            case "strict" -> MovementCorrection.STRICT;
            case "off", "none" -> MovementCorrection.OFF;
            default -> MovementCorrection.SILENT;
         };
         RotationUtil.setRotation(new float[]{r[0], Mth.clamp(r[1], -90.0F, 90.0F)}, c, Math.max(1, a.i(next + 1, 1)));
      });
      Js.def(t, "serverRotation", a -> {
         float[] r = serverRot();
         return rot(r[0], r[1]);
      });
      Js.def(t, "rotating", a -> RotationUtil.currentRotation != null);
      // distance(entity) -> 眼睛到碰撞箱的距离（攻击距离）
      Js.def(t, "distance", a -> boxDistance(entity(a, 1)));
      Js.def(t, "inRange", a -> boxDistance(entity(a, 1)) <= a.d(2, 3.0));
      // fov(entity, [yaw = 当前视角]) -> 和视线的水平夹角
      Js.def(t, "fov", a -> (double)fovTo(entity(a, 1), a.isNum(2) ? a.f(2, 0) : p().getYRot()));
      Js.def(t, "canSee", a -> canSee(entity(a, 1)));
      // raycast(rotation, range=3, [expand=0]) -> 命中 {type, entity, x, y, z, ...}（和 world.raycast 一样的格式）
      Js.def(t, "raycast", a -> {
         float[] r = rotArg(a, 1);
         int next = a.isNum(1) ? 3 : 2;
         HitResult h = RaytraceUtil.rayCast(new Vector2f(r[0], r[1]), a.d(next, 3.0), a.f(next + 1, 0.0F), p());
         return h == null ? null : ScriptWorldLib.hit(h);
      });
      // lookingAt(entity, [range=3], [rotation=服务器朝向]) -> 这个朝向的射线是否先打到这个实体
      Js.def(t, "lookingAt", a -> {
         Entity e = entity(a, 1);
         float[] r = a.nil(3) ? serverRot() : rotArg(a, 3);
         HitResult h = RaytraceUtil.rayCast(new Vector2f(r[0], r[1]), a.d(2, 3.0), 0.0F, p());
         return h instanceof net.minecraft.world.phys.EntityHitResult eh && eh.getEntity() == e;
      });
      // targets({range=6, players=true, mobs=false, animals=false, invisible=false, teams=false, friends=false, bots=false,
      //          walls=true, fov=360, sort="distance"|"health"|"fov"|"hurtTime"|"armor", limit}) -> 活着的实体数组
      Js.def(t, "targets", a -> targets(a.isObj(1) ? a.arg1() : null));
      Js.def(t, "target", a -> {
         List<LivingEntity> l = targets(a.isObj(1) ? a.arg1() : null);
         return l.isEmpty() ? null : l.get(0);
      });
      // attack(entity, [swing=true])：按版本顺序挥手 + 攻击（1.8 先挥手，1.9+ 后挥手），重置攻击冷却
      Js.defProc(t, "attack", a -> PlayerUtil.attack(entity(a, 1), a.b(2, true)));
      Js.defProc(t, "swing", a -> p().swing(a.s(1, "main").equalsIgnoreCase("off") ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND));
      // cooldown() -> 攻击冷却 0..1（1.8 服务器总是 1）；ready([threshold=0.9])
      Js.def(t, "cooldown", a -> PlayerUtil.hasCooldown() ? (double)PlayerUtil.attackCooldownProgress() : 1.0);
      Js.def(t, "ready", a -> !PlayerUtil.hasCooldown() || PlayerUtil.attackCooldownProgress() >= a.f(1, 0.9F));
      Js.def(t, "hasCooldown", a -> PlayerUtil.hasCooldown());
      Js.def(t, "canCrit", a -> canCrit());
      // predict(entity, ticks=1) -> 按当前速度外推的位置 {x, y, z}
      Js.def(t, "predict", a -> {
         Entity e = entity(a, 1);
         double k = a.d(2, 1.0);
         Vec3 v = new Vec3(e.getX() - e.xo, e.getY() - e.yo, e.getZ() - e.zo);
         return vec(e.position().add(v.scale(k)));
      });
      // KillAura
      Js.def(t, "auraTarget", a -> {
         KillAura ka = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
         return ka == null || !ka.isEnabled() ? null : ka.target;
      });
      Js.def(t, "auraEnabled", a -> {
         KillAura ka = Client.INSTANCE.getModuleManager().getModule(KillAura.class);
         return ka != null && ka.isEnabled();
      });
      Js.def(t, "isBot", a -> {
         AntiBot bot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
         Object o = a.java(1);
         return o instanceof Player pl && bot != null && bot.isEnabled() && bot.isBot(pl);
      });
      Js.def(t, "isTeam", a -> PlayerUtil.isInTeam(entity(a, 1)));
      Js.def(t, "isFriend", a -> Client.INSTANCE.getFriendManager().isFriend(entity(a, 1).getName().getString()));
      return t;
   }

   static List<LivingEntity> targets(Object o) {
      List<LivingEntity> out = new ArrayList<>();
      if (mc.level == null || mc.player == null) {
         return out;
      }

      double range = Js.d(o, "range", 6.0);
      boolean players = Js.b(o, "players", true);
      boolean mobs = Js.b(o, "mobs", false);
      boolean animals = Js.b(o, "animals", false);
      boolean invisible = Js.b(o, "invisible", false);
      boolean teams = Js.b(o, "teams", false);
      boolean friends = Js.b(o, "friends", false);
      boolean bots = Js.b(o, "bots", false);
      boolean walls = Js.b(o, "walls", true);
      float fov = Js.f(o, "fov", 360.0F);
      String sort = Js.s(o, "sort", "distance");
      int limit = Js.i(o, "limit", Integer.MAX_VALUE);
      AntiBot bot = Client.INSTANCE.getModuleManager().getModule(AntiBot.class);
      LocalPlayer self = mc.player;
      AABB area = self.getBoundingBox().inflate(range + 2.0);
      for (Entity e : mc.level.getEntities(self, area, x -> x instanceof LivingEntity)) {
         LivingEntity le = (LivingEntity)e;
         if (!le.isAlive() || le.getHealth() <= 0.0F || boxDistance(le) > range) {
            continue;
         }

         if (le instanceof Player pl) {
            if (!players || pl.isSpectator() || !friends && Client.INSTANCE.getFriendManager().isFriend(pl.getName().getString())
               || !bots && bot != null && bot.isEnabled() && bot.isBot(pl) || !teams && PlayerUtil.isInTeam(pl)) {
               continue;
            }
         } else if (PlayerUtil.isMob(le) ? !mobs : PlayerUtil.isAnimal(le) ? !animals : !mobs) {
            continue;
         }

         if (!invisible && le.isInvisible() || fov < 360.0F && fovTo(le, self.getYRot()) > fov / 2.0F || !walls && !canSee(le)) {
            continue;
         }

         out.add(le);
      }

      Comparator<LivingEntity> c = switch (sort.toLowerCase()) {
         case "health" -> Comparator.comparingDouble(e -> e.getHealth() + e.getAbsorptionAmount());
         case "fov", "angle" -> Comparator.comparingDouble(e -> fovTo(e, self.getYRot()));
         case "hurttime" -> Comparator.comparingInt(e -> e.hurtTime);
         case "armor" -> Comparator.comparingInt(LivingEntity::getArmorValue);
         default -> Comparator.comparingDouble(ScriptCombatLib::boxDistance);
      };
      out.sort(c);
      return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
   }
}
