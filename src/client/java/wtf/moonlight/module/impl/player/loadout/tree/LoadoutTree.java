package wtf.moonlight.module.impl.player.loadout.tree;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import wtf.moonlight.module.impl.player.loadout.RuleCondition;

/**
 * InvManager 的整棵规则树：根下固定 11 条主干（格子 1-9、保留、丢弃），存成 JSON。
 *
 * <pre>{"v":1,"branches":{"slot0":[节点…],…,"keep":[…],"toss":[…]}}</pre>
 * 节点：{@code {"t":"MATCH","id":"…","m":[["ID","minecraft:bread"]],"n":16,"s":"COUNT","ss":"","b":false,
 * "c":["HEALTH_BELOW","",10,false],"on":true,"fold":false,"title":"","k":[子节点…]}}，默认值的字段不写。
 */
public final class LoadoutTree {
   public static final int SLOTS = 9;
   private static final String[] KEYS = {"slot0", "slot1", "slot2", "slot3", "slot4", "slot5", "slot6", "slot7", "slot8", "keep", "toss"};

   private final List<TreeNode> branches = new ArrayList<>();

   public LoadoutTree() {
      for (String key : KEYS) {
         TreeNode b = new TreeNode(TreeNode.Type.BRANCH);
         b.branchKey = key;
         b.id = key;
         this.branches.add(b);
      }
   }

   public List<TreeNode> branches() {
      return this.branches;
   }

   public TreeNode slot(int i) {
      return this.branches.get(i);
   }

   public TreeNode keep() {
      return this.branches.get(SLOTS);
   }

   public TreeNode toss() {
      return this.branches.get(SLOTS + 1);
   }

   public TreeNode branch(String key) {
      for (TreeNode b : this.branches) {
         if (b.branchKey.equals(key)) {
            return b;
         }
      }
      return null;
   }

   public boolean isEmpty() {
      for (TreeNode b : this.branches) {
         if (!b.children.isEmpty()) {
            return false;
         }
      }
      return true;
   }

   public TreeNode find(String id) {
      for (TreeNode b : this.branches) {
         TreeNode hit = find(b, id);
         if (hit != null) {
            return hit;
         }
      }
      return null;
   }

   private static TreeNode find(TreeNode node, String id) {
      if (node.id.equals(id)) {
         return node;
      }
      for (TreeNode child : node.children) {
         TreeNode hit = find(child, id);
         if (hit != null) {
            return hit;
         }
      }
      return null;
   }

   /** 主干所属：节点一路往上直到主干。 */
   public static TreeNode branchOf(TreeNode node) {
      TreeNode n = node;
      while (n != null && !n.isBranch()) {
         n = n.parent;
      }
      return n;
   }

   // ---------------------------------------------------------------- JSON

   public String toJson() {
      JsonObject root = new JsonObject();
      root.addProperty("v", 1);
      JsonObject bs = new JsonObject();
      for (TreeNode b : this.branches) {
         if (!b.children.isEmpty() || b.collapsed) {
            JsonObject entry = new JsonObject();
            entry.add("k", writeChildren(b));
            if (b.collapsed) {
               entry.addProperty("fold", true);
            }
            bs.add(b.branchKey, entry);
         }
      }
      root.add("branches", bs);
      return root.toString();
   }

   private static JsonArray writeChildren(TreeNode node) {
      JsonArray arr = new JsonArray();
      for (TreeNode child : node.children) {
         arr.add(write(child));
      }
      return arr;
   }

