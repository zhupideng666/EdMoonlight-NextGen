package wtf.moonlight.mixin.gui;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.options.controls.KeyBindsList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import wtf.moonlight.gui.ext.KeyBindsExt;

@Mixin(KeyBindsList.KeyEntry.class)
public abstract class KeyBindsKeyEntryMixin implements KeyBindsExt.Key {
   @Shadow
   @Final
   private KeyMapping key;
   @Shadow
   @Final
   private Component name;
   @Shadow
   @Final
   private Button changeButton;
   @Shadow
   @Final
   private Button resetButton;
   @Shadow
   private boolean hasCollision;

   @Override
   public KeyMapping ed$key() {
      return this.key;
   }

   @Override
   public Component ed$name() {
      return this.name;
   }

   @Override
   public Button ed$change() {
      return this.changeButton;
   }

   @Override
   public Button ed$reset() {
      return this.resetButton;
   }

   @Override
   public boolean ed$collision() {
      return this.hasCollision;
   }
}
