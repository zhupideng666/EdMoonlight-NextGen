package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.function.UnaryOperator;
import net.minecraft.client.gui.Font;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.jspecify.annotations.Nullable;

/**
 * Forwards every submission, replacing the render types of geometry (models, model parts, block models, custom geometry).
 * 26.2 item submissions carry no render type (the quads own their material), so items are forwarded unchanged.
 */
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
    public void submitNameTag(PoseStack pose, @Nullable Vec3 pos, int offset, Component name, boolean seeThrough, int light, CameraRenderState camera) {
        this.delegate.submitNameTag(pose, pos, offset, name, seeThrough, light, camera);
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
    public void submitMovingBlock(PoseStack pose, MovingBlockRenderState state, int outline) {
        this.delegate.submitMovingBlock(pose, state, outline);
    }

    @Override
    public void submitBlockModel(PoseStack pose, RenderType type, List<BlockStateModelPart> parts, int[] tints, int light, int overlay, int outline) {
        this.delegate.submitBlockModel(pose, this.map.apply(type), parts, tints, light, overlay, outline);
    }

    @Override
    public void submitBreakingBlockModel(PoseStack pose, List<BlockStateModelPart> parts, int progress) {
        this.delegate.submitBreakingBlockModel(pose, parts, progress);
    }

    @Override
    public void submitShapeOutline(PoseStack pose, VoxelShape shape, RenderType type, int color, float width, boolean afterTerrain) {
        this.delegate.submitShapeOutline(pose, shape, this.map.apply(type), color, width, afterTerrain);
    }

    @Override
    public void submitItem(PoseStack pose, ItemDisplayContext context, int light, int overlay, int outline, int[] tints, List<BakedQuad> quads,
                           ItemStackRenderState.FoilType foil) {
        this.delegate.submitItem(pose, context, light, overlay, outline, tints, quads, foil);
    }

    @Override
    public void submitCustomGeometry(PoseStack pose, RenderType type, SubmitNodeCollector.CustomGeometryRenderer renderer) {
        this.delegate.submitCustomGeometry(pose, this.map.apply(type), renderer);
    }

    @Override
    public void submitQuadParticleGroup(QuadParticleRenderState particles) {
        this.delegate.submitQuadParticleGroup(particles);
    }

    @Override
    public void submitGizmoPrimitives(DrawableGizmoPrimitives.Group group, CameraRenderState camera, boolean onTop) {
        this.delegate.submitGizmoPrimitives(group, camera, onTop);
    }
}
