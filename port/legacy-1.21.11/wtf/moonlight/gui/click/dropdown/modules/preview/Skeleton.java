// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.click.dropdown.modules.preview;



import wtf.moonlight.util.render.legacy.GL11;

/** 原版玩家模型的关节骨骼（模型空间，单位格），在 {@link Scene#overlay} 里画：随视角转动、透视（不被身体遮挡）。 */
final class Skeleton {
   private static final float[][] JOINTS = {
      {0.0F, 1.5F, 0.0F},      // 0 颈
      {0.0F, 0.75F, 0.0F},     // 1 腰
      {-0.375F, 1.5F, 0.0F},   // 2 左肩
      {0.375F, 1.5F, 0.0F},    // 3 右肩
      {-0.375F, 0.8F, 0.0F},   // 4 左手
      {0.375F, 0.8F, 0.0F},    // 5 右手
      {-0.125F, 0.75F, 0.0F},  // 6 左胯
      {0.125F, 0.75F, 0.0F},   // 7 右胯
      {-0.125F, 0.0F, 0.0F},   // 8 左脚
      {0.125F, 0.0F, 0.0F}     // 9 右脚
   };
   private static final int[][] BONES = {{0, 1}, {2, 3}, {2, 4}, {3, 5}, {6, 7}, {6, 8}, {7, 9}};

   private Skeleton() {
   }

   /** width = 模块的 Skeletons Width（游戏里的线宽，像素）。 */
   static void draw(float width, int argb) {
      Fx3D.depth(false);
      GL11.glEnable(GL11.GL_LINE_SMOOTH);
      GL11.glLineWidth(Math.max(1.0F, width * 1.2F));
      Fx3D.color(argb);
      GL11.glBegin(GL11.GL_LINES);
      for (int[] b : BONES) {
         GL11.glVertex3f(JOINTS[b[0]][0], JOINTS[b[0]][1], JOINTS[b[0]][2]);
         GL11.glVertex3f(JOINTS[b[1]][0], JOINTS[b[1]][1], JOINTS[b[1]][2]);
      }

      GL11.glEnd();
      GL11.glDisable(GL11.GL_LINE_SMOOTH);
   }
}
