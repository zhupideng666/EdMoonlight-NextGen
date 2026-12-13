package wtf.moonlight.mixin.gui;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.gui.ext.MultiplayerScreenExt;
import wtf.moonlight.hook.Hooks;

@Mixin(JoinMultiplayerScreen.class)
public abstract class JoinMultiplayerScreenMixin implements MultiplayerScreenExt {
   @Shadow
   protected ServerSelectionList serverSelectionList;
   @Shadow
   private Button selectButton;

  /** menuJoin: the camera stays at the server list while connecting (also Enter / direct connect). */
   @Inject(method = "join", at = @At("HEAD"))
   private void ed$menuJoin(ServerData data, CallbackInfo ci) {
      boolean hide = net.minecraft.client.Minecraft.getInstance().options.hideServerAddress;
      Hooks.handler().menuJoin(false, data.name, hide ? net.minecraft.client.resources.language.I18n.get("menu.multiplayer") : data.ip);
   }

   @Override
   public ServerSelectionList ed$list() {
      return this.serverSelectionList;
   }

   @Override
   public Button ed$selectButton() {
      return this.selectButton;
   }
}
