package wtf.moonlight.mixin.render;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.hook.Render3DHook;
import wtf.moonlight.util.render.ScaledResolution;

/** Supplies the current frame's world matrices to the pre-translucent Render3D hook. */
@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private Camera mainCamera;

    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/LevelRenderer;render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V"))
    private void ed$prepareRender3D(DeltaTracker deltaTracker, CallbackInfo ci, @Local Matrix4f projectionMatrix, @Local Matrix4fc modelViewMatrix) {
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(new Matrix4f(modelViewMatrix));
        Render3DHook.prepare(new Render3DEvent(poseStack, new Matrix4f(projectionMatrix), this.mainCamera,
            deltaTracker.getGameTimeDeltaPartialTick(false), new ScaledResolution(this.minecraft)));
    }

  /** Level drawn, depth still intact, hand not drawn yet: NeonPuddles rain puddles, DreamMist volumetric mist, then Dreamcore aerial fog. */
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"))
    private void ed$beforeHand(DeltaTracker deltaTracker, CallbackInfo ci, @Local Matrix4f projectionMatrix, @Local Matrix4fc modelViewMatrix) {
        wtf.moonlight.Client client = wtf.moonlight.Client.INSTANCE;
        if (client != null && client.getModuleManager() != null) {
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Ambience.class).aoPass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.MoonlightSky.class).scenePass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Aurora.class).skyPass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.NeonPuddles.class).puddlePass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.DreamMist.class).fogPass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Dreamcore.class).fogPass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Ambience.class).finalPass(projectionMatrix, modelViewMatrix);
            client.getModuleManager().getModule(wtf.moonlight.module.impl.fun.Myopia.class).blurPass(projectionMatrix, modelViewMatrix);
        }
    }

  /** World (and hand) finished, before entity outlines / the GUI: colour grading leaves the HUD untouched. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;tryTakeScreenshotIfNeeded()V"))
    private void ed$afterWorld(DeltaTracker deltaTracker, boolean advanceGameTime, CallbackInfo ci) {
        wtf.moonlight.Client client = wtf.moonlight.Client.INSTANCE;
        if (client != null && client.getModuleManager() != null) {
            client.getModuleManager().getModule(wtf.moonlight.module.impl.visual.Dreamcore.class).apply();
            client.getModuleManager().getModule(wtf.moonlight.module.impl.fun.EyeCare.class).apply();
            client.getModuleManager().getModule(wtf.moonlight.module.impl.fun.EyelidBlink.class).apply();
            client.getModuleManager().getModule(wtf.moonlight.module.impl.fun.Floaters.class).apply();
        }
    }

  /** Camera No Hurt Cam (1.8 hurtCameraEffect returns before the shake). */
    @Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
    private void ed$noHurtCam(net.minecraft.client.renderer.state.level.CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
        if (Hooks.handler().noHurtCam()) {
            ci.cancel();
        }
    }
}
