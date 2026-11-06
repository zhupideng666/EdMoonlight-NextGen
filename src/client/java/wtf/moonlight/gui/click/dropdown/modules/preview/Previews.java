package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.module.Module;
import wtf.moonlight.module.impl.visual.Animations;
import wtf.moonlight.module.impl.visual.Breadcrumbs;
import wtf.moonlight.module.impl.visual.Chams;
import wtf.moonlight.module.impl.visual.ChestESP;
import wtf.moonlight.module.impl.visual.ChinaHat;
import wtf.moonlight.module.impl.visual.DamageParticles;
import wtf.moonlight.module.impl.visual.DeadEffect;
import wtf.moonlight.module.impl.visual.ESP2D;
import wtf.moonlight.module.impl.visual.EnchantGlint;
import wtf.moonlight.module.impl.visual.GlowESP;
import wtf.moonlight.module.impl.visual.HitBubbles;
import wtf.moonlight.module.impl.visual.HitParticles;
import wtf.moonlight.module.impl.visual.ItemESP;
import wtf.moonlight.module.impl.visual.JumpCircles;
import wtf.moonlight.module.impl.visual.MotionBlur;
import wtf.moonlight.module.impl.visual.NameTags;
import wtf.moonlight.module.impl.visual.TargetESP;
import wtf.moonlight.module.impl.visual.TargetHUD;
import wtf.moonlight.module.impl.visual.Trajectories;

/**
 * 模块 → 预览的登记表。每个有渲染效果的 Visual / Display 模块在这里对应一个 {@link Preview} 子类。
 * 没有预览的：NoRender（只是隐藏开关列表）、ClickGUI（就是界面本身），以及按用户要求去掉的 Atmosphere / BedPlates / Brightness / Camera / DashTrail / LineGlyphs / Particles / RealHandItemOverlay / FireFlies，以及 Display 分类的全部模块。
 */
public final class Previews {
   private Previews() {
   }

   /** 当前是否在画预览场景里的自己（饰品层据此区分预览与世界）。 */
   public static boolean rendering() {
      return ScenePose.rendering;
   }

   static Preview create(Module m) {
      return switch (m) {
         // 玩家身上 / 周围
         case ESP2D e -> new Esp2DPreview(e);
         case GlowESP g -> new GlowEspPreview(g);
         case NameTags n -> new NameTagsPreview(n);
         case ChinaHat h -> new ChinaHatPreview(h);
         case Chams c -> new ChamsPreview(c);
         case TargetESP t -> new TargetEspPreview(t);
         case JumpCircles j -> new JumpCirclesPreview(j);
         case Breadcrumbs b -> new BreadcrumbsPreview(b);
         case HitParticles h -> new HitParticlesPreview(h);
         case HitBubbles h -> new HitBubblesPreview(h);
         case DamageParticles d -> new DamageParticlesPreview(d);
         case DeadEffect d -> new DeadEffectPreview(d);
         case Trajectories t -> new TrajectoriesPreview(t);
         // 方块 / 物品
         case ChestESP c -> new ChestEspPreview(c);
         case ItemESP i -> new ItemEspPreview(i);
         case EnchantGlint e -> new EnchantGlintPreview(e);
         case Animations a -> new AnimationsPreview(a);
         // 画面
         case MotionBlur mb -> new MotionBlurPreview(mb);
         // HUD
         case TargetHUD t -> new TargetHudPreview(t);
         default -> null;
      };
   }
}
