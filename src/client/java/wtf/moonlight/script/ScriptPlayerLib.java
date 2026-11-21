package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.mozilla.javascript.Scriptable;
import wtf.moonlight.util.MovementCorrection;
import wtf.moonlight.util.player.MovementUtil;
import wtf.moonlight.util.player.RotationUtil;

/**
 * player.*：本地玩家的常用操作。player.raw() 是 LocalPlayer 本身（26.2 官方名：player.raw():getX()、player.raw():isShiftKeyDown() ...）。不在游戏里时大部分函数返回 nil / 0。
 */
final class ScriptPlayerLib {
   private static final Minecraft mc = Minecraft.getInstance();

   private ScriptPlayerLib() {
   }

   private static LocalPlayer p() {
      LocalPlayer p = mc.player;
      if (p == null) {
         throw Js.error("not in game (check player.exists() first)");
      }

      return p;
   }

   private static Scriptable v3(double x, double y, double z) {
      Scriptable t = Js.obj();
      Js.set(t, "x", x);
      Js.set(t, "y", y);
      Js.set(t, "z", z);
      return t;
   }

   private static Scriptable v2(double yaw, double pitch) {
      Scriptable t = Js.obj();
      Js.set(t, "yaw", yaw);
      Js.set(t, "pitch", pitch);
      return t;
   }

   /** 目标：实体（看向身体中间）或 x, y, z。 */
   private static float[] rotationsTo(Args a, int i) {
      if (a.isJava(i)) {
         return RotationUtil.getAngles(a.java(i, Entity.class, "entity"));
      }

      return RotationUtil.getRotations(a.d(i, 0), a.d(i + 1, 0), a.d(i + 2, 0));
   }

