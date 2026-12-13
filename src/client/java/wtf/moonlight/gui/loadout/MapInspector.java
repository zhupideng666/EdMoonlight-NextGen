package wtf.moonlight.gui.loadout;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.gui.click.dropdown.DropdownFont;
import wtf.moonlight.gui.click.dropdown.DropdownStyle;
import wtf.moonlight.module.impl.player.loadout.RuleCondition;
import wtf.moonlight.module.impl.player.loadout.tree.LoadoutScripts;
import wtf.moonlight.module.impl.player.loadout.tree.Matcher;
import wtf.moonlight.module.impl.player.loadout.tree.TreeCondition;
import wtf.moonlight.module.impl.player.loadout.tree.TreeNode;
import wtf.moonlight.util.render.RenderUtil;
import wtf.moonlight.util.render.engine.Draw2D;

/** 右侧属性栏：按选中节点的类型列出可编辑的属性。所有修改都经 {@link LoadoutWindow#mutate} 进撤销栈。 */
final class MapInspector {
   static final float MAX_WIDTH = 236.0F;
   private float w = MAX_WIDTH;
   private static final float LINE = 20.0F;
   private static final float PAD = 8.0F;
   /** 分组标题行高（同设置分组）。 */
   private static final float HEADER_H = 16.0F;
   /** 左列属性名宽度：右边的胶囊 / 输入框从这里起排。 */
   private static final float KEY_W = 40.0F;

   private final LoadoutWindow screen;
   /** 显示用的滚动量（逐帧逼近 scrollTarget，滚轮只改目标，同 ClickGUI 设置栏）。 */
   private float scroll;
   private float scrollTarget;
   private float contentH;

   MapInspector(LoadoutWindow screen) {
      this.screen = screen;
   }

   void resetScroll() {
      this.scroll = 0.0F;
      this.scrollTarget = 0.0F;
   }

   void scroll(float delta, float viewH) {
      viewH -= HEADER_H;
      this.scrollTarget = Math.max(0.0F, Math.min(Math.max(0.0F, this.contentH - viewH), this.scrollTarget - delta * 30.0F));
   }

   void draw(MapUi ui, TreeNode node, float x, float y, float w, float h) {
      this.w = w;
      // 和模块页右栏的设置分组一样：一张浅色分组卡，顶上一行大写淡色标题
      MapUi.section(x, y, this.w, h);
      ui.hit(x, y, this.w, h, () -> { });
      float headCy = y + HEADER_H / 2.0F + 0.5F;
      if (node == null) {
         ui.sectionTitle("Tips", x + PAD, headCy);
         float cy = y + HEADER_H + 8.0F;
         for (String tip : List.of("Click a node to edit it", "Scroll to zoom · Drag empty space to pan",
            "Drag a node above / below another to reorder, onto its middle to nest", "Right-click a node: add / duplicate / disable / delete",
            "Ctrl+Z undo · Ctrl+Y redo · Del delete · Ctrl+D duplicate", "Slot chains run top to bottom: the first match wins",
            "Best group: all children compete by the sort mode")) {
            cy = this.note(ui, tip, x, cy) - LINE + 14.0F;
         }
         return;
      }

      String head = node.isBranch() ? TreeNode.branchTitle(node.branchKey) : node.type.label();
      ui.sectionTitle(head, x + PAD, headCy);
      if (!node.isBranch()) {
         // 启用开关：同 ClickGUI 布尔设置的主题色开关
         float sx = x + this.w - PAD - DropdownStyle.SWITCH_W;
         float sy = headCy - DropdownStyle.SWITCH_H / 2.0F;
         boolean over = ui.hover(sx - 2.0F, sy - 2.0F, DropdownStyle.SWITCH_W + 4.0F, DropdownStyle.SWITCH_H + 4.0F);
         DropdownStyle.drawSwitch(sx, sy, node.enabled ? 1.0F : 0.0F, over);
         ui.hit(sx - 2.0F, sy - 2.0F, DropdownStyle.SWITCH_W + 4.0F, DropdownStyle.SWITCH_H + 4.0F,
            () -> this.screen.mutate(() -> node.enabled = !node.enabled));
      }

      float bodyY = y + HEADER_H;
      // 内容变短（换节点、删匹配项）时目标也跟着收回，再平滑过去
      float viewH0 = h - HEADER_H;
      this.scrollTarget = Math.max(0.0F, Math.min(Math.max(0.0F, this.contentH - viewH0), this.scrollTarget));
      this.scroll = wtf.moonlight.gui.click.dropdown.modules.Widgets.approach(this.scroll, this.scrollTarget, 18.0F, 0.05F);
      Draw2D.pushClip(x, bodyY, this.w, h - HEADER_H, 0.0F);
      float cy = bodyY + 9.0F - this.scroll;
      float start = cy;

      if (!node.isBranch()) {
         ui.label("Note", x + PAD, cy, MapUi.DIM);
         ui.field("title:" + node.id, x + PAD + KEY_W, cy, this.w - PAD * 2.0F - KEY_W, node.title, "Optional, replaces the summary",
            t -> this.screen.mutate(() -> node.title = t.trim()));
         cy += LINE;
      }

      switch (node.type) {
         case BRANCH -> cy = this.branch(ui, node, x, cy);
         case MATCH -> cy = this.match(ui, node, x, cy);
         case GROUP -> cy = this.group(ui, node, x, cy);
         case IF -> cy = this.condition(ui, node, x, cy);
         case ELSE -> {
            cy = this.note(ui, "Place right after a condition: used when the condition is false", x, cy);
            cy = this.addRow(ui, node, x, cy);
         }
      }
      this.contentH = cy - start + 20.0F;
      Draw2D.popClip();
      // 内容超出时右缘一条细滚动条（同设置栏）
      float viewH = h - HEADER_H;
      if (this.contentH > viewH + 1.0F) {
         float thumbH = Math.max(12.0F, viewH * viewH / this.contentH);
         float thumbY = bodyY + (viewH - thumbH) * (this.scroll / Math.max(1.0F, this.contentH - viewH));
         DropdownStyle.round(x + this.w - 3.5F, thumbY, 1.5F, thumbH, 0.75F, DropdownStyle.white(45));
      }
   }

