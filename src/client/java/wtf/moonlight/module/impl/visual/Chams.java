package wtf.moonlight.module.impl.visual;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.awt.Color;
import wtf.moonlight.module.values.ModeNames;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Chams",
   category = Categor.Visual
)
public class Chams extends Module {
   private final ListValue mode = new ListValue("Mode", new String[]{"Color", "CSGO", "Normal (Classic)", "Colored (Classic)"}, "Color", this);
   private final ColorValue visibleColorValue = new ColorValue("Visible", Color.RED, this, () -> !this.isClassic());
   private final ColorValue invisibleColorValue = new ColorValue("Invisible", Color.GREEN, this, () -> !this.isClassic());
   private final BoolValue rainbow = new BoolValue("Rainbow", false, this, () -> !this.isClassic());
  // Classic Colored 模式的设置（ClassicChams，钩子在 RendererLivingEntity.doRender）
   public final ColorValue xyChamsColor = new ColorValue("Chams Color", Color.RED, this, () -> this.mode.is("Colored (Classic)"));
   public final BoolValue xyFlat = new BoolValue("Flat", false, this, () -> this.mode.is("Colored (Classic)"));
   public final BoolValue xyTeamColor = new BoolValue("Team Color", false, this, () -> this.mode.is("Colored (Classic)"));
   public final SliderValue xyAlpha = new SliderValue("Alpha", 170.0F, 0.0F, 255.0F, 1.0F, this, () -> this.mode.is("Colored (Classic)"));

   public boolean isClassic() {
      return ModeNames.hasTag(this.mode.getValue(), ModeNames.TAG_CLASSIC);
   }

   public boolean isValid(Entity entity) {
      if (entity.isInvisible()) {
         return false;
      } else if (entity.isRemoved() || entity.isInvisible()) {
         return false;
      } else if (!(entity instanceof Player)) {
         return false;
      } else {
         return entity == mc.player ? !mc.options.getCameraType().isFirstPerson() : !entity.getDisplayName().getString().contains("[NPC");
      }
   }

  /**
  * 1.8 RendererLivingEntity.renderModel, modes Color / CSGO: the body untextured in the invisible colour without depth
  * (through walls), then in the visible colour with depth. Lighting stays on for CSGO. Layers (armour …) stay vanilla.
  * Returns false when vanilla should submit the model.
  */
   public boolean submitModel(net.minecraft.client.model.EntityModel model, net.minecraft.client.renderer.entity.state.LivingEntityRenderState state,
                              com.mojang.blaze3d.vertex.PoseStack pose, net.minecraft.client.renderer.SubmitNodeCollector collector, int light, int overlay,
                              net.minecraft.client.renderer.rendertype.RenderType vanilla) {
      if (!this.isEnabled() || !(this.mode.is("Color") || this.mode.is("CSGO"))) {
         return false;
      }
      Entity entity = RenderStates.entity(state);
      if (entity == null || !this.isValid(entity)) {
         return false;
      }

      boolean lit = this.mode.is("CSGO");
      long ms = this.getModule(wtf.moonlight.module.impl.display.Interface.class).speedValue.getValue().longValue() * 15L;
      int rainbowColor = wtf.moonlight.util.render.ColorUtil.getRainbow(925, (int)(System.currentTimeMillis() / ms));
      int invisible = this.rainbow.get() ? rainbowColor : this.invisibleColorValue.get().getRGB();
      int visible = this.rainbow.get() ? rainbowColor : this.visibleColorValue.get().getRGB();
  // 1.8 forced the lightmap to full bright (240, 240)
      int fullBright = net.minecraft.util.LightCoordsUtil.FULL_BRIGHT;
      collector.submitModel(model, state, pose, lit ? wtf.moonlight.util.render.entity.EntityFx.CHAMS_LIT_WALL : wtf.moonlight.util.render.entity.EntityFx.CHAMS_FLAT_WALL,
         fullBright, overlay, invisible, null, 0, null);
      collector.submitModel(model, state, pose, lit ? wtf.moonlight.util.render.entity.EntityFx.CHAMS_LIT : wtf.moonlight.util.render.entity.EntityFx.CHAMS_FLAT,
         fullBright, overlay, visible, null, 0, null);
      wtf.moonlight.util.render.entity.EntityFx.submitOutline(model, state, pose, collector, vanilla, light, overlay);
      return true;
   }

   public ListValue getModeValue() {
      return this.mode;
   }

   public ColorValue getVisibleColorValue() {
      return this.visibleColorValue;
   }

   public ColorValue getInvisibleColorValue() {
      return this.invisibleColorValue;
   }

   public BoolValue getRainbow() {
      return this.rainbow;
   }
}
