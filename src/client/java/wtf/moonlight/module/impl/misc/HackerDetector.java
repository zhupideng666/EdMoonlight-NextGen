// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;

import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.world.entity.player.Player;

import com.cubk.EventTarget;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import wtf.moonlight.Client;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.events.player.UpdateEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.AntiBot;
import wtf.moonlight.module.impl.misc.hackerdetector.Check;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.AngleCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.AutoBlockCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.LegitScaffoldCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.MotionCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.NoFallCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.NoSlowCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.OmniSprintCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.ScaffoldCheck;
import wtf.moonlight.module.impl.misc.hackerdetector.impl.VelocityCheck;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;

@ModuleInfo(
   name = "HackerDetector",
   category = Categor.Misc
)
public class HackerDetector extends Module {
   public final MultiBoolValue options = new MultiBoolValue(
      "Detects",
      Arrays.asList(
         new BoolValue("Angle", false),
         new BoolValue("Auto Block", false),
         new BoolValue("Legit Scaffold", false),
         new BoolValue("Invalid motion", false),
         new BoolValue("No Fall", false),
         new BoolValue("No Slow", false),
         new BoolValue("Scaffold", false),
         new BoolValue("Velocity", false),
         new BoolValue("Omni Sprint", false)
      ),
      this
   );
   public final BoolValue selfCheck = new BoolValue("Self", false, this);
   private final Set<Player> hackers = new HashSet<>();
   private final ArrayList<Check> checks = new ArrayList<>();

   public HackerDetector() {
      this.addChecks(
         new AngleCheck(),
         new AutoBlockCheck(),
         new LegitScaffoldCheck(),
         new MotionCheck(),
         new NoFallCheck(),
         new NoSlowCheck(),
         new ScaffoldCheck(),
         new VelocityCheck(),
         new OmniSprintCheck()
      );
   }

   @EventTarget
   public void onUpdate(UpdateEvent event) {
      for (Player player : mc.level.players()) {
         for (Check check : this.checks) {
            if ((this.selfCheck.get() || player != mc.player)
               && !player.isRemoved()
               && !Client.INSTANCE.getFriendManager().isFriend(player)
               && (!this.isEnabled(AntiBot.class) || !this.getModule(AntiBot.class).bots.contains(player))
               && this.options.isEnabled(check.getName())) {
               check.onUpdate(player);
            }
         }
      }
   }

   @EventTarget
   public final void onPacketReceive(PacketEvent event) {
      if (event.getState() == PacketEvent.State.INCOMING) {
         if (event.getPacket() instanceof ClientboundMoveEntityPacket || event.getPacket() instanceof ClientboundTeleportEntityPacket) {
            for (Player player : mc.level.players()) {
               for (Check check : this.checks) {
                  if ((this.selfCheck.get() || player != mc.player)
                     && !player.isRemoved()
                     && !Client.INSTANCE.getFriendManager().isFriend(player)
                     && (!this.isEnabled(AntiBot.class) || !this.getModule(AntiBot.class).isBot(player))
                     && this.options.isEnabled(check.getName())) {
                     check.onPacketReceive(event, player);
                  }
               }
            }
         }
      }
   }

   @Override
   public void onDisable() {
      this.hackers.clear();
   }

   public void addChecks(Check... checks) {
      this.checks.addAll(Arrays.asList(checks));
   }

   public void mark(Player ent) {
      this.hackers.add(ent);
   }

   public boolean isHacker(Player ent) {
      for (Player hacker : this.hackers) {
         if (ent.getName().equals(hacker.getName())) {
            return true;
         }
      }

      return false;
   }
}
