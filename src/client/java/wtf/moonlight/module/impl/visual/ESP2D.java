package wtf.moonlight.module.impl.visual;
import wtf.moonlight.util.player.InventoryUtil;
import wtf.moonlight.util.render.engine.Draw3D;

import net.minecraft.ChatFormatting;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import wtf.moonlight.util.render.legacy.GlStateManager;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import wtf.moonlight.util.render.legacy.Gui;
import wtf.moonlight.util.render.legacy.GL11;
import wtf.moonlight.events.misc.WorldEvent;
import wtf.moonlight.events.render.Render2DEvent;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.events.render.RenderNameTagEvent;
import wtf.moonlight.gui.font.Fonts;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.misc.HackerDetector;
import wtf.moonlight.module.impl.visual.classic.ClassicESP;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;
import wtf.moonlight.util.MathUtil;
import wtf.moonlight.util.render.ColorUtil;
import wtf.moonlight.util.render.GLUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "ESP2D",
   category = Categor.Visual
)
public class ESP2D extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Classic"}, "Default", this);
  // Classic 模式的设置（原版名 Armor / Health / Box / Name / BoxWidth，与上面重名的加前缀）
   public final BoolValue xyArmor = new BoolValue("Classic Armor", true, this, this::isClassic);
   public final BoolValue xyHealth = new BoolValue("Classic Health", true, this, this::isClassic);
   public final BoolValue xyBox = new BoolValue("Classic Box", true, this, this::isClassic);
   public final BoolValue xyName = new BoolValue("Classic Name", true, this, this::isClassic);
   public final SliderValue xyBoxWidth = new SliderValue("Box Width", 0.5F, 0.1F, 1.0F, 0.1F, this, this::isClassic);

  // ---- Elements ----
   private final LabelValue groupElements = this.group("Elements");
   public final BoolValue tags = new BoolValue("Tags", true, this, this::isDefault);
   public final BoolValue fontTags = new BoolValue("Font Tags", true, this, this::isDefault);
   public final BoolValue fonttagsBackground = new BoolValue("Font Tags Background", true, this, () -> this.isDefault() && this.fontTags.get());
   public final BoolValue fonttagsHealth = new BoolValue("Font Tags Health", true, this, () -> this.isDefault() && this.fontTags.get());
   public final BoolValue tagsHealth = new BoolValue("Tags Health", true, this, () -> this.isDefault() && this.tags.get());
   public final BoolValue tagsBackground = new BoolValue("Tags Background", true, this, () -> this.isDefault() && this.tags.get());
   public final BoolValue tagsHealthBar = new BoolValue("Tags Health Bar", true, this, () -> this.isDefault() && this.tags.get());
   public final BoolValue item = new BoolValue("Item", true, this, () -> this.isDefault() && this.tags.get());
   public final SliderValue tagsSize = new SliderValue("Tags Size", 0.5F, 0.1F, 2.0F, 0.05F, this, () -> this.isDefault() && this.tags.get());

  // ---- Render ----
   private final LabelValue groupRender = this.group("Render");
   public final BoolValue esp2d = new BoolValue("2D ESP", true, this, this::isDefault);
   public final BoolValue box = new BoolValue("Box", true, this, () -> this.isDefault() && this.esp2d.get());
   public final BoolValue healthBar = new BoolValue("Health Bar", true, this, () -> this.isDefault() && this.esp2d.get());
   public final BoolValue armorBar = new BoolValue("Armor Bar", true, this, () -> this.isDefault() && this.esp2d.get());
   public final BoolValue skeletons = new BoolValue("Skeletons", true, this, () -> this.isDefault() && this.esp2d.get());
   public final SliderValue skeletonWidth = new SliderValue(
      "Skeletons Width", 0.5F, 0.5F, 5.0F, 0.5F, this, () -> this.isDefault() && this.esp2d.get() && this.skeletons.get()
   );

  // ---- Colors ----
   private final LabelValue groupColors = this.group("Colors");
   public final BoolValue boxSyncColor = new BoolValue("Box Sync Color", false, this, () -> this.isDefault() && this.esp2d.get() && this.box.get());
   public final ColorValue boxColor = new ColorValue(
      "Box Color", Color.RED, this, () -> this.isDefault() && this.esp2d.get() && this.box.get() && !this.boxSyncColor.get()
   );
   public final BoolValue healthBarSyncColor = new BoolValue("Health Bar Sync Color", false, this, () -> this.isDefault() && this.esp2d.get() && this.healthBar.get());
   public final ColorValue absorptionColor = new ColorValue(
      "Absorption Color",
      new Color(255, 255, 50),
      this,
      () -> this.isDefault() && this.esp2d.get() && this.healthBar.get() && !this.healthBarSyncColor.get()
   );
   public final ColorValue armorBarColor = new ColorValue(
      "Armor Bar Color", new Color(50, 255, 255), this, () -> this.isDefault() && this.esp2d.get() && this.armorBar.get()
   );
   public final ColorValue skeletonsColor = new ColorValue("Skeletons Color", Color.WHITE, this, () -> this.isDefault() && this.esp2d.get() && this.skeletons.get());

   private final ClassicESP classicESP = new ClassicESP();
   public final Map<Player, float[][]> playerRotationMap = new HashMap<>();
   private final Map<Player, float[]> entityPosMap = new HashMap<>();

   private boolean isDefault() {
      return this.mode.is("Default");
   }

   private boolean isClassic() {
      return this.mode.is("Classic");
   }

   @Override
   public void onDisable() {
      this.entityPosMap.clear();
      this.playerRotationMap.clear();
   }

   @EventTarget
   public void onRenderNameTag(RenderNameTagEvent event) {
      Entity entity = event.getEntity();
      if (this.isClassic()) {
  // Classic：开了 Name 就取消所有玩家的原版名字
         if (this.xyName.get() && entity instanceof Player) {
            event.setCancelled(true);
         }

         return;
      }

      if (this.tags.get() && this.entityPosMap.containsKey(entity)) {
         event.setCancelled(true);
      }

      if (this.fontTags.get() && this.entityPosMap.containsKey(entity)) {
         event.setCancelled(true);
      }
   }

   @EventTarget
   public void onWorld(WorldEvent event) {
      this.entityPosMap.clear();
      this.playerRotationMap.clear();
   }

   @EventTarget
   public void onRender2D(Render2DEvent event) {
      if (this.isClassic()) {
         this.classicESP.onRender2D(
            this.xyArmor.get(), this.xyHealth.get(), this.xyBox.get(), this.xyName.get(), this.xyBoxWidth.getValue(), this.getModule(NameTags.class).isEnabled()
         );
         return;
      }

      for (Player player : this.entityPosMap.keySet()) {
         if ((!(player.distanceTo(mc.player) < 1.0F) || !mc.options.getCameraType().isFirstPerson()) && RenderUtil.isInViewFrustum(player)) {
            float[] positions = this.entityPosMap.get(player);
            float x = positions[0];
            float y = positions[1];
            float x2 = positions[2];
            float y2 = positions[3];
            float health = player.getHealth();
            float maxHealth = player.getMaxHealth();
            float healthPercentage = health / maxHealth;
            if (this.fontTags.get()) {
               String hacker = this.getModule(HackerDetector.class).isHacker(player) ? ChatFormatting.RED + "[Hacker] " + ChatFormatting.RESET : "";
               String healthString = this.fonttagsHealth.get()
                  ? "" + ChatFormatting.WHITE + ChatFormatting.BOLD + " " + MathUtil.roundToHalf(player.getHealth()) + ChatFormatting.RESET
                  : "";
               String name = hacker + RenderUtil.legacyText(player.getDisplayName()) + healthString;
               float halfWidth = Fonts.interMedium.get(15.0F).getStringWidth(name) * 0.5F;
               float xDif = x2 - x;
               float middle = x + xDif / 2.0F;
               float textHeight = Fonts.interMedium.get(15.0F).getHeight() * 0.5F;
               float renderY = y - textHeight - 2.0F;
               float left = middle - halfWidth - 1.0F;
               float right = middle + halfWidth + 1.0F;
               if (this.fonttagsBackground.get()) {
                  Gui.drawRect(left, renderY - 4.0F, right, renderY + textHeight + 1.0F, new Color(0, 0, 0, 50).getRGB());
               }

               Fonts.interMedium.get(15.0F).drawStringWithShadow(name, middle - halfWidth, renderY - 1.5F, 0.5, -1);
            }

            if (!this.esp2d.get() && !this.tags.get()) {
               return;
            }

            if (this.tags.get()) {
               net.minecraft.client.gui.Font fontRenderer = mc.font;
               String hacker = this.getModule(HackerDetector.class).isHacker(player) ? ChatFormatting.RED + "[Hacker] " + ChatFormatting.RESET : "";
               String healthString = this.tagsHealth.get() ? " " + MathUtil.roundToHalf(player.getHealth()) + ChatFormatting.RED + "❤" : "";
               String name = hacker + RenderUtil.legacyText(player.getDisplayName()) + healthString;
               float halfWidth = fontRenderer.width(name) / 2.0F * this.tagsSize.getValue();
               float xDif = x2 - x;
               float middle = x + xDif / 2.0F;
               float textHeight = fontRenderer.lineHeight * this.tagsSize.getValue();
               float renderY = y - textHeight - 2.0F;
               float left = middle - halfWidth - 1.0F;
               float right = middle + halfWidth + 1.0F;
               if (this.tagsBackground.get()) {
                  Gui.drawRect(left, renderY - 1.0F, right, renderY + textHeight + 1.0F, -1778384896);
               }

               if (this.tagsHealthBar.get()) {
                  RenderUtil.drawRect(left, renderY + textHeight, (halfWidth + halfWidth + 1.0F) * healthPercentage, 0.5F, ColorUtil.getHealthColor(player));
               }

  // 1.8 FontRenderer.drawScaledString：translate + scale 后 drawStringWithShadow
               GlStateManager.pushMatrix();
               GlStateManager.translate(middle - halfWidth, renderY + 0.5F, 0.0F);
               GlStateManager.scale(this.tagsSize.getValue(), this.tagsSize.getValue(), this.tagsSize.getValue());
               RenderUtil.drawVanillaShadow(fontRenderer, name, 0.0F, 0.0F, -1);
               GlStateManager.popMatrix();
               if (this.item.get()) {
                  List<ItemStack> items = new ArrayList<>();
                  if (!player.getMainHandItem().isEmpty()) {
                     items.add(player.getMainHandItem());
                  }

                  for (int index = 3; index >= 0; index--) {
                     ItemStack stack = InventoryUtil.armor(player)[index];
                     if (stack != null && !stack.isEmpty()) {
                        items.add(stack);
                     }
                  }

                  float armorX = middle - items.size() * 18 / 2.0F * this.tagsSize.getValue();

                  for (ItemStack stack : items) {
                     RenderUtil.renderItemStack(
                        stack, armorX, renderY - 25.0F * this.tagsSize.getValue(), this.tagsSize.getValue() + this.tagsSize.getValue() / 2.0F, true
                     );
                     armorX += 18.0F * this.tagsSize.getValue();
                  }
               }
            }

            if (this.esp2d.get()) {
               GL11.glDisable(3553);
               GLUtil.startBlend();
               if (this.armorBar.get()) {
                  float armorPercentage = player.getArmorValue() / 20.0F;
                  float armorBarWidth = (x2 - x) * armorPercentage;
                  GL11.glColor4ub((byte)0, (byte)0, (byte)0, (byte)-106);
                  GL11.glBegin(7);
                  GL11.glVertex2f(x, y2 + 0.5F);
                  GL11.glVertex2f(x, y2 + 2.5F);
                  GL11.glVertex2f(x2, y2 + 2.5F);
                  GL11.glVertex2f(x2, y2 + 0.5F);
                  if (armorPercentage > 0.0F) {
                     RenderUtil.color(this.armorBarColor.getValue().getRGB());
                     GL11.glVertex2f(x + 0.5F, y2 + 1.0F);
                     GL11.glVertex2f(x + 0.5F, y2 + 2.0F);
                     GL11.glVertex2f(x + armorBarWidth - 0.5F, y2 + 2.0F);
                     GL11.glVertex2f(x + armorBarWidth - 0.5F, y2 + 1.0F);
                     RenderUtil.resetColor();
                  }

                  if (!this.healthBar.get()) {
                     GL11.glEnd();
                  }
               }

               if (this.healthBar.get()) {
                  float healthBarLeft = x - 2.5F;
                  float healthBarRight = x - 0.5F;
                  GL11.glColor4ub((byte)0, (byte)0, (byte)0, (byte)-106);
                  if (!this.armorBar.get()) {
                     GL11.glBegin(7);
                  }

                  GL11.glVertex2f(healthBarLeft, y);
                  GL11.glVertex2f(healthBarLeft, y2);
                  GL11.glVertex2f(healthBarRight, y2);
                  GL11.glVertex2f(healthBarRight, y);
                  healthBarLeft += 0.5F;
                  healthBarRight -= 0.5F;
                  float heightDif = y - y2;
                  float healthBarHeight = heightDif * healthPercentage;
                  float topOfHealthBar = y2 + 0.5F + healthBarHeight;
                  if (this.healthBarSyncColor.get()) {
                     int syncedcolor = this.getModule(Interface.class).color(0);
                     RenderUtil.color(syncedcolor);
                  } else {
                     int color = ColorUtil.getColorFromPercentage(healthPercentage);
                     RenderUtil.color(color);
                  }

                  GL11.glVertex2f(healthBarLeft, topOfHealthBar);
                  GL11.glVertex2f(healthBarLeft, y2 - 0.5F);
                  GL11.glVertex2f(healthBarRight, y2 - 0.5F);
                  GL11.glVertex2f(healthBarRight, topOfHealthBar);
                  RenderUtil.resetColor();
                  float absorption = player.getAbsorptionAmount();
                  float absorptionPercentage = Math.min(1.0F, absorption / 20.0F);
                  int absorptionColor = this.absorptionColor.getValue().getRGB();
                  float absorptionHeight = heightDif * absorptionPercentage;
                  float topOfAbsorptionBar = y2 + 0.5F + absorptionHeight;
                  if (this.healthBarSyncColor.get()) {
                     RenderUtil.color(this.getModule(Interface.class).color(0));
                  } else {
                     RenderUtil.color(absorptionColor);
                  }

                  GL11.glVertex2f(healthBarLeft, topOfAbsorptionBar);
                  GL11.glVertex2f(healthBarLeft, y2 - 0.5F);
                  GL11.glVertex2f(healthBarRight, y2 - 0.5F);
                  GL11.glVertex2f(healthBarRight, topOfAbsorptionBar);
                  RenderUtil.resetColor();
                  if (!this.box.get()) {
                     GL11.glEnd();
                  }
               }

               if (this.box.get()) {
                  GL11.glColor4ub((byte)0, (byte)0, (byte)0, (byte)-106);
                  if (!this.healthBar.get()) {
                     GL11.glBegin(7);
                  }

                  GL11.glVertex2f(x, y);
                  GL11.glVertex2f(x, y2);
                  GL11.glVertex2f(x + 1.5F, y2);
                  GL11.glVertex2f(x + 1.5F, y);
                  GL11.glVertex2f(x2 - 1.5F, y);
                  GL11.glVertex2f(x2 - 1.5F, y2);
                  GL11.glVertex2f(x2, y2);
                  GL11.glVertex2f(x2, y);
                  GL11.glVertex2f(x + 1.5F, y);
                  GL11.glVertex2f(x + 1.5F, y + 1.5F);
                  GL11.glVertex2f(x2 - 1.5F, y + 1.5F);
                  GL11.glVertex2f(x2 - 1.5F, y);
                  GL11.glVertex2f(x + 1.5F, y2 - 1.5F);
                  GL11.glVertex2f(x + 1.5F, y2);
                  GL11.glVertex2f(x2 - 1.5F, y2);
                  GL11.glVertex2f(x2 - 1.5F, y2 - 1.5F);
                  if (this.boxSyncColor.get()) {
                     RenderUtil.color(this.getModule(Interface.class).color(0));
                  } else {
                     RenderUtil.color(this.boxColor.getValue().getRGB());
                  }

                  GL11.glVertex2f(x + 0.5F, y + 0.5F);
                  GL11.glVertex2f(x + 0.5F, y2 - 0.5F);
                  GL11.glVertex2f(x + 1.0F, y2 - 0.5F);
                  GL11.glVertex2f(x + 1.0F, y + 0.5F);
                  GL11.glVertex2f(x2 - 1.0F, y + 0.5F);
                  GL11.glVertex2f(x2 - 1.0F, y2 - 0.5F);
                  GL11.glVertex2f(x2 - 0.5F, y2 - 0.5F);
                  GL11.glVertex2f(x2 - 0.5F, y + 0.5F);
                  GL11.glVertex2f(x + 0.5F, y + 0.5F);
                  GL11.glVertex2f(x + 0.5F, y + 1.0F);
                  GL11.glVertex2f(x2 - 0.5F, y + 1.0F);
                  GL11.glVertex2f(x2 - 0.5F, y + 0.5F);
                  GL11.glVertex2f(x + 0.5F, y2 - 1.0F);
                  GL11.glVertex2f(x + 0.5F, y2 - 0.5F);
                  GL11.glVertex2f(x2 - 0.5F, y2 - 0.5F);
                  GL11.glVertex2f(x2 - 0.5F, y2 - 1.0F);
                  RenderUtil.resetColor();
                  GL11.glEnd();
               }

               GL11.glEnable(3553);
               GLUtil.endBlend();
            }
         }
      }
   }

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      if (this.isClassic()) {
         this.entityPosMap.clear();
         this.classicESP.onRender3D();
         return;
      }

      boolean skeletons = this.skeletons.get();
      boolean project2D = this.esp2d.get() || this.tags.get();
      if (project2D && !this.entityPosMap.isEmpty()) {
         this.entityPosMap.clear();
      }

      if (skeletons) {
         GL11.glLineWidth(this.skeletonWidth.getValue());
         GL11.glEnable(3042);
         GL11.glBlendFunc(770, 771);
         GL11.glEnable(2848);
         RenderUtil.color(this.skeletonsColor.getValue().getRGB());
         GL11.glDisable(2929);
         GL11.glDisable(3553);
         GL11.glDepthMask(false);
         RenderUtil.resetColor();
      }

      float partialTicks = event.partialTicks();
      if (project2D) {
         GLUtil.beginProjectionBatch();
      }

      try {
         this.processPlayers(event, partialTicks, project2D, skeletons);
      } finally {
         GLUtil.endProjectionBatch();
      }

      if (skeletons) {
         GL11.glDepthMask(true);
         GL11.glDisable(3042);
         GL11.glEnable(3553);
         GL11.glDisable(2848);
         GL11.glEnable(2929);
      }
   }

   private void processPlayers(Render3DEvent event, float partialTicks, boolean project2D, boolean skeletons) {
      for (Player player : mc.level.players()) {
         if (project2D) {
            double posX = MathUtil.interpolate(player.xo, player.getX(), partialTicks) - Draw3D.cameraPos().x;
            double posY = MathUtil.interpolate(player.yo, player.getY(), partialTicks) - Draw3D.cameraPos().y;
            double posZ = MathUtil.interpolate(player.zo, player.getZ(), partialTicks) - Draw3D.cameraPos().z;
            double halfWidth = player.getBbWidth() / 2.0;
            AABB bb = new AABB(
                  posX - halfWidth, posY, posZ - halfWidth, posX + halfWidth, posY + player.getBbHeight() + (player.isShiftKeyDown() ? -0.2 : 0.1) + wtf.moonlight.accessory.AccessoryHooks.extraTop(player), posZ + halfWidth
               )
               .inflate(0.1, 0.1, 0.1);
            double[][] vectors = new double[][]{
               {bb.minX, bb.minY, bb.minZ},
               {bb.minX, bb.maxY, bb.minZ},
               {bb.minX, bb.maxY, bb.maxZ},
               {bb.minX, bb.minY, bb.maxZ},
               {bb.maxX, bb.minY, bb.minZ},
               {bb.maxX, bb.maxY, bb.minZ},
               {bb.maxX, bb.maxY, bb.maxZ},
               {bb.maxX, bb.minY, bb.maxZ}
            };
            float[] position = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, -1.0F, -1.0F};

            for (double[] vec : vectors) {
  // 1.8 gluProject 用相对相机的坐标（结果已是 GUI 坐标）
               float[] projection = GLUtil.project2D(
                  (float)vec[0], (float)vec[1], (float)vec[2], event.scaledResolution().getScaleFactor()
               );
               if (projection != null && projection[2] >= 0.0F && projection[2] < 1.0F) {
                  float pX = projection[0];
                  float pY = projection[1];
                  position[0] = Math.min(position[0], pX);
                  position[1] = Math.min(position[1], pY);
                  position[2] = Math.max(position[2], pX);
                  position[3] = Math.max(position[3], pY);
               }
            }

            this.entityPosMap.put(player, position);
         }

         if (skeletons) {
            this.drawSkeleton(partialTicks, player);
         }
      }
   }

   private void drawSkeleton(float pt, Player player) {
      float[][] entPos;
      if ((entPos = this.playerRotationMap.get(player)) != null) {
         GlStateManager.pushMatrix();
         float x = (float)(MathUtil.interpolate(player.xo, player.getX(), pt) - Draw3D.cameraPos().x);
         float y = (float)(MathUtil.interpolate(player.yo, player.getY(), pt) - Draw3D.cameraPos().y);
         float z = (float)(MathUtil.interpolate(player.zo, player.getZ(), pt) - Draw3D.cameraPos().z);
         GlStateManager.translate(x, y, z);
         boolean sneaking = player.isShiftKeyDown();
         float xOff = MathUtil.interpolate(player.yBodyRotO, player.yBodyRot, pt);
         float yOff = sneaking ? 0.6F : 0.75F;
         GlStateManager.rotate(-xOff, 0.0F, 1.0F, 0.0F);
         GlStateManager.translate(0.0F, 0.0F, sneaking ? -0.235F : 0.0F);
         GlStateManager.pushMatrix();
         GlStateManager.translate(-0.125F, yOff, 0.0F);
         if (entPos[3][0] != 0.0F) {
            GlStateManager.rotate(entPos[3][0] * (180.0F / (float)Math.PI), 1.0F, 0.0F, 0.0F);
         }

         if (entPos[3][1] != 0.0F) {
            GlStateManager.rotate(entPos[3][1] * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
         }

         if (entPos[3][2] != 0.0F) {
            GlStateManager.rotate(entPos[3][2] * (180.0F / (float)Math.PI), 0.0F, 0.0F, 1.0F);
         }

         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, -yOff, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.125F, yOff, 0.0F);
         if (entPos[4][0] != 0.0F) {
            GlStateManager.rotate(entPos[4][0] * (180.0F / (float)Math.PI), 1.0F, 0.0F, 0.0F);
         }

         if (entPos[4][1] != 0.0F) {
            GlStateManager.rotate(entPos[4][1] * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
         }

         if (entPos[4][2] != 0.0F) {
            GlStateManager.rotate(entPos[4][2] * (180.0F / (float)Math.PI), 0.0F, 0.0F, 1.0F);
         }

         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, -yOff, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.translate(0.0F, 0.0F, sneaking ? 0.25F : 0.0F);
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, sneaking ? -0.05F : 0.0F, sneaking ? -0.01725F : 0.0F);
         GlStateManager.pushMatrix();
         GlStateManager.translate(-0.375F, yOff + 0.55F, 0.0F);
         if (entPos[1][0] != 0.0F) {
            GlStateManager.rotate(entPos[1][0] * (180.0F / (float)Math.PI), 1.0F, 0.0F, 0.0F);
         }

         if (entPos[1][1] != 0.0F) {
            GlStateManager.rotate(entPos[1][1] * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
         }

         if (entPos[1][2] != 0.0F) {
            GlStateManager.rotate(-entPos[1][2] * (180.0F / (float)Math.PI), 0.0F, 0.0F, 1.0F);
         }

         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, -0.5F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.375F, yOff + 0.55F, 0.0F);
         if (entPos[2][0] != 0.0F) {
            GlStateManager.rotate(entPos[2][0] * (180.0F / (float)Math.PI), 1.0F, 0.0F, 0.0F);
         }

         if (entPos[2][1] != 0.0F) {
            GlStateManager.rotate(entPos[2][1] * (180.0F / (float)Math.PI), 0.0F, 1.0F, 0.0F);
         }

         if (entPos[2][2] != 0.0F) {
            GlStateManager.rotate(-entPos[2][2] * (180.0F / (float)Math.PI), 0.0F, 0.0F, 1.0F);
         }

         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, -0.5F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.rotate(xOff - player.yHeadRot, 0.0F, 1.0F, 0.0F);
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, yOff + 0.55F, 0.0F);
         if (entPos[0][0] != 0.0F) {
            GlStateManager.rotate(entPos[0][0] * (180.0F / (float)Math.PI), 1.0F, 0.0F, 0.0F);
         }

         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, 0.3F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.popMatrix();
         GlStateManager.rotate(sneaking ? 25.0F : 0.0F, 1.0F, 0.0F, 0.0F);
         GlStateManager.translate(0.0F, sneaking ? -0.16175F : 0.0F, sneaking ? -0.48025F : 0.0F);
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0, yOff, 0.0);
         GL11.glBegin(3);
         GL11.glVertex3f(-0.125F, 0.0F, 0.0F);
         GL11.glVertex3f(0.125F, 0.0F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, yOff, 0.0F);
         GL11.glBegin(3);
         GL11.glVertex3i(0, 0, 0);
         GL11.glVertex3f(0.0F, 0.55F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.pushMatrix();
         GlStateManager.translate(0.0F, yOff + 0.55F, 0.0F);
         GL11.glBegin(3);
         GL11.glVertex3f(-0.375F, 0.0F, 0.0F);
         GL11.glVertex3f(0.375F, 0.0F, 0.0F);
         GL11.glEnd();
         GlStateManager.popMatrix();
         GlStateManager.popMatrix();
      }
   }

   public boolean isValid(Entity entity) {
      if (!(entity instanceof Player player)) {
         return false;
      } else if (!player.isAlive()) {
         return false;
      } else {
         return player == mc.player ? false : RenderUtil.isBBInFrustum(entity.getBoundingBox()) && mc.level.players().contains(player);
      }
   }

   public boolean shouldDrawSkeletons() {
      return this.isEnabled() && this.isDefault() && this.skeletons.get();
   }

  // 由游戏钩子在 LivingEntityRenderer.submit 里 model.setupAnim 之后调用（1.8 在 RendererLivingEntity 里调用）
   public void addEntity(Player e, PlayerModel model) {
      this.playerRotationMap
         .put(
            e,
            new float[][]{
               {model.head.xRot, model.head.yRot, model.head.zRot},
               {model.rightArm.xRot, model.rightArm.yRot, model.rightArm.zRot},
               {model.leftArm.xRot, model.leftArm.yRot, model.leftArm.zRot},
               {model.rightLeg.xRot, model.rightLeg.yRot, model.rightLeg.zRot},
               {model.leftLeg.xRot, model.leftLeg.yRot, model.leftLeg.zRot}
            }
         );
   }

   public static void color(double red, double green, double blue, double alpha) {
      GL11.glColor4d(red, green, blue, alpha);
   }

   public static void color(int color) {
      GL11.glColor4ub((byte)(color >> 16 & 0xFF), (byte)(color >> 8 & 0xFF), (byte)(color & 0xFF), (byte)(color >> 24 & 0xFF));
   }

   public BoolValue getFontTags() {
      return this.fontTags;
   }
}
