package wtf.moonlight.mixin.render;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.util.render.engine.GuiSplitState;

/** Client split points in the GUI frame (NextGen patched these into GuiRenderState). */
@Mixin(GuiRenderState.class)
public abstract class GuiRenderStateMixin implements GuiSplitState {
    @Shadow @Final private List<GuiRenderState.Node> strata;
    @Shadow private int firstStratumAfterBlur;

    @Shadow
    private void traverse(final GuiRenderState.Node node, final Consumer<GuiRenderState.Node> consumer) {
    }

    @Unique private final List<Integer> ed$splitStrata = new ArrayList<>();
    @Unique private final List<Runnable> ed$splitActions = new ArrayList<>();

    @Override
    public void ed$splitBeforeThisStratum(Runnable action) {
        this.ed$splitStrata.add(this.strata.size() - 1);
        this.ed$splitActions.add(action);
    }

    @Override
    public List<Integer> ed$splitStrata() {
        return this.ed$splitStrata;
    }

    @Override
    public List<Runnable> ed$splitActions() {
        return this.ed$splitActions;
    }

    @Override
    public int ed$firstStratumAfterBlur() {
        return this.firstStratumAfterBlur;
    }

    @Override
    public int ed$strataCount() {
        return this.strata.size();
    }

    @Override
    public void ed$forEachElement(Consumer<GuiElementRenderState> consumer, int from, int to) {
        for (int k = Math.max(0, from); k < Math.min(to, this.strata.size()); k++) {
            this.traverse(this.strata.get(k), node -> {
                if (node.elementStates != null) {
                    for (GuiElementRenderState state : node.elementStates) {
                        consumer.accept(state);
                    }
                }
                if (node.glyphStates != null) {
                    for (GuiElementRenderState state : node.glyphStates) {
                        consumer.accept(state);
                    }
                }
            });
        }
    }

    @Inject(method = "reset", at = @At("HEAD"))
    private void ed$reset(CallbackInfo ci) {
        this.ed$splitStrata.clear();
        this.ed$splitActions.clear();
    }
}
