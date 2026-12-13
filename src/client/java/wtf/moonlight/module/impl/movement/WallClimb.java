// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.movement;



import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.movement.wallclimb.GrimWallClimb;
import wtf.moonlight.module.submode.ModeHost;
import wtf.moonlight.module.values.impl.ListValue;

/** Prime WallClimb 父模块的最小实现，仅用于承载 PrimeGrim 礼包的 GrimWallClimb。 */
@ModuleInfo(
   name = "WallClimb",
   category = Categor.Movement
)
public class WallClimb extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Grim", "Vulcan 2.8.8", "Edge"}, "Grim", this);
   private final ModeHost riseModes = ModeHost.of(this, this.mode);
   {
      this.riseModes.add(new GrimWallClimb("Grim", this));
  //  (CCBlueX) SpiderVulcan288
      this.riseModes.add(new wtf.moonlight.module.impl.movement.wallclimb.VulcanWallClimb("Vulcan 2.8.8", this));
  // Edge 3.0.0 ShiftRecode Spider "Test": ground-spoof jump climb
      this.riseModes.add(new wtf.moonlight.module.impl.movement.wallclimb.EdgeWallClimb("Edge", this));
   }

   @Override
   public void onEnable() {
      this.setTag(this.mode.getValue());
   }
}
