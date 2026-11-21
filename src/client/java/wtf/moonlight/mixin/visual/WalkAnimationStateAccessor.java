package wtf.moonlight.mixin.visual;

import net.minecraft.world.entity.WalkAnimationState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** MorePig：把玩家的走路动画状态原样拷给猪替身。 */
@Mixin(WalkAnimationState.class)
public interface WalkAnimationStateAccessor {
   @Accessor("speedOld")
   float ed$getSpeedOld();

   @Accessor("speedOld")
   void ed$setSpeedOld(float value);

   @Accessor("speed")
   float ed$getSpeed();

   @Accessor("speed")
   void ed$setSpeed(float value);

   @Accessor("position")
   float ed$getPosition();

   @Accessor("position")
   void ed$setPosition(float value);

   @Accessor("positionScale")
   float ed$getPositionScale();

   @Accessor("positionScale")
   void ed$setPositionScale(float value);
}
