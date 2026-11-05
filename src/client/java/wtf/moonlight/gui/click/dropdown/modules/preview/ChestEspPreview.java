// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.gui.click.dropdown.DropdownGUI;
import wtf.moonlight.module.impl.visual.ChestESP;

/**
 * ChestESP：一只真实的箱子（原版箱子模型 + 贴图，同 TileEntityChestRenderer 的变换），外面套模块的透视方框
 * （Filled 半透明面 / Outline 2 像素棱线，颜色 = Color 或 Sync Color 的主题色）。
 * 箱子每 6 秒循环一次：关着 → 开盖 → 停一会 → 合上；开过之后方框换成 Opened Color（游戏里 ChestStealer 记下的“已开过的箱子”同样一直保持），
 * 循环回到开头时淡回未开状态。不画玩家，拖动转视角。
 */
final class ChestEspPreview extends PlayerPreview {
   private static final float CYCLE = 6.0F;
   private final ChestESP esp;

   ChestEspPreview(ChestESP esp) {
      super(esp, 22.0F);
      this.esp = esp;
      this.scene.player = false;
      this.blockSize = 64.0F;
      this.feetMargin = 34.0F;
   }

   @Override
   public float height() {
      return 150.0F;
   }

   @Override
   public String[] chips() {
      return null;
   }

   @Override
   public String subtitle() {
      return this.opened() > 0.5F ? "Opened" : "Unopened";
   }

   /** 本循环里的开盖进度 0..1。 */
   private float lid() {
      float t = this.scene.seconds() % CYCLE;
      if (t < 1.6F) {
         return 0.0F;
      } else if (t < 2.1F) {
         return (t - 1.6F) / 0.5F;
      } else if (t < 3.6F) {
         return 1.0F;
      } else if (t < 4.1F) {
         return 1.0F - (t - 3.6F) / 0.5F;
      }

      return 0.0F;
   }

   /** 方框“已开过”的程度 0..1：开盖时变过去，循环末尾 0.4 秒淡回。 */
   private float opened() {
      float t = this.scene.seconds() % CYCLE;
      if (t < 1.6F) {
         return 0.0F;
      } else if (t < 1.85F) {
         return (t - 1.6F) / 0.25F;
      } else if (t > CYCLE - 0.4F) {
         return (CYCLE - t) / 0.4F;
      }

      return 1.0F;
   }

   private int closedColor() {
      return this.esp.syncColor.get() ? PreviewUtil.withAlpha(PreviewUtil.theme(0), 150.0F / 255.0F) : this.esp.color.getValue().getRGB();
   }

   @Override
   protected void fx3d(Stage s) {
      PreviewModels.beginSolid(this.scene);
      try {
         // 箱子方块占 [-0.5, 0.5] × [0, 1] × [-0.5, 0.5]，锁扣朝镜头
         PreviewModels.chest(-0.5F, 0.0F, -0.5F, this.lid());
      } finally {
         PreviewModels.endSolid();
      }
   }

   @Override
   protected void overlay(Stage s) {
      // 游戏里的方框关深度测试（透视），这里同样画在最上层
      int c = PreviewGl.lerp(this.closedColor(), this.esp.openedColor.getValue().getRGB(), this.opened());
      boolean filled = this.esp.filled.get();
      boolean outline = this.esp.outline.get();
      if (!filled && !outline) {
         return;
      }

      // 线宽：游戏里 glLineWidth(2) 物理像素
      float width = 2.0F / Math.max(0.5F, DropdownGUI.currentPixelScale());
      this.scene.overlay(s, () -> Fx3D.box(-0.5F, 0.0F, -0.5F, 0.5F, 1.0F, 0.5F, filled ? c : 0, outline ? c : 0, width));
   }
}
