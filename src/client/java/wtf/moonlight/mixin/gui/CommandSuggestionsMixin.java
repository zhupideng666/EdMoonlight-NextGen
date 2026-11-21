package wtf.moonlight.mixin.gui;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import wtf.moonlight.Client;

@Mixin(CommandSuggestions.class)
public abstract class CommandSuggestionsMixin {
   @Shadow
   @Final
   private EditBox input;
   @Shadow
   private @Nullable CompletableFuture<Suggestions> pendingSuggestions;
   @Shadow
   private @Nullable ParseResults<ClientSuggestionProvider> currentParse;
   @Shadow
   private CommandSuggestions.@Nullable SuggestionsList suggestions;

   @Shadow
   public abstract void showSuggestions(boolean immediateNarration);

   @Inject(method = "updateCommandInfo", at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/StringReader;canRead()Z", remap = false), cancellable = true)
   private void ed$clientCommandSuggestions(CallbackInfo ci) {
      String value = this.input.getValue();
      if (!value.startsWith(".")) {
         return;
      }

      CompletableFuture<Suggestions> future = Client.INSTANCE.getCommandManager().autoComplete(value, this.input.getCursorPosition());
      this.pendingSuggestions = future;
      future.thenRun(() -> {
         if (this.pendingSuggestions == future && future.isDone() && this.suggestions == null) {
            this.showSuggestions(false);
         }
      });
      this.currentParse = null;
      ci.cancel();
   }
}
