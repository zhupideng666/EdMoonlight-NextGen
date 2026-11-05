package wtf.moonlight.ingameime;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public enum IMStates implements IMEventHandler {
   Disabled {
      @Override
      public IMStates onControlFocus(@NotNull Object control, boolean focused) {
         if (focused) {
            ActiveControl = control;
            Internal.setActivated(true);
            return OpenedAuto;
         } else {
            return this;
         }
      }

      @Override
      public IMStates onToggleKey() {
         Internal.setActivated(true);
         return OpenedManual;
      }
   },
   OpenedManual {
      @Override
      public IMStates onControlFocus(@NotNull Object control, boolean focused) {
         return this;
      }

      @Override
      public IMStates onMouseMove() {
         if (!Config.TurnOffOnMouseMove.getBoolean()) {
            return this;
         } else {
            Internal.setActivated(false);
            return Disabled;
         }
      }
   },
   OpenedAuto {
      @Override
      public IMStates onControlFocus(@NotNull Object control, boolean focused) {
         if (!focused && control != ActiveControl) {
            return this;
         } else if (!focused) {
            Internal.setActivated(false);
            return Disabled;
         } else {
            if (ActiveControl != control) {
               ActiveControl = control;
               Internal.setActivated(true);
               ClientProxy.Screen.WInputMode.setActive(true);
            }

            return this;
         }
      }
   };

   @Nullable
   public static Object ActiveScreen = null;
   @Nullable
   public static Object ActiveControl = null;

   private IMStates() {
   }

   @Override
   public IMStates onScreenClose() {
      Internal.setActivated(false);
      ActiveScreen = null;
      return Disabled;
   }

   @Override
   public IMStates onScreenOpen(Object screen) {
      if (ActiveScreen == screen) {
         return this;
      } else {
         ActiveScreen = screen;
         return this;
      }
   }

   @Override
   public IMStates onMouseMove() {
      return this;
   }

   @Override
   public IMStates onToggleKey() {
      Internal.setActivated(false);
      return Disabled;
   }
}