   private float branch(MapUi ui, TreeNode node, float x, float cy) {
      String tip = switch (node.branchKey) {
         case "keep" -> "Items matched here are never tossed as junk. With an amount set, only that many are kept";
         case "toss" -> "Items matched here are always tossed (except items a slot is using)";
         default -> "Candidates for this slot, top to bottom: the first one you have wins";
      };
      cy = this.note(ui, tip, x, cy);
      cy = this.addRow(ui, node, x, cy);
      if (!node.children.isEmpty()) {
         ui.chip(x + PAD, cy, "Clear Branch", false, true, () -> this.screen.mutate(node.children::clear));
         cy += LINE;
      }
      return cy;
   }

   private float addRow(MapUi ui, TreeNode node, float x, float cy) {
      float[] at = {x + PAD, cy};
      this.flowChip(ui, at, x, "+ Item", () -> this.screen.addChild(node, TreeNode.Type.MATCH));
      this.flowChip(ui, at, x, "+ Group", () -> this.screen.addChild(node, TreeNode.Type.GROUP));
      this.flowChip(ui, at, x, "+ If", () -> this.screen.addChild(node, TreeNode.Type.IF));
      this.flowChip(ui, at, x, "+ Else", () -> this.screen.addChild(node, TreeNode.Type.ELSE));
      return at[1] + LINE;
   }

   /** 一排放不下就换行的按钮；at = {下一个按钮的 x, 当前行中线}。 */
   private void flowChip(MapUi ui, float[] at, float x, String text, Runnable action) {
      float w = DropdownStyle.chipWidth(text);
      if (at[0] > x + PAD && at[0] + w > x + this.w - PAD) {
         at[0] = x + PAD;
         at[1] += DropdownStyle.CHIP_H + 4.0F;
      }
      at[0] += ui.chip(at[0], at[1], text, false, false, action) + 4.0F;
   }

   /** 淡色说明文字，按属性栏宽度折行；返回下一行的中线。 */
   private float note(MapUi ui, String text, float x, float cy) {
      DropdownFont font = DropdownStyle.small();
      float max = this.w - PAD * 2.0F;
      // 按单词折行；单个词比整行还宽时才在词中间断开
      String line = "";
      for (String word : text.split(" ")) {
         String next = line.isEmpty() ? word : line + " " + word;
         if (!line.isEmpty() && font.getStringWidth(next) > max) {
            ui.label(line, x + PAD, cy, MapUi.FAINT);
            cy += 11.0F;
            next = word;
         }
         while (font.getStringWidth(next) > max && next.length() > 1) {
            int cut = next.length() - 1;
            while (cut > 1 && font.getStringWidth(next.substring(0, cut)) > max) {
               cut--;
            }
            ui.label(next.substring(0, cut), x + PAD, cy, MapUi.FAINT);
            cy += 11.0F;
            next = next.substring(cut);
         }
         line = next;
      }
      ui.label(line, x + PAD, cy, MapUi.FAINT);
      return cy + LINE;
   }

