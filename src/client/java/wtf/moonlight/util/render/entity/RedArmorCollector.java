package wtf.moonlight.util.render.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jspecify.annotations.Nullable;

/**
 * Animations "1.7 Red Armor": 1.8 tinted armor layers with the hurt colour like the body. The armor models get the
 * red hurt overlay (and a pipeline that applies it); the glint passes keep theirs.
 */
public final class RedArmorCollector extends RemappingCollector {
    private static final int HURT_OVERLAY = OverlayTexture.pack(OverlayTexture.u(0.0F), OverlayTexture.v(true));
    private final SubmitNodeCollector target;

    public RedArmorCollector(SubmitNodeCollector delegate) {
        super(delegate, t -> t);
        this.target = delegate;
    }

    @Override
    public <S> void submitModel(Model<? super S> model, S state, PoseStack pose, RenderType type, int light, int overlay, int tint,
                                @Nullable TextureAtlasSprite sprite, int outline, ModelFeatureRenderer.@Nullable CrumblingOverlay crumbling) {
        RenderType red = EntityFx.withOverlay(type);
        this.target.submitModel(model, state, pose, red, light, red == type ? overlay : HURT_OVERLAY, tint, sprite, outline, crumbling);
    }
}
