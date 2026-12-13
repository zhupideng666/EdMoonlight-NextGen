package wtf.moonlight.mixin.render;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.Projection;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.util.render.engine.GuiSplitState;

/**
 * Draws the GUI segment by segment: between segments runs the vanilla blur (as vanilla) and the client split actions
 * registered with {@link GuiSplitState} (NextGen patched the same logic into GuiRenderer.prepare/draw).
 */
@Mixin(GuiRenderer.class)
public abstract class GuiRendererMixin {
    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private List<?> draws;
    @Shadow @Final private Projection guiProjection;
    @Shadow @Final private ProjectionMatrixBuffer guiProjectionMatrixBuffer;
    @Shadow private @Nullable ScreenRectangle previousScissorArea;
    @Shadow private @Nullable RenderPipeline previousPipeline;
    @Shadow private @Nullable TextureSetup previousTextureSetup;
    @Shadow private StagedVertexBuffer.@Nullable Draw previousDraw;

    @Shadow
    private void addElementToMesh(final GuiElementRenderState elementState) {
    }

    @Shadow
    private void executeDrawRange(final Supplier<String> label, final RenderTarget mainRenderTarget, final GpuBufferSlice dynamicTransforms,
                                  final int startIndex, final int endIndex) {
    }

    @Unique private final List<Integer> ed$cutDraws = new ArrayList<>();
    @Unique private final List<Runnable> ed$cutActions = new ArrayList<>();
  /** Set while ed$draw drew the segments: the rest of vanilla draw() is skipped. */
    @Unique private boolean ed$handled;
  /** GUI target of the draw in progress (Lunar's HUD cache target instead of the main one when it caches). */
    @Unique private @Nullable RenderTarget ed$target;