   private float match(MapUi ui, TreeNode node, float x, float cy) {
      ui.label("Matchers (any one matches)", x + PAD, cy, MapUi.DIM);
      cy += LINE - 4.0F;
      List<Matcher> list = new ArrayList<>(node.matchers);
      for (int i = 0; i < list.size(); i++) {
         Matcher m = list.get(i);
         int index = i;
         float rx = x + PAD;
         if (m.kind() == Matcher.Kind.ID || m.kind() == Matcher.Kind.POTION) {
            ItemStack icon = m.icon();
            RenderUtil.renderItemStack(icon, rx, cy - 6.0F, 0.75F);
         }
         rx += 15.0F;
         rx += ui.chip(rx, cy, m.kind().label(), false, false, () -> this.screen.mutate(() -> {
            if (index < node.matchers.size()) {
               Matcher old = node.matchers.get(index);
               node.matchers.set(index, new Matcher(old.kind().next(), old.value()));
            }
         })) + 4.0F;
         float fw = x + this.w - PAD - DropdownStyle.chipWidth("×") - 4.0F - rx;
         String hint = switch (m.kind()) {
            case ID -> "minecraft:bread";
            case TAG -> "minecraft:swords";
            case NAME -> "Name contains...";
            case EFFECT -> "speed / instant_health";
            case POTION -> "healing / splash_potion/healing";
            case ENCHANT -> "sharpness";
            case SCRIPT -> scriptHint(LoadoutScripts.Kind.FILTER);
         };
         ui.field("m" + index + ":" + node.id, rx, cy, fw, m.value(), hint, t -> this.screen.mutate(() -> {
            if (index < node.matchers.size()) {
               node.matchers.set(index, new Matcher(node.matchers.get(index).kind(), t));
            }
         }));
         ui.chip(x + this.w - PAD - DropdownStyle.chipWidth("×"), cy, "×", false, true, () -> this.screen.mutate(() -> {
            if (index < node.matchers.size()) {
               node.matchers.remove(index);
            }
         }));
         cy += LINE;
      }
      float bx = x + PAD;
      bx += ui.chip(bx, cy, "+ Pick Item", false, false, () -> this.screen.search().open(m -> this.screen.mutate(() -> node.matchers.add(m)))) + 4.0F;
      ui.chip(bx, cy, "+ Other", false, false, () -> this.screen.mutate(() -> {
         node.matchers.add(new Matcher(Matcher.Kind.TAG, ""));
         int index = node.matchers.size() - 1;
         this.screen.ui().focus("m" + index + ":" + node.id, "", t -> this.screen.mutate(() -> {
            if (index < node.matchers.size()) {
               node.matchers.set(index, new Matcher(node.matchers.get(index).kind(), t));
            }
         }));
      }));
      cy += LINE + 4.0F;
      cy = this.amount(ui, node, x, cy, "Keep");
      cy = this.sort(ui, node, x, cy);
      return cy;
   }

   private float group(MapUi ui, TreeNode node, float x, float cy) {
      ui.label("Mode", x + PAD, cy, MapUi.DIM);
      float bx = x + PAD + KEY_W;
      bx += ui.chip(bx, cy, "Order", !node.best, false, () -> this.screen.mutate(() -> node.best = false)) + 4.0F;
      ui.chip(bx, cy, "Best", node.best, false, () -> this.screen.mutate(() -> node.best = true));
      cy += LINE - 4.0F;
      cy = this.note(ui, node.best ? "All children compete together, the best by sort mode wins" : "Children in order: the first one you have wins", x, cy);
      cy = this.amount(ui, node, x, cy, "Limit");
      if (node.best) {
         cy = this.sort(ui, node, x, cy);
      }
      return this.addRow(ui, node, x, cy);
   }

