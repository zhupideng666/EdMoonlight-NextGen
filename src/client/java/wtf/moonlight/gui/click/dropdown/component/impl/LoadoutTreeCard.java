package wtf.moonlight.gui.click.dropdown.component.impl;

import java.awt.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.gui.click.Component;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.gui.click.dropdown.modules.Widgets;
import wtf.moonlight.gui.loadout.LoadoutWindow;
import wtf.moonlight.module.impl.player.InvManager;
import wtf.moonlight.module.impl.player.loadout.tree.LoadoutTree;
import wtf.moonlight.module.impl.player.loadout.tree.TreeEval;
import wtf.moonlight.module.impl.player.loadout.tree.TreeNode;
import wtf.moonlight.module.values.impl.LoadoutValue;
import wtf.moonlight.util.render.RenderUtil;

/**
 * InvManager 面板里的快捷栏卡片：9 个格子显示这一轮规则树会放进去的物品（背包里没有时显示链里第一个物品的淡图标），
 * 下面是"保留 / 丢弃"两颗胶囊。每个格子和胶囊各有自己的规则面板：点哪个打开哪个，再点一次关掉；右键格子清空该格子的规则。
 */
public class LoadoutTreeCard extends Component {
   /** 标题行高（同模式设置的名称行）。 */
   private static final float LABEL_H = Chips.LABEL_H;
   private static final float CELL_GAP = 3.0F;
   private static final float CHIP_ROW = 16.0F;
   private static final float BOTTOM = 4.0F;

   private final LoadoutValue setting;
   private final float[][] chipRects = new float[2][];

   public LoadoutTreeCard(LoadoutValue setting) {
      this.setting = setting;
   }

   private InvManager inv() {
      return (InvManager)this.setting.module();
   }

   private float innerX() {
      return this.getX() + DropdownStyle.SET_PAD;
   }

   private float innerW() {
      return this.getWidth() - DropdownStyle.SET_PAD * 2.0F;
   }

   private float cellSize() {
      return Math.max(8.0F, (this.innerW() - CELL_GAP * (LoadoutTree.SLOTS - 1)) / LoadoutTree.SLOTS);
   }

   private float[] cellRect(int i) {
      float c = this.cellSize();
      return new float[]{this.innerX() + i * (c + CELL_GAP), this.getY() + LABEL_H, c, c};
   }

   @Override
   public float getHeight() {
      return LABEL_H + this.cellSize() + CHIP_ROW + BOTTOM;
   }

   @Override
   public void drawScreen(int mouseX, int mouseY) {
      this.setHeight(this.getHeight());
      // 名称行和其他设置一样：Inter 14、TEXT_DIM，右侧淡色提示
      DropdownFont label = DropdownStyle.label();
      DropdownFont small = DropdownStyle.small();
      float labelCy = this.getY() + LABEL_H / 2.0F + 0.5F;
      label.drawString("Loadout", this.innerX(), DropdownStyle.textY(label, labelCy), DropdownStyle.TEXT_DIM.getRGB());
      String hint = "Click a slot to edit";
      float hw = small.getStringWidth(hint);
      if (label.getStringWidth("Loadout") + 8.0F + hw <= this.innerW()) {
         small.drawString(hint, this.innerX() + this.innerW() - hw, DropdownStyle.textY(small, labelCy), DropdownStyle.TEXT_FAINT.getRGB());
      }

      TreeEval eval = this.inv().eval();
      LoadoutTree tree = eval.tree();
      int[] plan = Minecraft.getInstance().player == null ? null : eval.planHotbar(Minecraft.getInstance().player.getInventory());
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         this.drawCell(i, tree.slot(i), plan == null ? -1 : plan[i], mouseX, mouseY);
      }

