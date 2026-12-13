package wtf.moonlight.mixin.client;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.core.ext.MultiPlayerGameModeExt;
import wtf.moonlight.events.player.AttackEvent;
import wtf.moonlight.hook.Hooks;

@Mixin(MultiPlayerGameMode.class)
public abstract class MultiPlayerGameModeMixin implements MultiPlayerGameModeExt {
  /** VFP writes old-protocol clicks without passing through Connection.send. */
    @Inject(method = "handleContainerInput", at = @At("RETURN"))
    private void ed$translatedInventoryClick(int containerId, int slot, int button, ContainerInput input, Player player, CallbackInfo ci) {
        var modules = wtf.moonlight.Client.INSTANCE.getModuleManager();
        if (modules != null) {
            modules.getModule(wtf.moonlight.module.impl.player.InvManager.class)
                .onTranslatedInventoryClick(containerId, slot, button, input);
        }
    }

  // Vanilla includes the current view in use-item packets; silent aim must use that same effective view.
    @ModifyArgs(method = "*", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/protocol/game/ServerboundUseItemPacket;<init>(Lnet/minecraft/world/InteractionHand;IFF)V"))
    private void ed$useRotation(Args args) {
        float[] rotation = wtf.moonlight.util.player.RotationUtil.currentRotation;
        if (rotation != null) {
            args.set(2, rotation[0]);
            args.set(3, rotation[1]);
        }
    }

  /** AttackEvent: cancel = no attack packet and no local attack. */
    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void ed$attack(Player player, Entity entity, CallbackInfo ci) {
        if (wtf.moonlight.util.ClientVisualEntities.isVisual(entity)) {
            ci.cancel();
            return;
        }
  // IRC Friend: never hit another EdMoonlight IRC user (manual clicks included)
        if (wtf.moonlight.module.impl.misc.IRC.blocksAttack(entity)) {
            ci.cancel();
            return;
        }

        var aura = wtf.moonlight.Client.INSTANCE.getModuleManager().getModule(wtf.moonlight.module.impl.combat.KillAura.class);
        if (aura.isEnabled() && wtf.moonlight.util.player.AuraAttackGuard.isAuraAttack(entity) && entity instanceof net.minecraft.world.entity.LivingEntity living
            && !aura.canAttackTarget(living)) {
            ci.cancel();
            return;
        }
  // HitFlick, manual clicks only (startAttack): turn this tick, attack next tick (it fires AttackEvent then)
        if (wtf.moonlight.module.impl.combat.HitFlick.manualAttack > 0
            && wtf.moonlight.module.impl.combat.HitFlick.deferAttack(entity)) {
            ci.cancel();
            return;
        }
        if (Hooks.call(new AttackEvent(entity)).isCancelled()) {
            ci.cancel();
        }
    }
}