   private static JsonObject write(TreeNode n) {
      JsonObject o = new JsonObject();
      o.addProperty("t", n.type.name());
      o.addProperty("id", n.id);
      if (!n.title.isBlank()) {
         o.addProperty("title", n.title);
      }
      if (!n.matchers.isEmpty()) {
         JsonArray ms = new JsonArray();
         for (Matcher m : n.matchers) {
            JsonArray pair = new JsonArray();
            pair.add(m.kind().name());
            pair.add(m.value());
            ms.add(pair);
         }
         o.add("m", ms);
      }
      if (n.amount > 0) {
         o.addProperty("n", n.amount);
      }
      if (n.sort != RuleCondition.AUTO) {
         o.addProperty("s", n.sort.name());
      }
      if (!n.scriptScore.isBlank()) {
         o.addProperty("ss", n.scriptScore);
      }
      if (n.best) {
         o.addProperty("b", true);
      }
      if (n.type == TreeNode.Type.IF) {
         JsonArray c = new JsonArray();
         c.add(n.condition.kind().name());
         c.add(n.condition.arg());
         c.add(n.condition.value());
         c.add(n.condition.negate());
         o.add("c", c);
      }
      if (!n.enabled) {
         o.addProperty("on", false);
      }
      if (n.collapsed) {
         o.addProperty("fold", true);
      }
      if (!n.children.isEmpty()) {
         o.add("k", writeChildren(n));
      }
      return o;
   }

   /** 解析失败（空串、坏 JSON、旧格式）时返回空树，不抛异常。 */
   public static LoadoutTree fromJson(String text) {
      LoadoutTree tree = new LoadoutTree();
      if (text == null || text.isBlank()) {
         return tree;
      }
      try {
         JsonObject root = JsonParser.parseString(text).getAsJsonObject();
         JsonObject bs = root.has("branches") ? root.getAsJsonObject("branches") : new JsonObject();
         for (TreeNode b : tree.branches) {
            JsonElement e = bs.get(b.branchKey);
            if (e == null || !e.isJsonObject()) {
               continue;
            }
            JsonObject entry = e.getAsJsonObject();
            b.collapsed = bool(entry, "fold", false);
            readChildren(b, entry);
         }
      } catch (RuntimeException ignored) {
         return new LoadoutTree();
      }
      return tree;
   }

   private static void readChildren(TreeNode parent, JsonObject o) {
      if (!o.has("k") || !o.get("k").isJsonArray()) {
         return;
      }
      for (JsonElement e : o.getAsJsonArray("k")) {
         if (e.isJsonObject()) {
            TreeNode child = read(e.getAsJsonObject());
            if (child != null) {
               parent.add(child);
            }
         }
      }
   }

   private static TreeNode read(JsonObject o) {
      TreeNode.Type type = TreeNode.Type.byName(str(o, "t", "MATCH"));
      if (type == TreeNode.Type.BRANCH) {
         return null;
      }
      TreeNode n = new TreeNode(type);
      String id = str(o, "id", "");
      if (!id.isEmpty()) {
         n.id = id;
      }
      n.title = str(o, "title", "");
      if (o.has("m") && o.get("m").isJsonArray()) {
         for (JsonElement e : o.getAsJsonArray("m")) {
            if (e.isJsonArray() && e.getAsJsonArray().size() >= 2) {
               Matcher.Kind kind = Matcher.Kind.byName(e.getAsJsonArray().get(0).getAsString());
               if (kind != null) {
                  n.matchers.add(new Matcher(kind, e.getAsJsonArray().get(1).getAsString()));
               }
            }
         }
      }
      n.amount = o.has("n") ? Math.max(0, o.get("n").getAsInt()) : 0;
      n.sort = RuleCondition.byName(str(o, "s", "AUTO"));
      n.scriptScore = str(o, "ss", "");
      n.best = bool(o, "b", false);
      if (o.has("c") && o.get("c").isJsonArray() && o.getAsJsonArray("c").size() >= 4) {
         JsonArray c = o.getAsJsonArray("c");
         n.condition = new TreeCondition(TreeCondition.Kind.byName(c.get(0).getAsString()), c.get(1).getAsString(),
            c.get(2).getAsFloat(), c.get(3).getAsBoolean());
      }
      n.enabled = bool(o, "on", true);
      n.collapsed = bool(o, "fold", false);
      readChildren(n, o);
      return n;
   }

   private static String str(JsonObject o, String key, String def) {
      JsonElement e = o.get(key);
      return e == null || e.isJsonNull() ? def : e.getAsString();
   }

   private static boolean bool(JsonObject o, String key, boolean def) {
      JsonElement e = o.get(key);
      return e == null || e.isJsonNull() ? def : e.getAsBoolean();
   }
}
