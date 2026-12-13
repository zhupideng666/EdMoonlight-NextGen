package wtf.moonlight.mixin.visual;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.fun.MorePig;

/** Fun > MorePig：提取玩家渲染状态时换成同步了位置/朝向/动画的猪替身（Modern NTE MixinEntityRenderManager）。 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
   @Unique
   private static boolean ed$inPig;
   @Unique
   private static boolean ed$warned;

   @Inject(method = "extractEntity", at = @At("HEAD"), cancellable = true)
   private void ed$morePig(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> cir) {
      if (ed$inPig || !(entity instanceof Player player) || Client.INSTANCE == null || Client.INSTANCE.getModuleManager() == null) {
         return;
      }

      MorePig morePig = Client.INSTANCE.getModuleManager().getModule(MorePig.class);
      if (morePig == null || !morePig.isEnabled() || !morePig.shouldRender(player)) {
         return;
      }

      ed$inPig = true;
      try {
         cir.setReturnValue(((EntityRenderDispatcher)(Object)this).extractEntity(morePig.getPigProxy(player), partialTicks));
      } catch (Throwable t) {
  // 替身出错就照常画玩家，不让一帧崩掉；只记一次
         if (!ed$warned) {
            ed$warned = true;
            org.apache.logging.log4j.LogManager.getLogger("EdMoonlight MorePig").error("pig proxy failed", t);
         }
      } finally {
         ed$inPig = false;
      }
   }
}
