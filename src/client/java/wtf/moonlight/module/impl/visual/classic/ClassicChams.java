package wtf.moonlight.module.impl.visual.classic;

import com.mojang.blaze3d.vertex.PoseStack;
import java.awt.Color;
import net.minecraft.ChatFormatting;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import wtf.moonlight.Client;
import wtf.moonlight.module.impl.visual.Chams;
import wtf.moonlight.util.misc.InstanceAccess;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.entity.EntityFx;
import wtf.moonlight.module.impl.visual.RenderStates;
import wtf.moonlight.util.render.entity.RemappingCollector;

/**
 * Classic的 Normal / Colored 两种透视，按同样的绘制顺序实现（原版挂在 EventRLE）：
 * - Normal：模型渲染前开 polygon offset(1, -1100000) 让整个玩家（含盔甲层）穿墙显示，渲染完关掉；
 * - Colored：取消原渲染，关深度画一遍纯色模型、开深度再画一遍，然后画盔甲等层。
 * EdMoonlight 1.21：polygon offset 变成同一渲染类型加深度偏移的变体（{@link #collector}，套在整个实体上）；
 * Colored 的两遍纯色模型由 {@link #submitModel} 提交，层照常画。
 * 原版第二遍 glColor4f((float)rgb, ...) 的写法照抄（颜色被夹成 0，即黑色叠加）。
 */
public final class ClassicChams implements InstanceAccess {
   private ClassicChams() {
   }

   private static Chams chams() {
      return Client.INSTANCE.getModuleManager().getModule(Chams.class);
   }

  /** 模块开着且当前是 Classic 的两种模式之一：渲染状态/实体查找不便宜，先做这个廉价判断。 */
   private static boolean classicOn() {
      Chams c = chams();
      return c != null && c.isEnabled() && c.isClassic();
   }

   private static boolean normalMode() {
      return !chams().getModeValue().is("Colored (Classic)");
   }

  /** 两种模式都只作用于其它玩家。 */
   private static boolean active(Entity entity) {
      return entity instanceof Player && entity != mc.player;
   }

  /** Normal：整个实体（模型 + 层）走深度偏移的渲染类型。 */
   public static SubmitNodeCollector collector(LivingEntityRenderState state, SubmitNodeCollector collector) {
      if (!classicOn() || !normalMode()) {
         return collector;
      }

      return active(RenderStates.entity(state)) ? new RemappingCollector(collector, EntityFx::throughWalls) : collector;
   }

  /**
  * Normal：主模型的渲染类型换成同管线的深度偏移变体（1.8 glPolygonOffset 包住整个实体）。
  * 其它模式返回原类型，由 {@link #submitModel} / 原版继续提交。
  */
   public static RenderType renderType(LivingEntityRenderState state, RenderType vanilla) {
      if (vanilla == null || !classicOn() || !normalMode()) {
         return vanilla;
      }

      return active(RenderStates.entity(state)) ? EntityFx.throughWalls(vanilla) : vanilla;
   }

  /** Colored：两遍纯色模型（先无深度、后有深度）。返回 true 表示已提交，原版不再提交模型；层照常。 */
   public static boolean submitModel(EntityModel model, LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, int light, int overlay,
                                     RenderType vanilla) {
      if (!classicOn() || normalMode() || !active(RenderStates.entity(state))) {
         return false;
      }

      Entity entity = RenderStates.entity(state);
      Chams c = chams();
      int alpha = c.xyAlpha.getValue().intValue();
      boolean lit = !c.xyFlat.get();
      Color teamColor = null;
      int first;
      if (c.xyTeamColor.get()) {
         first = new Color(255, 0, 0, alpha).getRGB();
         String text = RenderUtil.legacyText(((LivingEntity)entity).getDisplayName());

         for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '§' && i + 1 < text.length()) {
               char oneMore = Character.toLowerCase(text.charAt(i + 1));
               int colorCode = "0123456789abcdefklmnorg".indexOf(oneMore);
               if (colorCode < 16) {
                  if (colorCode >= 0) {
                     ChatFormatting formatting = ChatFormatting.getByCode(oneMore);
                     Color newCol = teamColor = new Color(fontColor(formatting));
                     first = new Color(newCol.getRed(), newCol.getGreen(), newCol.getBlue(), alpha).getRGB();
                  } else {
  // 原版 colorCode[-1] 抛 ArrayIndexOutOfBounds → 红色
                     first = new Color(255, 0, 0, alpha).getRGB();
                  }
               }
            }
         }
      } else {
         Color base = c.xyChamsColor.getValue();
         first = new Color(base.getRed(), base.getGreen(), base.getBlue(), alpha).getRGB();
      }

      int second;
      if (c.xyTeamColor.get() && teamColor != null) {
         second = new Color(teamColor.getRed(), teamColor.getGreen(), teamColor.getBlue(), alpha).getRGB();
      } else {
         float v = Math.max(0.0F, Math.min(1.0F, (float)c.xyChamsColor.getValue().getRGB()));
         second = new Color(v, v, v, alpha / 255.0F).getRGB();
      }

      collector.submitModel(model, state, pose, lit ? EntityFx.CHAMS_LIT_WALL : EntityFx.CHAMS_FLAT_WALL, light, overlay, first, null, 0, null);
      collector.submitModel(model, state, pose, lit ? EntityFx.CHAMS_LIT : EntityFx.CHAMS_FLAT, light, overlay, second, null, 0, null);
      EntityFx.submitOutline(model, state, pose, collector, vanilla, light, overlay);
      return true;
   }

  /** 1.8 FontRenderer.getColorCode: RGB of a colour code (formatting codes have none in 1.8 either → white). */
   private static int fontColor(ChatFormatting formatting) {
      net.minecraft.network.chat.TextColor color = formatting == null ? null : net.minecraft.network.chat.TextColor.fromLegacyFormat(formatting);
      return color == null ? 0xFFFFFF : color.getValue();
   }
}