      float cy = this.getY() + LABEL_H + this.cellSize() + CHIP_ROW / 2.0F + 1.0F;
      String[] texts = {"Keep " + tree.keep().children.size(), "Toss " + tree.toss().children.size()};
      String[] keys = {"keep", "toss"};
      float x = this.innerX();
      for (int i = 0; i < texts.length; i++) {
         // 与模式设置的胶囊（Chips）同尺寸：打开着的那条主干显示为选中
         float w = Chips.font().getStringWidth(texts[i]) + Chips.PAD_X * 2.0F;
         float[] r = {x, cy - Chips.H / 2.0F, w, Chips.H};
         boolean hover = Widgets.inside(r, mouseX, mouseY);
         Chips.drawChip(texts[i], r, keys[i].equals(LoadoutWindow.openKey()) ? 1.0F : 0.0F, hover);
         this.chipRects[i] = r;
         LoadoutWindow.source(keys[i], r[0], r[1], r[2], r[3]);
         x += w + Chips.GAP;
      }
   }

   private void drawCell(int index, TreeNode branch, int planned, int mouseX, int mouseY) {
      float[] r = this.cellRect(index);
      float c = r[2];
      // 规则窗口从这个格子长出来、收回到这里
      LoadoutWindow.source("slot" + index, r[0], r[1], r[2], r[3]);
      boolean hover = Widgets.inside(r, mouseX, mouseY) || ("slot" + index).equals(LoadoutWindow.openKey());
      boolean assigned = !branch.children.isEmpty();
      ItemStack shown = ItemStack.EMPTY;
      boolean ghost = false;
      if (planned >= 0 && Minecraft.getInstance().player != null) {
         shown = Minecraft.getInstance().player.getInventory().getItem(planned);
      }
      if (shown.isEmpty() && assigned) {
         shown = branch.icon();
         ghost = true;
      }

      if (hover) {
         DropdownStyle.round(r[0] - 1.0F, r[1] - 1.0F, c + 2.0F, c + 2.0F, 4.0F, Widgets.accent(120));
      }
      Color bg = assigned ? Widgets.accent(hover ? 80 : 34) : DropdownStyle.white(hover ? 22 : 11);
      DropdownStyle.round(r[0], r[1], c, c, 3.0F, bg);
      if (!shown.isEmpty()) {
         float s = (c - 2.0F) / 16.0F;
         RenderUtil.renderItemStack(shown, r[0] + (c - 16.0F * s) / 2.0F, r[1] + (c - 16.0F * s) / 2.0F, s);
         if (ghost) {
            DropdownStyle.round(r[0], r[1], c, c, 3.0F, DropdownStyle.black(118));
         }
      }
      if (assigned) {
         float d = 2.6F;
         DropdownStyle.round(r[0] + c - d - 1.5F, r[1] + 1.5F, d, d, d / 2.0F, Widgets.accent(220));
      } else if (shown.isEmpty() && c >= 11.0F) {
         DropdownFont small = DropdownStyle.small();
         String n = String.valueOf(index + 1);
         small.drawString(n, r[0] + (c - small.getStringWidth(n)) / 2.0F, DropdownStyle.textY(small, r[1] + c / 2.0F), DropdownStyle.TEXT_FAINT.getRGB());
      }
   }

   @Override
   public void mouseClicked(int mouseX, int mouseY, int mouseButton) {
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         if (Widgets.inside(this.cellRect(i), mouseX, mouseY)) {
            if (mouseButton == 0) {
               LoadoutWindow.open(this.inv(), "slot" + i, this.anchor());
            } else if (mouseButton == 1) {
               LoadoutTree tree = this.inv().tree();
               if (!tree.slot(i).children.isEmpty()) {
                  tree.slot(i).children.clear();
                  this.inv().saveTree(tree);
               }
            }
            return;
         }
      }
      String[] focus = {"keep", "toss"};
      for (int i = 0; i < this.chipRects.length; i++) {
         if (mouseButton == 0 && this.chipRects[i] != null && Widgets.inside(this.chipRects[i], mouseX, mouseY)) {
            LoadoutWindow.open(this.inv(), focus[i], this.anchor());
            return;
         }
      }
   }

   /** 小窗挂在卡片下方，和以前的 Loadout 小窗同宽（设置栏宽度）。 */
   private float[] anchor() {
      return new float[]{this.getX() - DropdownStyle.SET_PAD, this.getY(), this.getWidth() + DropdownStyle.SET_PAD * 2.0F, this.getHeight()};
   }

   @Override
   public boolean isVisible() {
      return this.setting.canDisplay();
   }
}
