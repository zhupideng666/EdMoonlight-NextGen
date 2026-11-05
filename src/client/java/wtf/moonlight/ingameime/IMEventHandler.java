package wtf.moonlight.ingameime;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface IMEventHandler {
   IMStates onScreenClose();

   IMStates onControlFocus(@NotNull Object var1, boolean var2);

   IMStates onScreenOpen(@Nullable Object var1);

   IMStates onToggleKey();

   IMStates onMouseMove();
}
