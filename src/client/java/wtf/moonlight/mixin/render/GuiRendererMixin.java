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
                RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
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

    /** Vanilla draw() with the segment cuts (vanilla: one range before and one after the blur). */
    @Inject(method = "draw", at = @At("HEAD"), cancellable = true)
    private void ed$draw(CallbackInfo ci) {
        ci.cancel();
        if (this.draws.isEmpty() && this.ed$cutActions.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        WindowRenderState windowState = minecraft.gameRenderer.gameRenderState().windowRenderState;
        this.guiProjection.setupOrtho(1000.0F, 11000.0F, (float) windowState.width / windowState.guiScale, (float) windowState.height / windowState.guiScale, true);
        RenderSystem.setProjectionMatrix(this.guiProjectionMatrixBuffer.getBuffer(this.guiProjection), ProjectionType.ORTHOGRAPHIC);
        RenderTarget mainRenderTarget = minecraft.gameRenderer.mainRenderTarget();
        GpuBufferSlice dynamicTransforms = RenderSystem.getDynamicUniforms().writeTransform(new Matrix4f().setTranslation(0.0F, 0.0F, -11000.0F));
        int start = 0;
        for (int k = 0; k < this.ed$cutDraws.size(); k++) {
            int end = Math.min(this.ed$cutDraws.get(k), this.draws.size());
            if (end > start) {
                this.executeDrawRange(() -> "GUI", mainRenderTarget, dynamicTransforms, start, end);
            }
            this.ed$cutActions.get(k).run();
            // client actions may change the projection (offscreen passes); restore the GUI one
            RenderSystem.setProjectionMatrix(this.guiProjectionMatrixBuffer.getBuffer(this.guiProjection), ProjectionType.ORTHOGRAPHIC);
            start = Math.max(start, end);
        }
        if (this.draws.size() > start) {
            this.executeDrawRange(() -> "GUI", mainRenderTarget, dynamicTransforms, start, this.draws.size());
        }
        this.ed$cutDraws.clear();
        this.ed$cutActions.clear();
    }
}
