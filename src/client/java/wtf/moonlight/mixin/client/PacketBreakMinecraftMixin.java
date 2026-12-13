package wtf.moonlight.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.player.PacketBreak;

@Mixin(Minecraft.class)
public abstract class PacketBreakMinecraftMixin {
    @ModifyExpressionValue(method = {"startAttack", "continueAttack"}, at = @At(value = "FIELD",
        target = "Lnet/minecraft/client/Minecraft;hitResult:Lnet/minecraft/world/phys/HitResult;"))
    private HitResult ed$packetBreakCameraPick(HitResult original) {
        var modules = Client.INSTANCE.getModuleManager();
        PacketBreak module = modules == null ? null : modules.getModule(PacketBreak.class);
        return module == null ? original : module.attackHit(original);
    }
}
