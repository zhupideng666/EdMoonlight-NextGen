package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockStateModel;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/** Forwards every submission, replacing the render types of geometry (models, parts, items, custom geometry). */
public class RemappingCollector implements SubmitNodeCollector {
    private final OrderedSubmitNodeCollector delegate;
    private final UnaryOperator<RenderType> map;

    public RemappingCollector(OrderedSubmitNodeCollector delegate, UnaryOperator<RenderType> map) {
        this.delegate = delegate;
        this.map = map;
    }

    @Override
    public OrderedSubmitNodeCollector order(int order) {
        if (this.delegate instanceof SubmitNodeCollector collector) {
            return new RemappingCollector(collector.order(order), this.map);
        }
        return this;
    }

    @Override
    public void submitShadow(PoseStack pose, float radius, List<EntityRenderState.ShadowPiece> pieces) {
        this.delegate.submitShadow(pose, radius, pieces);
    }

    @Override
    public void submitNameTag(PoseStack pose, @Nullable Vec3 pos, int y, Component text, boolean seeThrough, int light, double distance, CameraRenderState camera) {
        this.delegate.submitNameTag(pose, pos, y, text, seeThrough, light, distance, camera);
    }

    @Override
    public void submitText(PoseStack pose, float x, float y, FormattedCharSequence text, boolean shadow, Font.DisplayMode mode, int light, int color, int background, int outline) {
        this.delegate.submitText(pose, x, y, text, shadow, mode, light, color, background, outline);
    }

    @Override
    public void submitFlame(PoseStack pose, EntityRenderState state, Quaternionf rotation) {
        this.delegate.submitFlame(pose, state, rotation);
    }

    @Override
    public void submitLeash(PoseStack pose, EntityRenderState.LeashState leash) {
        this.delegate.submitLeash(pose, leash);
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay, int tint,
                                @Nullable TextureAtlasSprite sprite, int outline, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        this.delegate.submitModel(model, state, pose, this.map.apply(type), light, overlay, tint, sprite, outline, crumbling);
    }

    @Override
    public void submitModelPart(ModelPart part, PoseStack pose, RenderType type, int light, int overlay, @Nullable TextureAtlasSprite sprite,
                                boolean sheeted, boolean hasFoil, int tint, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling, int outline) {
        this.delegate.submitModelPart(part, pose, this.map.apply(type), light, overlay, sprite, sheeted, hasFoil, tint, crumbling, outline);
    }

    @Override
    public void submitBlock(PoseStack pose, BlockState state, int light, int overlay, int outline) {
        this.delegate.submitBlock(pose, state, light, overlay, outline);
    }

    @Override
    public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state) {
        this.delegate.submitMovingBlock(pose, state);
    }

    @Override
    public void submitBlockModel(PoseStack pose, RenderType type, BlockStateModel model, float r, float g, float b, int light, int overlay, int outline) {
        this.delegate.submitBlockModel(pose, this.map.apply(type), model, r, g, b, light, overlay, outline);
    }

    @Override
    public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, List<BakedQuad> quads,
                           RenderType type, ItemStackRenderState.FoilType foil) {
        this.delegate.submitItem(pose, context, light, overlay, outline, tints, quads, this.map.apply(type), foil);
    }

    @Override
    public void submitCustomGeometry(PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        this.delegate.submitCustomGeometry(pose, this.map.apply(type), renderer);
    }

    @Override
    public void submitParticleGroup(SubmitNodeCollector.ParticleGroupRenderer renderer) {
        this.delegate.submitParticleGroup(renderer);
    }
}
