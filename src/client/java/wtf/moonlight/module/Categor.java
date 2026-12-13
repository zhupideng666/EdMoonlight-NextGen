package wtf.moonlight.module;

public enum Categor {
   Combat("Combat", "A"),
   Movement("Movement", "B"),
   Player("Player", "D"),
   Misc("Misc", "C"),
   Visual("Visuals", "F"),
   Accessories("Accessories", "E"),
   Display("Display", "G"),
  // 整活模块（Modern NTE 的 MorePig / GifRenderer 等）
   Fun("Fun", "C"),
   Scripts("Scripts", "C"),
   Config("Configs", "A"),
   Search("Search", "A");

   private final String name;
   public final String icon;

   public String getName() {
      return this.name;
   }

   public String getIcon() {
      return this.icon;
   }

   private Categor(String name, String icon) {
      this.name = name;
      this.icon = icon;
   }
}
