package wtf.moonlight.gui;

import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import wtf.moonlight.Client;
import wtf.moonlight.hook.Hooks;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.player.InvManager;

/** Native widgets keep container controls usable with keyboard navigation and GUI scaling. */
public final class ContainerModuleControls {
    private ContainerModuleControls() {
    }

    public static void install() {
        ScreenEvents.AFTER_INIT.register((mc, screen, width, height) -> {
            if (!(screen instanceof AbstractContainerScreen<?>) || Client.INSTANCE.getModuleManager() == null) {
                return;
            }
            var manager = Client.INSTANCE.getModuleManager();
            Module[] modules = {manager.getModule(KillAura.class), manager.getModule(InvManager.class), manager.getModule(ChestStealer.class)};
            Button[] buttons = new Button[modules.length];
            int[] pressedButton = {-1};
            int buttonWidth = Math.min(132, (width - 12) / modules.length);
            for (int i = 0; i < modules.length; i++) {
                Module module = modules[i];
                int id = 1001 + i;
                Button button = Button.builder(label(module), clicked -> {
                    Hooks.handler().containerButton(id);
                    clicked.setMessage(label(module));
                }).bounds(3 + i * (buttonWidth + 3), 3, buttonWidth, 20).build();
                buttons[i] = button;
                Screens.getWidgets(screen).add(button);
            }
            ScreenEvents.beforeExtract(screen).register((current, graphics, mouseX, mouseY, partialTick) -> {
                for (int i = 0; i < buttons.length; i++) {
                    buttons[i].setMessage(label(modules[i]));
                }
            });
  // Recipe books can consume input before vanilla reaches the screen's widgets.
            ScreenMouseEvents.allowMouseClick(screen).register((current, event) -> {
                ChestStealer stealer = manager.getModule(ChestStealer.class);
                if (stealer.silent.get() && stealer.canSteal()) {
                    return true;
                }
                stealer.onUserContainerClick();
                for (Button button : buttons) {
                    if (button.mouseClicked(event, false)) {
                        pressedButton[0] = event.button();
                        current.setFocused(button);
                        return false;
                    }
                }
                return true;
            });
  // Container mouse-up can place/drop the cursor stack even when mouse-down was consumed.
            ScreenMouseEvents.allowMouseRelease(screen).register((current, event) -> {
                if (pressedButton[0] == event.button()) {
                    pressedButton[0] = -1;
                    current.setDragging(false);
                    return false;
                }
                return true;
            });
        });
    }

    private static Component label(Module module) {
        return Component.literal(module.getName() + ": ").append(Component.literal(module.isEnabled() ? "ON" : "OFF")
            .withStyle(module.isEnabled() ? ChatFormatting.GREEN : ChatFormatting.RED));
    }
}
