package wtf.moonlight.module.impl.visual;

import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import com.cubk.EventTarget;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Map.Entry;
import wtf.moonlight.events.misc.TickEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.combat.KillAura;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.render.animations.advanced.Direction;
import wtf.moonlight.util.render.animations.advanced.impl.DecelerateAnimation;

@ModuleInfo(
   name = "TargetHUD",
   category = Categor.Display
)
public class TargetHUD extends Module {
   public final ListValue targetHudMode = new ListValue(
      "Mode",
      new String[]{
         "Duel",
         "Armor",
         "Novo 1",
         "Novo 2",
         "Novo 3",
         "Novo 4",
         "Novo 5",
         "Rhythm",
         "Type 2",
         "Type 3",
         "Type 4",
         "Exhi",
         "Moon",
         "Augustus",
         "Rise",
         "Adjust",
         "Astolfo",
         "Akrien",
         "NeverLose",
         "Neon (Xylitol)",
         "Novoline (Xylitol)",
         "Exhibition (Xylitol)",
         "ThunderHack (Xylitol)",
         "Raven (Xylitol)",
         "Sils (Xylitol)",
         "WTFNovo (Xylitol)",
         "Exire (Xylitol)",
         "Moon (Xylitol)",
         "Onyx",
         "Naven",
         "Southside"
      },
      "Duel",
      this
   );
   public final BoolValue fluidAnimations = new BoolValue(
      "Fluid Animations", false, this, () -> this.targetHudMode.getValue().startsWith("Type") || this.targetHudMode.is("Rhythm")
   );
   public final BoolValue moreHurtAnims = new BoolValue(
      "More Hurt Anims",
      true,
      this,
      () -> (this.targetHudMode.getValue().startsWith("Type") || this.targetHudMode.is("Rhythm")) && this.fluidAnimations.get()
   );
   public final BoolValue moreSwitchAnims = new BoolValue(
      "More Switch Anims",
      true,
      this,
      () -> (this.targetHudMode.getValue().startsWith("Type") || this.targetHudMode.is("Rhythm")) && this.fluidAnimations.get()
   );
   public final SliderValue rhythmAnimSpeed = new SliderValue(
      "Anim Speed", 300.0F, 50.0F, 800.0F, 10.0F, this, () -> this.targetHudMode.is("Rhythm")
   );
   public final SliderValue rhythmHealthSpeed = new SliderValue(
      "Health Speed", 30.0F, 5.0F, 100.0F, 5.0F, this, () -> this.targetHudMode.is("Rhythm")
   );
   // ---- Duel / Armor 样式设置 ----
   public final BoolValue showArmor = new BoolValue("Armor Durability", true, this, () -> this.targetHudMode.is("Duel"));
   public final SliderValue armorWarn = new SliderValue("Armor Warn %", 30.0F, 5.0F, 80.0F, 5.0F, this, this::modern);
   public final BoolValue showDiff = new BoolValue("Health Diff", true, this, () -> this.targetHudMode.is("Duel"));
   public final BoolValue showBlockRate = new BoolValue("Block Rate", true, this, this::modern);
   public final BoolValue showDistance = new BoolValue("Distance", true, this, () -> this.targetHudMode.is("Armor"));
   public final BoolValue damageGhost = new BoolValue("Damage Ghost", true, this, this::modern);
   public final SliderValue lowHealth = new SliderValue("Low Health %", 30.0F, 10.0F, 60.0F, 5.0F, this, this::modern);
   public final SliderValue cardAlpha = new SliderValue("Card Alpha", 165.0F, 40.0F, 255.0F, 5.0F, this, this::modern);
   public final SliderValue hudScale = new SliderValue("Scale", 1.0F, 0.5F, 2.0F, 0.05F, this);
   public static final Map<Player, DecelerateAnimation> animationEntityPlayerMap = new HashMap<>();

   public boolean modern() {
      return this.targetHudMode.is("Duel") || this.targetHudMode.is("Armor");
   }

   public TargetHUD() {
      this.setEnabled(true);
   }

   @Override
   public void onDisable() {
      animationEntityPlayerMap.clear();
      super.onDisable();
   }

   @EventTarget
   public void onTick(TickEvent event) {
      KillAura aura = this.getModule(KillAura.class);
      if (aura.isEnabled()) {
         for (Entry<Player, DecelerateAnimation> entry : animationEntityPlayerMap.entrySet()) {
            Player player = entry.getKey();
            if ((player.isRemoved() || !aura.targets.contains(player)) && player != mc.player) {
               entry.getValue().setDirection(Direction.BACKWARDS);
            }
         }

         animationEntityPlayerMap.entrySet().removeIf(entry -> entry.getValue().finished(Direction.BACKWARDS));
      }

      for (DecelerateAnimation anim : animationEntityPlayerMap.values()) {
         anim.setDuration(this.rhythmAnimSpeed.getValue().intValue());
      }

      if (!aura.isEnabled() && !(wtf.moonlight.gui.click.dropdown.HudEditor.isEditing())) {
         this.TargetAnim();
      }

      if (!aura.targets.isEmpty() && !(wtf.moonlight.gui.click.dropdown.HudEditor.isEditing())) {
         for (LivingEntity entity : aura.targets) {
            if (entity instanceof Player && entity != mc.player) {
               animationEntityPlayerMap.putIfAbsent((Player)entity, new DecelerateAnimation(this.rhythmAnimSpeed.getValue().intValue(), 1.0));
               animationEntityPlayerMap.get(entity).setDirection(Direction.FORWARDS);
            }
         }
      }

      if (aura.isEnabled() && aura.target == null && !(wtf.moonlight.gui.click.dropdown.HudEditor.isEditing())) {
         this.TargetAnim();
      }

      if (wtf.moonlight.gui.click.dropdown.HudEditor.isEditing()) {
         animationEntityPlayerMap.putIfAbsent(mc.player, new DecelerateAnimation(this.rhythmAnimSpeed.getValue().intValue(), 1.0));
         animationEntityPlayerMap.get(mc.player).setDirection(Direction.FORWARDS);
      }
   }

   public void TargetAnim() {
      Iterator<Entry<Player, DecelerateAnimation>> iterator = animationEntityPlayerMap.entrySet().iterator();

      while (iterator.hasNext()) {
         Entry<Player, DecelerateAnimation> entry = iterator.next();
         DecelerateAnimation animation = entry.getValue();
         animation.setDirection(Direction.BACKWARDS);
         if (animation.finished(Direction.BACKWARDS)) {
            iterator.remove();
         }
      }
   }
}
