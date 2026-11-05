package wtf.moonlight.module;

public enum Categor {
   Combat("Combat", "A"),
   Movement("Movement", "B"),
   Player("Player", "D"),
   Misc("Misc", "C"),
   Visual("Visuals", "F"),
   Display("Display", "G"),
   Performance("Performance", "C"),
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
