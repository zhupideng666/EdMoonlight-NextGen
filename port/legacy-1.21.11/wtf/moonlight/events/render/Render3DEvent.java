package wtf.moonlight.events.render;

import com.cubk.impl.Event;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import wtf.moonlight.util.render.ScaledResolution;

/**
 * Fired after the level (entities, block entities, translucent terrain) has been drawn.
 * {@code poseStack} is camera-relative: translate by {@code -camera.getPosition()} to draw at world coordinates.
 */
public record Render3DEvent(PoseStack poseStack, Matrix4f projection, Camera camera, float partialTicks, ScaledResolution scaledResolution) implements Event {
}
