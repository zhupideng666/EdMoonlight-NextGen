package wtf.moonlight.events.render;

import com.cubk.impl.Event;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import org.joml.Matrix4f;
import wtf.moonlight.util.render.ScaledResolution;

/**
 * Fired after opaque terrain and entities, before translucent terrain writes to the depth buffer.
 * Depth-tested drawing is hidden by opaque blocks but remains visible through glass and water.
 * {@code poseStack} is camera-relative: translate by {@code -camera.getPosition()} to draw at world coordinates.
 */
public record Render3DEvent(PoseStack poseStack, Matrix4f projection, Camera camera, float partialTicks, ScaledResolution scaledResolution) implements Event {
}
