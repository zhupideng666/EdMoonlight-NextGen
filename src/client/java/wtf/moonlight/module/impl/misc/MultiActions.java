package wtf.moonlight.module.impl.misc;

import java.util.Arrays;
import wtf.moonlight.Client;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.MultiBoolValue;

/**
 * LiquidBounce MultiActions（ModuleMultiActions）移植。
 * <p>
 * 原版在 {@code Minecraft.handleKeybinds} 里一旦 {@code isUsingItem()} 为真，就吞掉攻击/使用/拾取的点击；
 * LB 让这个判断永远为假，再按选项决定哪些点击保留，于是"吃东西的同时还能打人"。
 * <ul>
 *  <li>Attack While Using：使用物品（含副手进食、举盾）时仍可左键攻击，KillAura 也不停火；</li>
 *  <li>Break While Using：使用物品时仍可按住左键挖方块（{@code continueAttack} 的 isUsingItem 判断）；</li>
 *  <li>Place While Breaking：挖方块时仍可右键放置（{@code startUseItem} 的 isDestroying 判断）。</li>
 * </ul>
 * 与 LB 一致：使用物品期间原版的 use / pick 点击始终被吞掉，只有攻击点击按开关决定。
 */
@ModuleInfo(
   name = "MultiActions",
   category = Categor.Misc
)
public class MultiActions extends Module {
   public final MultiBoolValue actions = new MultiBoolValue("Actions", Arrays.asList(
      new BoolValue("Attack While Using", true),
      new BoolValue("Break While Using", true),
      new BoolValue("Place While Breaking", true)
   ), this);

   public static boolean attackWhileUsing() {
      return enabled("Attack While Using");
   }

   public static boolean breakWhileUsing() {
      return enabled("Break While Using");
   }

   public static boolean placeWhileBreaking() {
      return enabled("Place While Breaking");
   }

   private static boolean enabled(String option) {
      if (Client.INSTANCE.getModuleManager() == null) {
         return false;
      }
      MultiActions module = Client.INSTANCE.getModuleManager().getModule(MultiActions.class);
      return module != null && module.isEnabled() && module.actions.isEnabled(option);
   }
}
