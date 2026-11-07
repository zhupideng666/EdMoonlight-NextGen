package wtf.moonlight.mixin.combat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.events.misc.BlockAABBEvent;
import wtf.moonlight.hook.Hooks;

/**
 * BlockAABBEvent (1.8 Block.addCollisionBoxesToList for the local player): modules replace or remove the collision
 * shape of a block (Phase, Spider, AirJump, Jesus...). Cancelled = no collision (empty shape).
 */
@Mixin(BlockCollisions.class)
public abstract class BlockCollisionsMixin {
    @Shadow @Final private CollisionContext context;
    @Shadow @Final private CollisionGetter collisionGetter;
    @Shadow @Final private BlockPos.MutableBlockPos pos;

    @ModifyExpressionValue(method = "computeNext", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/phys/shapes/CollisionContext;getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/CollisionGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;"))
    private VoxelShape ed$blockAABB(VoxelShape shape, @com.llamalad7.mixinextras.sugar.Local BlockState state) {
        if (this.context instanceof EntityCollisionContext ctx && ctx.getEntity() != null && ctx.getEntity() == Minecraft.getInstance().player) {
            BlockAABBEvent event = Hooks.call(new BlockAABBEvent(this.collisionGetter, state, this.pos.immutable(), shape));
            return event.isCancelled() ? Shapes.empty() : event.getShape();
        }
        return shape;
    }
}
