package wtf.moonlight.module.impl.player.loadout.tree;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import wtf.moonlight.module.impl.player.loadout.LoadoutScore;

/**
 * 规则树求值。格子的链先"压平"成若干档（{@link Tier}）：物品节点自成一档，顺序组展开成子节点的档，
 * 最佳组把所有子孙物品节点合成一档、按组的排序方式比。档的先后就是优先级。
 */
public final class TreeEval {
   /** 一档候选：{@code sortBy} 决定档内谁最好，{@code matches} 里任一节点命中即是这一档的候选。 */
   public record Tier(TreeNode sortBy, List<TreeNode> matches) {
      boolean accepts(ItemStack stack) {
         for (TreeNode m : this.matches) {
            if (m.matches(stack)) {
               return true;
            }
         }
         return false;
      }
   }

   private final LoadoutTree tree;

   public TreeEval(LoadoutTree tree) {
      this.tree = tree;
   }

   public LoadoutTree tree() {
      return this.tree;
   }

   // ---------------------------------------------------------------- 档

   public static List<Tier> tiers(TreeNode branch) {
      List<Tier> out = new ArrayList<>();
      collectTiers(branch, out);
      return out;
   }

   private static void collectTiers(TreeNode node, List<Tier> out) {
      for (TreeNode child : TreeNode.activeChildren(node)) {
         switch (child.type) {
            case MATCH -> out.add(new Tier(child, List.of(child)));
            case GROUP -> {
               if (child.best) {
                  List<TreeNode> all = new ArrayList<>();
                  collectMatches(child, all);
                  if (!all.isEmpty()) {
                     out.add(new Tier(child, all));
                  }
               } else {
                  collectTiers(child, out);
               }
            }
            default -> {
            }
         }
      }
   }

   private static void collectMatches(TreeNode node, List<TreeNode> out) {
      for (TreeNode child : TreeNode.activeChildren(node)) {
         if (child.type == TreeNode.Type.MATCH) {
            out.add(child);
         } else {
            collectMatches(child, out);
         }
      }
   }

   /** 档内评分：节点有脚本评分且已注册时用脚本，否则用排序方式。越大越好。 */
   public static double score(TreeNode node, ItemStack stack, int slot) {
      if (!node.scriptScore.isBlank()) {
         String[] parts = Matcher.splitScript(node.scriptScore);
         LoadoutScripts.Score fn = LoadoutScripts.score(parts[0]);
         if (fn != null) {
            return fn.score(stack, parts[1]);
         }
      }
      return LoadoutScore.score(node.sort, stack, slot);
   }

   /** 这组物品在这条链里排第几档，-1 = 不在链里。 */
   private static int rank(List<Tier> tiers, ItemStack stack) {
      for (int r = 0; r < tiers.size(); r++) {
         if (tiers.get(r).accepts(stack)) {
            return r;
         }
      }
      return -1;
   }

   // ---------------------------------------------------------------- 格子

   public boolean assigned(int slot) {
      return slot >= 0 && slot < LoadoutTree.SLOTS && !tiers(this.tree.slot(slot)).isEmpty();
   }