   static Scriptable create() {
      Scriptable t = Js.obj();
      Js.def(t, "raw", a -> mc.player);
      Js.def(t, "exists", a -> mc.player != null && mc.level != null);
      Js.def(t, "name", a -> p().getPlainTextName());
      Js.def(t, "pos", a -> v3(p().getX(), p().getY(), p().getZ()));
      Js.def(t, "lastPos", a -> v3(p().xo, p().yo, p().zo));
      Js.def(t, "blockPos", a -> v3(Math.floor(p().getX()), Math.floor(p().getY()), Math.floor(p().getZ())));
      Js.defProc(t, "setPos", a -> p().setPos(a.d(1, 0), a.d(2, 0), a.d(3, 0)));
      Js.def(t, "motion", a -> v3(p().getDeltaMovement().x, p().getDeltaMovement().y, p().getDeltaMovement().z));
      // setMotion(x, y, z)：传 nil 的分量保持不变
      Js.defProc(t, "setMotion", a -> {
         LocalPlayer p = p();
         Vec3 m = p.getDeltaMovement();
         p.setDeltaMovement(a.d(1, m.x), a.d(2, m.y), a.d(3, m.z));
      });
      Js.def(t, "rotation", a -> v2(p().getYRot(), p().getXRot()));
      Js.defProc(t, "setRotation", a -> {
         LocalPlayer p = p();
         p.setYRot(a.f(1, p.getYRot()));
         p.setXRot(Math.max(-90.0F, Math.min(90.0F, a.f(2, p.getXRot()))));
      });
      // silentRotate(yaw, pitch, correction="silent"|"strict"|"off")：只发给服务器、不转视角；每 tick 都要调用
      Js.defProc(t, "silentRotate", a -> {
         MovementCorrection mc = switch (a.s(3, "silent").toLowerCase()) {
            case "strict" -> MovementCorrection.STRICT;
            case "off", "none" -> MovementCorrection.OFF;
            default -> MovementCorrection.SILENT;
         };
         RotationUtil.setRotation(new float[]{a.f(1, 0), Math.max(-90.0F, Math.min(90.0F, a.f(2, 0)))}, mc);
      });
      // serverRotation() -> 服务器那边的 {yaw, pitch}
      Js.def(t, "serverRotation", a -> {
         float[] r = RotationUtil.serverRotation;
         return r == null || r.length < 2 ? v2(p().getYRot(), p().getXRot()) : v2(r[0], r[1]);
      });
      // rotationsTo(entity | x, y, z) -> {yaw, pitch}
      Js.def(t, "rotationsTo", a -> {
         float[] r = rotationsTo(a, 1);
         return r == null ? null : v2(r[0], r[1]);
      });
      Js.def(t, "onGround", a -> p().onGround());
      Js.def(t, "moving", a -> mc.player != null && MovementUtil.isMoving());
      Js.def(t, "speed", a -> p().getDeltaMovement().horizontalDistance());
      Js.def(t, "bps", a -> mc.player == null ? 0.0 : MovementUtil.getBPS());
      // strafe([speed])：按按键方向重设水平速度
      Js.defProc(t, "strafe", a -> {
         p();
         if (a.isNum(1)) {
            MovementUtil.strafe(a.d(1, 0));
         } else {
            MovementUtil.strafe();
         }
      });
      Js.def(t, "direction", a -> Math.toDegrees(MovementUtil.getDirection()));
      Js.defProc(t, "jump", a -> p().jumpFromGround());
      Js.def(t, "health", a -> p().getHealth());
      Js.def(t, "maxHealth", a -> p().getMaxHealth());
      Js.def(t, "absorption", a -> p().getAbsorptionAmount());
      Js.def(t, "food", a -> p().getFoodData().getFoodLevel());
      Js.def(t, "saturation", a -> p().getFoodData().getSaturationLevel());
      Js.def(t, "armor", a -> p().getArmorValue());
      Js.def(t, "hurtTime", a -> p().hurtTime);
      Js.def(t, "fallDistance", a -> p().fallDistance);
      Js.def(t, "ticksExisted", a -> p().tickCount);
      Js.def(t, "sprinting", a -> p().isSprinting());
      Js.defProc(t, "setSprinting", a -> p().setSprinting(a.b(1, true)));
      Js.def(t, "sneaking", a -> p().isShiftKeyDown());
      Js.def(t, "using", a -> p().isUsingItem());
      Js.def(t, "blocking", a -> p().isBlocking());
      Js.defProc(t, "swing", a -> p().swing(InteractionHand.MAIN_HAND));
      // attack(entity)：挥手 + 攻击（走 PlayerController，会触发 attack 事件）
      Js.defProc(t, "attack", a -> {
         Entity e = a.java(1, Entity.class, "entity");
         p().swing(InteractionHand.MAIN_HAND);
         mc.gameMode.attack(p(), e);
      });
      // useItem()：右键手里的物品
      Js.def(t, "useItem", a -> !p().getMainHandItem().isEmpty() && mc.gameMode.useItem(p(), InteractionHand.MAIN_HAND).consumesAction());
      Js.defProc(t, "stopUsing", a -> mc.gameMode.releaseUsingItem(p()));
      // distance(entity | x, y, z)
      Js.def(t, "distance", a -> a.isJava(1)
         ? p().distanceTo(a.java(1, Entity.class, "entity"))
         : Math.sqrt(p().distanceToSqr(a.d(1, 0), a.d(2, 0), a.d(3, 0))));
      Js.def(t, "eyeHeight", a -> p().getEyeHeight());
      Js.def(t, "dimension", a -> Legacy18.dimension(p().level()));
      Js.def(t, "gamemode", a -> mc.gameMode == null || mc.gameMode.getPlayerMode() == null
         ? null
         : mc.gameMode.getPlayerMode().getName());
      Js.def(t, "inWater", a -> p().isInWater());
      Js.def(t, "inLava", a -> p().isInLava());
      Js.def(t, "onLadder", a -> p().onClimbable());
      Js.def(t, "collided", a -> p().horizontalCollision);
      Js.def(t, "potion", a -> {
         net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> type = Legacy18.potion(a.i(1, 1));
         net.minecraft.world.effect.MobEffectInstance e = type == null ? null : p().getEffect(type);
         if (e == null) {
            return null;
         }

         Scriptable out = Js.obj();
         Js.set(out, "level", e.getAmplifier() + 1);
         Js.set(out, "duration", e.getDuration());
         return out;
      });
      return t;
   }
}
