package wtf.moonlight.module.impl.player.loadout.tree;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import wtf.moonlight.module.impl.player.loadout.RuleCondition;

/**
 * 规则树里的一个节点。子节点有序，顺序就是优先级。
 *
 * <ul>
 *   <li>{@link Type#BRANCH}：固定主干（格子 1-9 / 保留 / 丢弃），不能删、不能拖。</li>
 *   <li>{@link Type#MATCH}：物品节点，{@link #matchers} 任一条命中即命中。</li>
 *   <li>{@link Type#GROUP}：组。{@link #best} = false 时按子节点顺序取第一个有结果的；true 时所有候选放一起按 {@link #sort} 比。</li>
 *   <li>{@link Type#IF}：条件成立才走子节点；紧跟其后的 {@link Type#ELSE} 兄弟在条件不成立时走。</li>
 * </ul>
 *
 * <p>{@link #amount}：物品节点 / 组的数量上限（0 = 不限），在"保留"主干里决定留几个，在格子里不起作用。
 */
public final class TreeNode {
   public enum Type {
      BRANCH("Branch"),
      MATCH("Item"),
      GROUP("Group"),
      IF("If"),
      ELSE("Else");

      private final String zh;

      Type(String zh) {
         this.zh = zh;
      }

      public String label() {
         return this.zh;
      }

      public static Type byName(String name) {
         for (Type type : values()) {
            if (type.name().equalsIgnoreCase(name)) {
               return type;
            }
         }
         return MATCH;
      }
   }

   public String id;
   public Type type;
   public String title = "";
   public final List<TreeNode> children = new ArrayList<>();
   public final List<Matcher> matchers = new ArrayList<>();
   public int amount;
   public RuleCondition sort = RuleCondition.AUTO;
   /** 非空时排序用脚本评分（名字或 名字:参数），覆盖 {@link #sort}。 */
   public String scriptScore = "";
   public boolean best;
   public TreeCondition condition = TreeCondition.defaults();
   public boolean enabled = true;
   public boolean collapsed;
   /** 主干的固定键：slot0..slot8 / keep / toss；其它节点为 null。 */
   public String branchKey;
   public transient TreeNode parent;
   /** 条件结果缓存 50ms：一轮整理里每个物品都要走一遍树，脚本条件不能每次都调。 */
   private transient boolean condResult;
   private transient long condAt;

   public TreeNode(Type type) {
      this.type = type;
      this.id = newId();
   }

   public static String newId() {
      return Long.toHexString(ThreadLocalRandom.current().nextLong() | 0x1000_0000_0000_0000L).substring(0, 8);
   }

   public static TreeNode match(Matcher... ms) {
      TreeNode n = new TreeNode(Type.MATCH);
      n.matchers.addAll(List.of(ms));
      return n;
   }

   public static TreeNode group(boolean best, TreeNode... kids) {
      TreeNode n = new TreeNode(Type.GROUP);
      n.best = best;
      for (TreeNode k : kids) {
         n.add(k);
      }
      return n;
   }

   public TreeNode add(TreeNode child) {
      return this.insert(this.children.size(), child);
   }

   public TreeNode insert(int index, TreeNode child) {
      child.parent = this;
      this.children.add(Math.max(0, Math.min(this.children.size(), index)), child);
      return child;
   }

   public boolean isBranch() {
      return this.type == Type.BRANCH;
   }

   /** 能不能挂子节点：物品节点是叶子。 */
   public boolean acceptsChildren() {
      return this.type != Type.MATCH;
   }

   public boolean isAncestorOf(TreeNode other) {
      for (TreeNode p = other == null ? null : other.parent; p != null; p = p.parent) {
         if (p == this) {
            return true;
         }
      }
      return false;
   }

   /** 本节点（物品）或任一启用的子孙物品节点命中；条件节点不成立的那边跳过。 */
   public boolean matches(ItemStack stack) {
      if (!this.enabled || stack == null || stack.isEmpty()) {
         return false;
      }
      if (this.type == Type.MATCH) {
         for (Matcher m : this.matchers) {
            if (m.matches(stack)) {
               return true;
            }
         }
         return false;
      }
      for (TreeNode child : activeChildren(this)) {
         if (child.matches(stack)) {
            return true;
         }
      }
      return false;
   }

