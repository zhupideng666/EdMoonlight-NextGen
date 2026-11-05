package wtf.moonlight.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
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
         throw new LuaError("not in game (check player.exists() first)");
      }

      return p;
   }

   private static Varargs v3(double x, double y, double z) {
      return LuaValue.varargsOf(new LuaValue[]{LuaValue.valueOf(x), LuaValue.valueOf(y), LuaValue.valueOf(z)});
   }

   private static Varargs v2(double a, double b) {
      return LuaValue.varargsOf(LuaValue.valueOf(a), LuaValue.valueOf(b));
   }

   /** 目标：实体（看向身体中间）或 x, y, z。 */
   private static float[] rotationsTo(Varargs a, int i) {
      if (a.arg(i).isuserdata()) {
         return RotationUtil.getAngles(Lua.userdata(a.arg(i), Entity.class, "entity"));
      }

      return RotationUtil.getRotations(Lua.d(a, i, 0), Lua.d(a, i + 1, 0), Lua.d(a, i + 2, 0));
   }

   static LuaTable create() {
      LuaTable t = new LuaTable();
      t.set("raw", Lua.fn("raw", a -> Lua.of(mc.player)));
      t.set("exists", Lua.fn("exists", a -> LuaValue.valueOf(mc.player != null && mc.level != null)));
      t.set("name", Lua.fn("name", a -> LuaValue.valueOf(p().getPlainTextName())));
      t.set("pos", Lua.fn("pos", a -> v3(p().getX(), p().getY(), p().getZ())));
      t.set("lastPos", Lua.fn("lastPos", a -> v3(p().xo, p().yo, p().zo)));
      t.set("blockPos", Lua.fn("blockPos", a -> v3(Math.floor(p().getX()), Math.floor(p().getY()), Math.floor(p().getZ()))));
      t.set("setPos", Lua.proc("setPos", a -> p().setPos(Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0))));
      t.set("motion", Lua.fn("motion", a -> v3(p().getDeltaMovement().x, p().getDeltaMovement().y, p().getDeltaMovement().z)));
      // setMotion(x, y, z)：传 nil 的分量保持不变
      t.set("setMotion", Lua.proc("setMotion", a -> {
         LocalPlayer p = p();
         Vec3 m = p.getDeltaMovement();
         p.setDeltaMovement(Lua.d(a, 1, m.x), Lua.d(a, 2, m.y), Lua.d(a, 3, m.z));
      }));
      t.set("rotation", Lua.fn("rotation", a -> v2(p().getYRot(), p().getXRot())));
      t.set("setRotation", Lua.proc("setRotation", a -> {
         LocalPlayer p = p();
         p.setYRot(Lua.f(a, 1, p.getYRot()));
         p.setXRot(Math.max(-90.0F, Math.min(90.0F, Lua.f(a, 2, p.getXRot()))));
      }));
      // silentRotate(yaw, pitch, correction="silent"|"strict"|"off")：只发给服务器、不转视角；每 tick 都要调用
      t.set("silentRotate", Lua.proc("silentRotate", a -> {
         MovementCorrection mc = switch (Lua.s(a, 3, "silent").toLowerCase()) {
            case "strict" -> MovementCorrection.STRICT;
            case "off", "none" -> MovementCorrection.OFF;
            default -> MovementCorrection.SILENT;
         };
         RotationUtil.setRotation(new float[]{Lua.f(a, 1, 0), Math.max(-90.0F, Math.min(90.0F, Lua.f(a, 2, 0)))}, mc);
      }));
      // serverRotation() -> 服务器那边的 yaw, pitch
      t.set("serverRotation", Lua.fn("serverRotation", a -> {
         float[] r = RotationUtil.serverRotation;
         return r == null || r.length < 2 ? v2(p().getYRot(), p().getXRot()) : v2(r[0], r[1]);
      }));
      // rotationsTo(entity | x, y, z) -> yaw, pitch
      t.set("rotationsTo", Lua.fn("rotationsTo", a -> {
         float[] r = rotationsTo(a, 1);
         return r == null ? LuaValue.NIL : v2(r[0], r[1]);
      }));
      t.set("onGround", Lua.fn("onGround", a -> LuaValue.valueOf(p().onGround())));
      t.set("moving", Lua.fn("moving", a -> LuaValue.valueOf(mc.player != null && MovementUtil.isMoving())));
      t.set("speed", Lua.fn("speed", a -> LuaValue.valueOf(p().getDeltaMovement().horizontalDistance())));
      t.set("bps", Lua.fn("bps", a -> LuaValue.valueOf(mc.player == null ? 0.0 : MovementUtil.getBPS())));
      // strafe([speed])：按按键方向重设水平速度
      t.set("strafe", Lua.proc("strafe", a -> {
         p();
         if (a.arg1().isnumber()) {
            MovementUtil.strafe(Lua.d(a, 1, 0));
         } else {
            MovementUtil.strafe();
         }
      }));
      t.set("direction", Lua.fn("direction", a -> LuaValue.valueOf(Math.toDegrees(MovementUtil.getDirection()))));
      t.set("jump", Lua.proc("jump", a -> p().jumpFromGround()));
      t.set("health", Lua.fn("health", a -> LuaValue.valueOf(p().getHealth())));
      t.set("maxHealth", Lua.fn("maxHealth", a -> LuaValue.valueOf(p().getMaxHealth())));
      t.set("absorption", Lua.fn("absorption", a -> LuaValue.valueOf(p().getAbsorptionAmount())));
      t.set("food", Lua.fn("food", a -> LuaValue.valueOf(p().getFoodData().getFoodLevel())));
      t.set("saturation", Lua.fn("saturation", a -> LuaValue.valueOf(p().getFoodData().getSaturationLevel())));
      t.set("armor", Lua.fn("armor", a -> LuaValue.valueOf(p().getArmorValue())));
      t.set("hurtTime", Lua.fn("hurtTime", a -> LuaValue.valueOf(p().hurtTime)));
      t.set("fallDistance", Lua.fn("fallDistance", a -> LuaValue.valueOf(p().fallDistance)));
      t.set("ticksExisted", Lua.fn("ticksExisted", a -> LuaValue.valueOf(p().tickCount)));
      t.set("sprinting", Lua.fn("sprinting", a -> LuaValue.valueOf(p().isSprinting())));
      t.set("setSprinting", Lua.proc("setSprinting", a -> p().setSprinting(Lua.b(a, 1, true))));
      t.set("sneaking", Lua.fn("sneaking", a -> LuaValue.valueOf(p().isShiftKeyDown())));
      t.set("using", Lua.fn("using", a -> LuaValue.valueOf(p().isUsingItem())));
      t.set("blocking", Lua.fn("blocking", a -> LuaValue.valueOf(p().isBlocking())));
      t.set("swing", Lua.proc("swing", a -> p().swing(InteractionHand.MAIN_HAND)));
      // attack(entity)：挥手 + 攻击（走 PlayerController，会触发 attack 事件）
      t.set("attack", Lua.proc("attack", a -> {
         Entity e = Lua.userdata(a.arg1(), Entity.class, "entity");
         p().swing(InteractionHand.MAIN_HAND);
         mc.gameMode.attack(p(), e);
      }));
      // useItem()：右键手里的物品
      t.set("useItem", Lua.fn("useItem", a -> LuaValue.valueOf(!p().getMainHandItem().isEmpty() && mc.gameMode.useItem(p(), InteractionHand.MAIN_HAND).consumesAction())));
      t.set("stopUsing", Lua.proc("stopUsing", a -> mc.gameMode.releaseUsingItem(p())));
      // distance(entity | x, y, z)
      t.set("distance", Lua.fn("distance", a -> a.arg1().isuserdata()
         ? LuaValue.valueOf(p().distanceTo(Lua.userdata(a.arg1(), Entity.class, "entity")))
         : LuaValue.valueOf(Math.sqrt(p().distanceToSqr(Lua.d(a, 1, 0), Lua.d(a, 2, 0), Lua.d(a, 3, 0))))));
      t.set("eyeHeight", Lua.fn("eyeHeight", a -> LuaValue.valueOf(p().getEyeHeight())));
      t.set("dimension", Lua.fn("dimension", a -> LuaValue.valueOf(Legacy18.dimension(p().level()))));
      t.set("gamemode", Lua.fn("gamemode", a -> mc.gameMode == null || mc.gameMode.getPlayerMode() == null
         ? LuaValue.NIL
         : LuaValue.valueOf(mc.gameMode.getPlayerMode().getName())));
      t.set("inWater", Lua.fn("inWater", a -> LuaValue.valueOf(p().isInWater())));
      t.set("inLava", Lua.fn("inLava", a -> LuaValue.valueOf(p().isInLava())));
      t.set("onLadder", Lua.fn("onLadder", a -> LuaValue.valueOf(p().onClimbable())));
      t.set("collided", Lua.fn("collided", a -> LuaValue.valueOf(p().horizontalCollision)));
      t.set("potion", Lua.fn("potion", a -> {
         net.minecraft.core.Holder<net.minecraft.world.effect.MobEffect> type = Legacy18.potion(Lua.i(a, 1, 1));
         net.minecraft.world.effect.MobEffectInstance e = type == null ? null : p().getEffect(type);
         return e == null ? LuaValue.NIL : LuaValue.varargsOf(LuaValue.valueOf(e.getAmplifier() + 1), LuaValue.valueOf(e.getDuration()));
      }));
      return t;
   }
}
