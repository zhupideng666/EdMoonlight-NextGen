package wtf.moonlight.util.render.legacy;

import wtf.moonlight.util.render.engine.Offscreen;

/**
 * 1.8 {@code net.minecraft.client.shader.Framebuffer} on an {@link Offscreen} target (window-sized colour + depth).
 * {@link #bindFramebuffer} redirects legacy GL drawing into it; {@link #bindMain} (1.8 {@code mc.getFramebuffer().bindFramebuffer})
 * returns to normal drawing. {@link #framebufferTexture} is an emulated texture name usable with {@code bindTexture(int)}.
 */
public final class Framebuffer {
    private final Offscreen.Target target;
    public final int framebufferTexture;
    public int framebufferWidth;
    public int framebufferHeight;
    public int framebufferTextureWidth;
    public int framebufferTextureHeight;

    public Framebuffer() {
        this.target = Offscreen.ensure(null);
        this.framebufferTexture = LegacyTextures.gen();
        LegacyTextures.external(this.framebufferTexture, this.target::texture);
        this.sync();
    }

    /** Creates or resizes to the window (1.8 RenderUtil.createFrameBuffer). */
    public static Framebuffer ensure(Framebuffer fb) {
        Framebuffer f = fb == null ? new Framebuffer() : fb;
        Offscreen.ensure(f.target);
        f.sync();
        return f;
    }

    private void sync() {
        this.framebufferWidth = this.framebufferTextureWidth = this.target.width();
        this.framebufferHeight = this.framebufferTextureHeight = this.target.height();
    }

    public Offscreen.Target target() {
        return this.target;
    }

    public void setFramebufferColor(float r, float g, float b, float a) {
        this.target.setClearColor(r, g, b, a);
    }

    public void framebufferClear() {
        this.target.clear();
    }

    public void bindFramebuffer(boolean viewport) {
        Offscreen.begin(this.target);
    }

    public void unbindFramebuffer() {
        Offscreen.end();
    }

    public void deleteFramebuffer() {
        this.unbindFramebufferIfBound();
        LegacyTextures.delete(this.framebufferTexture);
        this.target.destroy();
    }

    private void unbindFramebufferIfBound() {
        if (Offscreen.current() == this.target) {
            Offscreen.end();
        }
    }

    /** 1.8 {@code mc.getFramebuffer().bindFramebuffer(true)}. */
    public static void bindMain() {
        Offscreen.end();
    }
}