   public boolean anyAssigned() {
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         if (this.assigned(i)) {
            return true;
         }
      }
      return false;
   }

   /** 第一个链里有这组物品的格子（0-8），-1 = 没有。 */
   public int slotFor(ItemStack stack) {
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         if (rank(tiers(this.tree.slot(i)), stack) >= 0) {
            return i;
         }
      }
      return -1;
   }

   /** 这组物品能进的所有格子。 */
   public List<Integer> slotsFor(ItemStack stack) {
      List<Integer> out = new ArrayList<>();
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         if (rank(tiers(this.tree.slot(i)), stack) >= 0) {
            out.add(i);
         }
      }
      return out;
   }

   /**
    * 每个格子这一轮放哪个背包槽（0-35），-1 = 没有可放的。格子 1→9 依次分配，一个背包槽只给一个格子；
    * 已经待在别的格子、而且是那个格子链里的物品不会被抢走；格子里现有的物品档次更高，或同档且不比候选差时原地不动。
    */
   public int[] planHotbar(Inventory inventory) {
      int[] plan = {-1, -1, -1, -1, -1, -1, -1, -1, -1};
      List<List<Tier>> chains = new ArrayList<>();
      boolean[] settled = new boolean[LoadoutTree.SLOTS];
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         List<Tier> chain = tiers(this.tree.slot(i));
         chains.add(chain);
         settled[i] = !chain.isEmpty() && rank(chain, inventory.getItem(i)) >= 0;
      }

      Set<Integer> used = new java.util.HashSet<>();
      for (int i = 0; i < LoadoutTree.SLOTS; i++) {
         List<Tier> chain = chains.get(i);
         if (chain.isEmpty()) {
            continue;
         }
         int best = -1;
         int bestRank = -1;
         for (int r = 0; r < chain.size() && best < 0; r++) {
            Tier tier = chain.get(r);
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int slot = 0; slot < 36; slot++) {
               if (used.contains(slot) || slot < 9 && slot != i && settled[slot]) {
                  continue;
               }
               ItemStack stack = inventory.getItem(slot);
               if (!tier.accepts(stack)) {
                  continue;
               }
               double s = score(tier.sortBy(), stack, slot);
               if (best < 0 || s > bestScore || s == bestScore && slot == i) {
                  best = slot;
                  bestScore = s;
                  bestRank = r;
               }
            }
         }

         if (best >= 0 && best != i && settled[i] && !used.contains(i)) {
            ItemStack current = inventory.getItem(i);
            int currentRank = rank(chain, current);
            if (currentRank >= 0 && (currentRank < bestRank || currentRank == bestRank
               && score(chain.get(bestRank).sortBy(), current, i) >= score(chain.get(bestRank).sortBy(), inventory.getItem(best), best))) {
               best = i;
            }
         }

         if (best >= 0) {
            plan[i] = best;
            used.add(best);
         }
      }
      return plan;
   }

   /**
    * 背包外的这组物品（箱子里的）对这个格子有没有用：它在格子链里，而且背包里没有档次更高、或同档且不比它差的物品。
    */
   public boolean slotWants(Inventory inventory, int slot, ItemStack stack) {
      List<Tier> chain = tiers(this.tree.slot(slot));
      int r = rank(chain, stack);
      if (r < 0) {
         return false;
      }
      TreeNode sortBy = chain.get(r).sortBy();
      double mine = score(sortBy, stack, 36);
      for (int i = 0; i < 36; i++) {
         ItemStack own = inventory.getItem(i);
         if (own == stack || own.isEmpty()) {
            continue;
         }
         int ownRank = rank(chain, own);
         if (ownRank >= 0 && (ownRank < r || ownRank == r && score(sortBy, own, i) >= mine)) {
            return false;
         }
      }
      return true;
   }

   // ---------------------------------------------------------------- 保留 / 丢弃

   public boolean tossMatches(ItemStack stack) {
      return this.tree.toss().matches(stack);
   }

   public boolean keepMatches(ItemStack stack) {
      return this.tree.keep().matches(stack);
   }

   /** 保留主干里第一个命中的物品节点。 */
   public TreeNode keepMatch(ItemStack stack) {
      List<TreeNode> all = new ArrayList<>();
      collectMatches(this.tree.keep(), all);
      for (TreeNode m : all) {
         if (m.matches(stack)) {
            return m;
         }
      }
      return null;
   }

   /**
    * 管这组物品数量的节点：命中的物品节点往上找最近一个设了数量的（含自己，到主干为止）；都没设返回物品节点本身
    * （数量 0 = 不限）。没命中返回 null。
    */
   public TreeNode keepQuota(ItemStack stack) {
      TreeNode m = this.keepMatch(stack);
      if (m == null) {
         return null;
      }
      for (TreeNode n = m; n != null && !n.isBranch(); n = n.parent) {
         if (n.amount > 0) {
            return n;
         }
      }
      return m;
   }
}