  /** Replaces both vanilla mesh passes (before / after blur) with one pass per segment. */
    @Redirect(method = "prepare", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;addElementsToMeshes(Lnet/minecraft/client/renderer/state/gui/GuiRenderState$TraverseRange;)V"))
    private void ed$addElementsToMeshes(GuiRenderer self, GuiRenderState.TraverseRange range) {
        if (range != GuiRenderState.TraverseRange.BEFORE_BLUR) {
            return;
        }
        GuiSplitState state = (GuiSplitState) this.renderState;
        this.ed$cutDraws.clear();
        this.ed$cutActions.clear();
        int strata = state.ed$strataCount();
        List<int[]> cuts = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        int blur = state.ed$firstStratumAfterBlur();
        if (blur < strata) {
            cuts.add(new int[]{blur, cuts.size()});
            actions.add(() -> {
                RenderTarget target = this.ed$target != null ? this.ed$target : Minecraft.getInstance().gameRenderer.mainRenderTarget();
                RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(target.getDepthTexture(), 0.0);
                Minecraft.getInstance().gameRenderer.processBlurEffect();
            });
        }
        for (int k = 0; k < state.ed$splitStrata().size(); k++) {
            int at = state.ed$splitStrata().get(k);
            if (at > 0 && at < strata) {
                cuts.add(new int[]{at, cuts.size()});
                actions.add(state.ed$splitActions().get(k));
            }
        }
        cuts.sort(Comparator.comparingInt((int[] c) -> c[0]).thenComparingInt(c -> c[1]));
        int from = 0;
        for (int[] cut : cuts) {
            this.ed$segment(state, from, cut[0]);
            this.ed$cutDraws.add(this.draws.size());
            this.ed$cutActions.add(actions.get(cut[1]));
            from = cut[0];
        }
        this.ed$segment(state, from, strata);
    }

    @Unique
    private void ed$segment(GuiSplitState state, int from, int to) {
        this.previousScissorArea = null;
        this.previousPipeline = null;
        this.previousTextureSetup = null;
        this.previousDraw = null;
        state.ed$forEachElement(this::addElementToMesh, from, to);
    }

  /**
  * Vanilla draw() with the segment cuts (vanilla: one range before and one after the blur).
  *
  * <p>Runs in the middle of vanilla draw(), after it resolved the GUI render target and the transform slice, instead of
  * cancelling at HEAD: Lunar Client's HUD caching swaps that target (its mixin on the {@code mainRenderTarget()} call in
  * draw) and finishes its cache at draw's return. A HEAD cancel drew the GUI straight to the main target and skipped
  * both, so the whole GUI flickered between the cached and the fresh frame. The vanilla draws, depth clear and blur after
  * this point are skipped with {@link #ed$handled}; the method then returns normally.</p>
  */
    @Inject(method = "draw", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD, ordinal = 0,
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;firstDrawIndexAfterBlur:I"))
    private void ed$draw(CallbackInfo ci, @com.llamalad7.mixinextras.sugar.Local RenderTarget target,
                         @com.llamalad7.mixinextras.sugar.Local GpuBufferSlice dynamicTransforms) {
        this.ed$handled = true;
        this.ed$drawSegments(target, dynamicTransforms);
    }

  /** Vanilla returns at the top when there are no draws; the client split actions still have to run then. */
    @Inject(method = "draw", at = @At("HEAD"))
    private void ed$drawEmpty(CallbackInfo ci) {
        if (!this.draws.isEmpty() || this.ed$cutActions.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        WindowRenderState windowState = minecraft.gameRenderer.gameRenderState().windowRenderState;
        this.guiProjection.setupOrtho(1000.0F, 11000.0F, (float) windowState.width / windowState.guiScale, (float) windowState.height / windowState.guiScale, true);
        RenderSystem.setProjectionMatrix(this.guiProjectionMatrixBuffer.getBuffer(this.guiProjection), ProjectionType.ORTHOGRAPHIC);
        this.ed$drawSegments(minecraft.gameRenderer.mainRenderTarget(), null);
    }

    @Unique
    private void ed$drawSegments(RenderTarget target, @Nullable GpuBufferSlice dynamicTransforms) {
        this.ed$target = target;
        try {
            int start = 0;
            for (int k = 0; k < this.ed$cutDraws.size(); k++) {
                int end = Math.min(this.ed$cutDraws.get(k), this.draws.size());
                if (end > start && dynamicTransforms != null) {
                    this.executeDrawRange(() -> "GUI", target, dynamicTransforms, start, end);
                }
                this.ed$cutActions.get(k).run();
  // client actions may change the projection (offscreen passes); restore the GUI one
                RenderSystem.setProjectionMatrix(this.guiProjectionMatrixBuffer.getBuffer(this.guiProjection), ProjectionType.ORTHOGRAPHIC);
                start = Math.max(start, end);
            }
            if (this.draws.size() > start && dynamicTransforms != null) {
                this.executeDrawRange(() -> "GUI", target, dynamicTransforms, start, this.draws.size());
            }
        } finally {
  // the cuts stay until the next prepare(): a wrapper that runs draw() again (Lunar) gets the same segments
            this.ed$target = null;
        }
    }

    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDrawRange(Ljava/util/function/Supplier;Lcom/mojang/blaze3d/pipeline/RenderTarget;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;II)V"))
    private boolean ed$vanillaRange(GuiRenderer self, Supplier<String> label, RenderTarget target, GpuBufferSlice transforms, int from, int to) {
        return !this.ed$handled;
    }

    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "draw", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/CommandEncoder;clearDepthTexture(Lcom/mojang/blaze3d/textures/GpuTexture;D)V"))
    private boolean ed$vanillaClearDepth(com.mojang.blaze3d.systems.CommandEncoder encoder, com.mojang.blaze3d.textures.GpuTexture texture, double depth) {
        return !this.ed$handled;
    }

    @com.llamalad7.mixinextras.injector.v2.WrapWithCondition(method = "draw", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;processBlurEffect()V"))
    private boolean ed$vanillaBlur(net.minecraft.client.renderer.GameRenderer renderer) {
        return !this.ed$handled;
    }

    @Inject(method = "draw", at = @At("RETURN"))
    private void ed$drawDone(CallbackInfo ci) {
        this.ed$handled = false;
    }
}