   /**
    * 这一轮实际生效的子节点：条件节点成立时展开成它的子节点，不成立时展开紧随其后的"否则"；
    * 单独出现的"否则"和禁用的节点不算。返回的仍是原节点对象，顺序不变。
    */
   public static List<TreeNode> activeChildren(TreeNode node) {
      List<TreeNode> out = new ArrayList<>();
      List<TreeNode> kids = node.children;
      for (int i = 0; i < kids.size(); i++) {
         TreeNode child = kids.get(i);
         if (!child.enabled) {
            continue;
         }
         if (child.type == Type.IF) {
            if (child.conditionHolds()) {
               out.addAll(activeChildren(child));
            } else if (i + 1 < kids.size() && kids.get(i + 1).type == Type.ELSE && kids.get(i + 1).enabled) {
               out.addAll(activeChildren(kids.get(i + 1)));
            }
         } else if (child.type != Type.ELSE) {
            out.add(child);
         }
      }
      return out;
   }

   public boolean conditionHolds() {
      long now = System.currentTimeMillis();
      if (now - this.condAt > 50L || now < this.condAt) {
         this.condResult = this.condition.test();
         this.condAt = now;
      }
      return this.condResult;
   }

   /** 改了条件后立即重算，不等缓存过期。 */
   public void invalidateCondition() {
      this.condAt = 0L;
   }

   /** 深拷贝（新 id），用于复制节点。 */
   public TreeNode copy() {
      TreeNode n = new TreeNode(this.type);
      n.title = this.title;
      n.matchers.addAll(this.matchers);
      n.amount = this.amount;
      n.sort = this.sort;
      n.scriptScore = this.scriptScore;
      n.best = this.best;
      n.condition = this.condition;
      n.enabled = this.enabled;
      n.collapsed = this.collapsed;
      for (TreeNode child : this.children) {
         n.add(child.copy());
      }
      return n;
   }

   /** 编辑器卡片和面板格子用的图标：第一个物品匹配方式，组 / 主干取第一个子孙物品。 */
   public ItemStack icon() {
      switch (this.type) {
         case MATCH:
            return this.matchers.isEmpty() ? new ItemStack(Items.BARRIER) : this.matchers.get(0).icon();
         case IF:
            return new ItemStack(Items.COMPARATOR);
         case ELSE:
            return new ItemStack(Items.REPEATER);
         default:
            for (TreeNode child : this.children) {
               if (child.type == Type.MATCH && !child.matchers.isEmpty()) {
                  return child.icon();
               }
            }
            for (TreeNode child : this.children) {
               ItemStack s = child.icon();
               if (s.getItem() != Items.BARRIER && s.getItem() != Items.COMPARATOR && s.getItem() != Items.REPEATER) {
                  return s;
               }
            }
            return new ItemStack(this.type == Type.GROUP ? Items.BUNDLE : Items.CHEST);
      }
   }

   /** 卡片上的一行摘要。 */
   public String summary() {
      if (!this.title.isBlank()) {
         return this.title;
      }
      return switch (this.type) {
         case BRANCH -> branchTitle(this.branchKey);
         case MATCH -> this.matchers.isEmpty() ? "Empty item"
            : this.matchers.get(0).label() + (this.matchers.size() > 1 ? " +" + (this.matchers.size() - 1) : "");
         case GROUP -> (this.best ? "Group · Best" : "Group · Order") + " (" + this.children.size() + ")";
         case IF -> this.condition.label();
         case ELSE -> "Else";
      };
   }

   public static String branchTitle(String key) {
      if (key == null) {
         return "?";
      }
      if (key.startsWith("slot")) {
         return "Slot " + (Integer.parseInt(key.substring(4)) + 1);
      }
      return key.equals("keep") ? "Keep" : key.equals("toss") ? "Toss" : key;
   }
}
