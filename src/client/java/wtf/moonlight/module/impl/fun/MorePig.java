package wtf.moonlight.module.impl.fun;

import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.mixin.visual.WalkAnimationStateAccessor;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;

/**
 * Modern (NTE) MorePig：把自己 / 其他玩家画成猪（只改本地渲染，碰撞箱和服务端都不变）。
 * 每个玩家一只客户端猪替身，渲染前同步位置、朝向、走路动画、潜行姿势和名字。
 */
@ModuleInfo(
   name = "MorePig",
   category = Categor.Fun
)
public class MorePig extends Module {
   private final MultiBoolValue targets = new MultiBoolValue("Targets", Arrays.asList(new BoolValue("Self", true), new BoolValue("Player", true)), this);
   private final Map<Player, Pig> proxies = new WeakHashMap<>();

   public boolean shouldRender(Player player) {
      return player == mc.player ? this.targets.isEnabled("Self") : this.targets.isEnabled("Player");
   }

   public Pig getPigProxy(Player player) {
      Pig pig = this.proxies.get(player);
      if (pig == null || pig.level() != player.level()) {
         pig = new Pig(EntityTypes.PIG, player.level());
  // 本地替身不进世界；给个不会和真实实体撞的 ID（NameTags 等按实体做 Map 键，未分配 ID 会抛异常）
         pig.setId(-0x40000000 - (player.getId() & 0x3FFFFFFF));
         this.proxies.put(player, pig);
      }

      pig.setPos(player.getX(), player.getY(), player.getZ());
      pig.xo = player.xo;
      pig.yo = player.yo;
      pig.zo = player.zo;
      pig.xOld = player.xOld;
      pig.yOld = player.yOld;
      pig.zOld = player.zOld;
      pig.setYRot(player.getYRot());
      pig.setXRot(player.getXRot());
      pig.yRotO = player.yRotO;
      pig.xRotO = player.xRotO;
      pig.yBodyRot = player.yBodyRot;
      pig.yBodyRotO = player.yBodyRotO;
      pig.yHeadRot = player.yHeadRot;
      pig.yHeadRotO = player.yHeadRotO;
      pig.setDeltaMovement(player.getDeltaMovement());
      pig.setOnGround(player.onGround());
      pig.setShiftKeyDown(player.isShiftKeyDown());
      pig.setPose(player.getPose());
      pig.tickCount = player.tickCount;
      pig.hurtTime = player.hurtTime;
      pig.setCustomName(player.getDisplayName());
      pig.setCustomNameVisible(player != mc.player);
      WalkAnimationStateAccessor src = (WalkAnimationStateAccessor)player.walkAnimation;
      WalkAnimationStateAccessor dst = (WalkAnimationStateAccessor)pig.walkAnimation;
      dst.ed$setSpeedOld(src.ed$getSpeedOld());
      dst.ed$setSpeed(src.ed$getSpeed());
      dst.ed$setPosition(src.ed$getPosition());
      dst.ed$setPositionScale(src.ed$getPositionScale());
      return pig;
   }

   @Override
   public void onDisable() {
      this.proxies.clear();
   }
}
