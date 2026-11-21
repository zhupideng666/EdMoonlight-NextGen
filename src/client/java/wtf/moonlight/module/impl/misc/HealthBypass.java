package wtf.moonlight.module.impl.misc;

import com.cubk.EventTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.Scoreboard;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

@ModuleInfo(
   name = "HealthBypass",
   category = Categor.Misc
)
public final class HealthBypass extends Module {
   private static final float MIN_ALIVE_HEALTH = 0.1F;
   private final ListValue mode = new ListValue("Mode", new String[]{"Below Name"}, "Below Name", this);

   @EventTarget
   public void onTick(TickEvent event) {
      this.setTag(this.mode.getValue());
      if (mc.player == null || mc.level == null || !this.mode.is("Below Name")) {
         return;
      }

      Scoreboard scoreboard = mc.level.getScoreboard();
      Objective objective = scoreboard.getDisplayObjective(DisplaySlot.BELOW_NAME);
      for (Player player : mc.level.players()) {
         if (player == mc.player || player.isRemoved() || player.isDeadOrDying()) {
            continue;
         }

         // Servers may mask entity health as 20. Always re-read the score, including after our own setHealth.
         ReadOnlyScoreInfo score = objective == null ? null : scoreboard.getPlayerScoreInfo(player, objective);
         float health = player.getHealth();
         if (score != null) {
            // Scores may round down to zero or arrive late. They must not start a local death animation.
            health = Math.max(MIN_ALIVE_HEALTH, score.value());
         } else if (health <= 0.6F) {
            health = 20.0F;
         }

         player.setHealth(health);
      }
   }
}