   private float condition(MapUi ui, TreeNode node, float x, float cy) {
      TreeCondition c = node.condition;
      ui.label("If", x + PAD, cy, MapUi.DIM);
      float bx = x + PAD + KEY_W;
      bx += ui.chip(bx, cy, c.kind().label(), true, false, () -> this.screen.mutate(() -> node.condition = node.condition.withKind(node.condition.kind().next()))) + 4.0F;
      ui.chip(bx, cy, c.negate() ? "Negated" : "Normal", c.negate(), false, () -> this.screen.mutate(() -> node.condition = node.condition.withNegate(!node.condition.negate())));
      cy += LINE;
      if (c.kind().usesArg()) {
         String label = switch (c.kind()) {
            case HAS_ITEM -> "Item";
            case MODULE_ON -> "Module";
            default -> "Script";
         };
         String hint = switch (c.kind()) {
            case HAS_ITEM -> "minecraft:arrow or #tag";
            case MODULE_ON -> "Scaffold";
            default -> scriptHint(LoadoutScripts.Kind.CONDITION);
         };
         ui.label(label, x + PAD, cy, MapUi.DIM);
         ui.field("carg:" + node.id, x + PAD + KEY_W, cy, this.w - PAD * 2.0F - KEY_W, c.arg(), hint,
            t -> this.screen.mutate(() -> node.condition = node.condition.withArg(t)));
         cy += LINE;
      }
      if (c.kind().usesValue()) {
         ui.label(c.kind() == TreeCondition.Kind.HAS_ITEM ? "Min" : "Value", x + PAD, cy, MapUi.DIM);
         ui.field("cval:" + node.id, x + PAD + KEY_W, cy, 60.0F, trim(c.value()), "10", t -> {
            try {
               float v = Float.parseFloat(t.trim());
               this.screen.mutate(() -> node.condition = node.condition.withValue(v));
            } catch (NumberFormatException ignored) {
            }
         });
         cy += LINE;
      }
      ui.label("Now: " + (node.conditionHolds() ? "true" : "false"), x + PAD, cy, node.conditionHolds() ? 0xFF7EE08A : MapUi.DIM);
      cy += LINE;
      return this.addRow(ui, node, x, cy);
   }

   private float amount(MapUi ui, TreeNode node, float x, float cy, String label) {
      ui.label(label, x + PAD, cy, MapUi.DIM);
      float bx = x + PAD + KEY_W;
      bx += ui.chip(bx, cy, "−", false, false, () -> this.screen.mutate(() -> node.amount = Math.max(0, node.amount - step()))) + 4.0F;
      ui.field("amt:" + node.id, bx, cy, 44.0F, node.amount <= 0 ? "" : String.valueOf(node.amount), "Any", t -> {
         String v = t.trim();
         try {
            int n = v.isEmpty() ? 0 : Math.max(0, Integer.parseInt(v));
            this.screen.mutate(() -> node.amount = n);
         } catch (NumberFormatException ignored) {
         }
      });
      bx += 44.0F + 4.0F;
      ui.chip(bx, cy, "+", false, false, () -> this.screen.mutate(() -> node.amount = node.amount + step()));
      cy += LINE - 4.0F;
      return this.note(ui, "Only used in the Keep branch · Shift ×16", x, cy);
   }

   private float sort(MapUi ui, TreeNode node, float x, float cy) {
      ui.label("Sort", x + PAD, cy, MapUi.DIM);
      float bx = x + PAD + KEY_W;
      bx += ui.chip(bx, cy, node.sort.displayName(false), node.scriptScore.isBlank(), false,
         () -> this.screen.mutate(() -> node.sort = node.sort.next())) + 4.0F;
      List<String> scores = LoadoutScripts.names(LoadoutScripts.Kind.SCORE);
      String current = node.scriptScore.isBlank() ? "Script score: none" : "Script: " + node.scriptScore;
      ui.chip(bx, cy, current, !node.scriptScore.isBlank(), false, () -> this.screen.mutate(() -> {
         List<String> cycle = new ArrayList<>();
         cycle.add("");
         cycle.addAll(scores);
         int at = cycle.indexOf(Matcher.splitScript(node.scriptScore)[0]);
         node.scriptScore = cycle.get((at + 1) % cycle.size());
      }));
      cy += LINE - 4.0F;
      return this.note(ui, sortTip(node.sort), x, cy);
   }

   private static String sortTip(RuleCondition c) {
      return switch (c) {
         case AUTO -> "Tier → quality → count";
         case BEST -> "Armor / damage / tool speed (with enchants)";
         case TIER -> "Higher material tier first";
         case COUNT -> "Larger stacks first";
         case DURABILITY -> "More durability left first";
         case SLOT -> "Earlier inventory slot first";
      };
   }

   private static String scriptHint(LoadoutScripts.Kind kind) {
      List<String> names = LoadoutScripts.names(kind);
      return names.isEmpty() ? "No scripts registered" : String.join(" / ", names);
   }

   private static int step() {
      return wtf.moonlight.util.render.legacy.LegacyScreen.isShiftKeyDown() ? 16 : 1;
   }

   private static String trim(float v) {
      return v == (int)v ? String.valueOf((int)v) : String.valueOf(v);
   }
}
