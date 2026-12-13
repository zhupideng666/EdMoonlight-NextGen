package wtf.moonlight.mixin.script;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.script.BriskHooks;

/** Brisk onMouse(button, state)：游戏内（没开界面时）的鼠标按键和滚轮，返回 false 取消。 */
@Mixin(MouseHandler.class)
public abstract class ScriptHooksMixin {
    @Inject(method = "onButton", at = @At("HEAD"), cancellable = true)
    private void ed$scriptMouse(long window, MouseButtonInfo info, int action, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null || mc.gui.screen() != null || mc.player == null || action == 2) {
            return;
        }

        if (action == 1) {
            wtf.moonlight.gui.widget.impl.KeystrokesWidget.recordClick(info.input());
        }

        if (!BriskHooks.mouse(info.input(), action == 1, 0)) {
            ci.cancel();
        }
    }

    @Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
    private void ed$scriptWheel(long window, double x, double y, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui == null || mc.gui.screen() != null || mc.player == null || y == 0.0) {
            return;
        }

        if (!BriskHooks.mouse(-1, false, y > 0.0 ? 1 : -1)) {
            ci.cancel();
        }
    }
}
