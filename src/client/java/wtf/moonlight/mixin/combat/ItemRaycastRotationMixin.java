package wtf.moonlight.mixin.combat;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.util.player.RotationUtil;

/**
 * Edge 3.0.0 EntityPatches #9：物品自己的视线射线（水桶 / 空桶 / 船 / 玻璃瓶……）用静默转头的朝向，
 * 和 use 包里写的朝向一致。否则客户端按镜头朝向预测：疾跑时看着前方，空桶在本地打不到水，收水失败。
 */
@Mixin(Item.class)
public abstract class ItemRaycastRotationMixin {
    @ModifyExpressionValue(method = "getPlayerPOVHitResult", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Player;getYRot()F"))
    private static float ed$raycastYaw(float original, Level level, Player player, ClipContext.Fluid fluid) {
        float[] rotation = RotationUtil.currentRotation;
        return player == Minecraft.getInstance().player && rotation != null ? rotation[0] : original;
    }

    @ModifyExpressionValue(method = "getPlayerPOVHitResult", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/entity/player/Player;getXRot()F"))
    private static float ed$raycastPitch(float original, Level level, Player player, ClipContext.Fluid fluid) {
        float[] rotation = RotationUtil.currentRotation;
        return player == Minecraft.getInstance().player && rotation != null ? rotation[1] : original;
    }
}
