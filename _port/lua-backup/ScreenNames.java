package wtf.moonlight.script;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.BeaconScreen;
import net.minecraft.client.gui.screens.inventory.BookEditScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.BrewingStandScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.DispenserScreen;
import net.minecraft.client.gui.screens.inventory.EnchantmentScreen;
import net.minecraft.client.gui.screens.inventory.FurnaceScreen;
import net.minecraft.client.gui.screens.inventory.HopperScreen;
import net.minecraft.client.gui.screens.inventory.HorseInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

/**
 * 界面 → 1.8 的 GuiScreen 类名（client.screen()、screen / onGuiUpdate 事件、Raven client.getScreen()）。
 * 1.8 脚本按 "GuiChat"、"GuiInventory"、"GuiChest" 判断；没有 1.8 对应的界面用 26.2 的类名（客户端自己的界面用自己的类名）。
 */
public final class ScreenNames {
   private static final Map<Class<?>, String> NAMES = new LinkedHashMap<>();

   static {
      NAMES.put(ChatScreen.class, "GuiChat");
      NAMES.put(InventoryScreen.class, "GuiInventory");
      NAMES.put(CreativeModeInventoryScreen.class, "GuiContainerCreative");
      NAMES.put(ContainerScreen.class, "GuiChest");
      NAMES.put(ShulkerBoxScreen.class, "GuiChest");
      NAMES.put(CraftingScreen.class, "GuiCrafting");
      NAMES.put(FurnaceScreen.class, "GuiFurnace");
      NAMES.put(EnchantmentScreen.class, "GuiEnchantment");
      NAMES.put(AnvilScreen.class, "GuiRepair");
      NAMES.put(BrewingStandScreen.class, "GuiBrewingStand");
      NAMES.put(DispenserScreen.class, "GuiDispenser");
      NAMES.put(HopperScreen.class, "GuiHopper");
      NAMES.put(MerchantScreen.class, "GuiMerchant");
      NAMES.put(BeaconScreen.class, "GuiBeacon");
      NAMES.put(HorseInventoryScreen.class, "GuiScreenHorseInventory");
      NAMES.put(BookViewScreen.class, "GuiScreenBook");
      NAMES.put(BookEditScreen.class, "GuiScreenBook");
      NAMES.put(PauseScreen.class, "GuiIngameMenu");
      NAMES.put(TitleScreen.class, "GuiMainMenu");
      NAMES.put(OptionsScreen.class, "GuiOptions");
      NAMES.put(DeathScreen.class, "GuiGameOver");
      NAMES.put(JoinMultiplayerScreen.class, "GuiMultiplayer");
      NAMES.put(SelectWorldScreen.class, "GuiSelectWorld");
      NAMES.put(ConnectScreen.class, "GuiConnecting");
      NAMES.put(DisconnectedScreen.class, "GuiDisconnected");
      NAMES.put(LevelLoadingScreen.class, "GuiDownloadTerrain");
   }

   private ScreenNames() {
   }

   public static String name(Screen screen) {
      if (screen == null) {
         return null;
      }

      String n = NAMES.get(screen.getClass());
      if (n != null) {
         return n;
      }

      if (screen instanceof AbstractSignEditScreen) {
         return "GuiEditSign";
      }

      return screen instanceof AbstractContainerScreen<?> && screen.getClass().getName().startsWith("net.minecraft.")
         ? "GuiContainer"
         : screen.getClass().getSimpleName();
   }
}
