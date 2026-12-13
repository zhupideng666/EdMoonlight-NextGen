package wtf.moonlight.gui.loadout;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.module.impl.player.loadout.tree.TreeNode;

/**
 * 一条主干的横向树布局（世界坐标）：主干在最左，每一层向右一列；叶子（或折叠的节点）各占一行，父节点竖直居中在子节点之间。
 */
final class MapLayout {
   static final float NODE_W = 124.0F;
   static final float NODE_H = 24.0F;
   static final float COL = 156.0F;
   static final float ROW = 32.0F;

   /** 节点矩形 {x, y, w, h}。 */
   final Map<TreeNode, float[]> rects = new IdentityHashMap<>();
   /** 画的顺序（父节点在前）。 */
   final List<TreeNode> order = new ArrayList<>();
   private float cursor;

   void build(TreeNode branch) {
      this.rects.clear();
      this.order.clear();
      this.cursor = 0.0F;
      if (branch != null) {
         this.place(branch, 0);
      }
   }

   /** 摆好节点和它的子树，返回节点中心 y。 */
   private float place(TreeNode node, int depth) {
      float x = depth * COL;
      this.order.add(node);
      float cy;
      if (node.children.isEmpty() || node.collapsed) {
         cy = this.cursor + NODE_H / 2.0F;
         this.cursor += ROW;
      } else {
         float a = Float.NaN;
         float b = 0.0F;
         for (TreeNode child : node.children) {
            float c = this.place(child, depth + 1);
            if (Float.isNaN(a)) {
               a = c;
            }
            b = c;
         }
         cy = (a + b) / 2.0F;
      }
      this.rects.put(node, new float[]{x, cy - NODE_H / 2.0F, NODE_W, NODE_H});
      return cy;
   }

   float[] rect(TreeNode node) {
      return this.rects.get(node);
   }

   /** 世界坐标下命中的节点（后画的优先），没有返回 null。 */
   TreeNode hit(float wx, float wy) {
      for (int i = this.order.size() - 1; i >= 0; i--) {
         TreeNode n = this.order.get(i);
         float[] r = this.rects.get(n);
         if (wx >= r[0] && wx <= r[0] + r[2] && wy >= r[1] && wy <= r[1] + r[3]) {
            return n;
         }
      }
      return null;
   }

   /** 节点右边按钮的屏幕排布（不随缩放变化）：间隙、圆钮半径、两钮间距。 */
   static final float BTN_GAP = 4.0F;
   static final float BTN_R = 5.5F;
   static final float BTN_SPACING = 3.0F;
   /** 按钮区的屏幕宽度：间隙 + 两个圆钮 + 间距 + 2 余量。 */
   static final float BUTTONS_W = BTN_GAP + BTN_R * 4.0F + BTN_SPACING + 2.0F;

   /**
    * 按钮的缩放：放大时保持屏幕大小不变，缩小时跟着地图一起缩（BUTTONS_W × zoom 始终小于列间隙 32 × zoom，
    * 不会压到下一列的节点）。
    */
   static float buttonScale(float zoom) {
      return Math.min(1.0F, zoom);
   }

   /** 第 slot 个按钮（0 = "+"，1 = 折叠）中心离节点右边的屏幕距离。 */
   static float buttonOffset(int slot, float zoom) {
      return (BTN_GAP + BTN_R + slot * (BTN_R * 2.0F + BTN_SPACING)) * buttonScale(zoom);
   }

   /**
    * 鼠标所在的节点，范围包括节点右边的按钮区：鼠标从节点移到"+"上时按钮不会消失。
    * 先找节点本身，没有再找按钮区，避免按钮区盖住紧挨着的节点。
    */
   TreeNode hitWithButtons(float wx, float wy, float zoom) {
      TreeNode n = this.hit(wx, wy);
      if (n != null) {
         return n;
      }
      for (int i = this.order.size() - 1; i >= 0; i--) {
         TreeNode node = this.order.get(i);
         float[] r = this.rects.get(node);
         float right = r[0] + r[2];
         float s = buttonScale(zoom);
         float halfH = Math.max(r[3] / 2.0F + 2.0F, (BTN_R * s + 1.5F) / zoom);
         float cy = r[1] + r[3] / 2.0F;
         if (wx > right && wx <= right + BUTTONS_W * s / zoom && wy >= cy - halfH && wy <= cy + halfH) {
            return node;
         }
      }
      return null;
   }

   /** 节点右侧"+"圆钮的中心。 */
   static float[] plus(float[] r) {
      return new float[]{r[0] + r[2] + 9.0F, r[1] + r[3] / 2.0F};
   }

   /** 节点左侧折叠钮的中心。 */
   static float[] fold(float[] r) {
      return new float[]{r[0] - 8.0F, r[1] + r[3] / 2.0F};
   }
}
