package wtf.moonlight.module.impl.visual;

import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.LabelValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.module.values.impl.SliderValue;

@ModuleInfo(
   name = "Animations",
   category = Categor.Visual
)
public class Animations extends Module {
  // ---- General ----
   private final LabelValue groupGeneral = this.group("General");
   public final ListValue type = new ListValue(
      "Block Anim",
      new String[]{
         "Swing",
         "Swong",
         "Swonk",
         "Swung",
         "Swang",
         "Swank",
         "Swack",
         "Jello",
         "Leaked",
         "Push",
         "Smooth",
         "Ethereal",
         "E",
         "Debug",
         "Jigsaw",
         "Lunar",
         "1.7",
         "Exhibition",
         "1.8 Loser",
  // 以下Legacy b131 Animations（与已有同名模式算法不同的加 " (Legacy)" 后缀）
         "1.8 (Legacy)",
         "Hide",
         "Swing (Legacy)",
         "Old",
         "Push (Legacy)",
         "Dash",
         "Slash",
         "Slide",
         "Scale",
         "Swank (Legacy)",
         "Swang (Legacy)",
         "Swonk (Legacy)",
         "Stella",
         "Small",
         "Edit",
         "Rhys",
         "Stab",
         "Float",
         "Modern",
         "Avatar",
         "Xiv",
         "Winter",
         "Yamato",
         "Slide Swing",
         "Small Push",
         "Reverse",
         "Invent",
         "Leaked (Legacy)",
         "Aqua",
         "Astro",
         "Fadeaway",
         "Astolfo",
         "Astolfo Spin",
         "Moon",
         "Moon Push",
         "Smooth (Legacy)",
         "Jigsaw (Legacy)",
         "Tap 1",
         "Tap 2",
         "Sigma 3",
         "Sigma 4"
      },
      "1.7",
      this
   );
   public final SliderValue exhibitionY = new SliderValue("Exhibition Y", 0.1F, 0.05F, 0.3F, 0.01F, this, () -> this.type.is("Exhibition"));
  // Legacy Swing-Animation：非防砍时的挥剑动画（Hide 防砍模式也用它）
   public final ListValue swingAnim = new ListValue("Swing Anim", new String[]{"1.8", "1.7", "Surge", "Smooth", "Dash"}, "1.8", this);
   public final BoolValue cancelEquip = new BoolValue("Cancel Equip", false, this);
   public final BoolValue cancelEquipBlockingOnly = new BoolValue("Cancel Equip Blocking Only", true, this, () -> this.cancelEquip.get());
   public final SliderValue swingSpeed = new SliderValue("Swing Slowdown", 1.0F, -200.0F, 1.0F, 50.0F, this);

  // ---- Item Offsets ----
   private final LabelValue groupItemOffsets = this.group("Item Offsets");
   public final SliderValue scaleValue = new SliderValue("Scale", 0.0F, -50.0F, 50.0F, this);
   public final SliderValue itemXValue = new SliderValue("Item-X", 0.0F, -1.0F, 1.0F, 0.05F, this);
   public final SliderValue itemYValue = new SliderValue("Item-Y", 0.0F, -1.0F, 1.0F, 0.05F, this);
   public final SliderValue itemZValue = new SliderValue("Item-Z", 0.0F, -1.0F, 1.0F, 0.05F, this);

  // ---- Block Offsets ----
   private final LabelValue groupBlockOffsets = this.group("Block Offsets");
   public final SliderValue blockXValue = new SliderValue("Block-X", 0.0F, -1.0F, 1.0F, 0.05F, this);
   public final SliderValue blockYValue = new SliderValue("Block-Y", 0.0F, -1.0F, 1.0F, 0.05F, this);
   public final SliderValue blockZValue = new SliderValue("Block-Z", 0.0F, -1.0F, 1.0F, 0.05F, this);

  // ---- Legacy ----
   private final LabelValue groupLegacy = this.group("Legacy");
   public final BoolValue blockhit = new BoolValue("1.7 Blockhit", true, this);
  // Orange 1.7 Animations 的 punching：吃东西/喝药/拉弓等使用物品时的挥动，与 blockhit 相互独立
   public final BoolValue punching = new BoolValue("1.7 Punching", true, this);
   public final BoolValue noUseAnim = new BoolValue("No Use Anim", false, this);
   public final BoolValue oldRod = new BoolValue("1.7 Rod", true, this);
   public final BoolValue oldEnchantGlint = new BoolValue("1.7 Enchant Glint", true, this);
   public final BoolValue oldHearts = new BoolValue("1.7 Hearts", true, this);
   public final BoolValue redArmor = new BoolValue("1.7 Red Armor", true, this);
   public final BoolValue deepRed = new BoolValue("1.7 Deep Red", true, this, () -> this.redArmor.get());
   public final BoolValue thirdPersonBlocking = new BoolValue("1.7 Third Person Block", true, this);
  // Detect legacy backends independently of the entry protocol; also applies while Animations is disabled.
   public final BoolValue hideOffhandShield = new BoolValue("Hide Offhand Shield", true, this);

   private final FirstPersonAnimations firstPerson = new FirstPersonAnimations();

  /** ClickGUI preview: the main hand holding {@code stack}, swing progress and blocking forced, into the bound offscreen target. */
   public void renderPreview(net.minecraft.client.player.AbstractClientPlayer player, net.minecraft.world.item.ItemStack stack, float swing, boolean blocking,
                             com.mojang.blaze3d.vertex.PoseStack pose) {
      FirstPersonAnimations.previewBlocking = blocking;
      try {
         mc.gameRenderer.lighting().setupFor(com.mojang.blaze3d.platform.Lighting.Entry.ITEMS_3D);
         wtf.moonlight.util.render.engine.Offscreen.renderFeatures(c -> this.renderFirstPerson(player, stack, 0.0F, 0.0F, 1.0F, swing, pose, c,
            net.minecraft.util.LightCoordsUtil.FULL_BRIGHT));
      } finally {
         FirstPersonAnimations.previewBlocking = null;
      }
   }

  /**
  * Hook (ItemInHandRenderer.renderArmWithItem, main hand): 1.8 ItemRenderer.renderItemInFirstPerson. The 1.8
  * transforms run on the pose, then the item is drawn with the 1.8 first-person display transform: the 1.21 model's own
  * first-person transform is undone and the 1.8 one applied instead (flat items: preTransform x2, firstperson
  * rotation [0, -135, 25] / rod [0, 45, 25], translation [0, 4, 2], scale 1.7; 3D blocks: x2, no display transform).
  */
   public boolean renderFirstPerson(net.minecraft.client.player.AbstractClientPlayer player, net.minecraft.world.item.ItemStack stack, float partialTicks,
                                    float equipProgress, float handHeight, float swingProgress, com.mojang.blaze3d.vertex.PoseStack pose,
                                    net.minecraft.client.renderer.SubmitNodeCollector collector, int light) {
      this.firstPerson.attemptSwing();
      pose.pushPose();
      if (!this.firstPerson.apply(pose, stack, partialTicks, equipProgress, handHeight, swingProgress)) {
         pose.popPose();
         return false;
      }

      net.minecraft.world.item.ItemDisplayContext context = net.minecraft.world.item.ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
      net.minecraft.client.renderer.item.ItemStackRenderState state = new net.minecraft.client.renderer.item.ItemStackRenderState();
      mc.getItemModelResolver().updateForTopItem(state, stack, context, player.level(), player, player.getId() + context.ordinal());
  // 1.8 display transform. Flat items: RenderItem.preTransform x2, the model's firstperson transform, then
  // RenderItem.renderItem x0.5, so the translation counts double. 3D blocks: ItemRenderer x2 and renderItem x0.5 cancel.
      if (!state.usesBlockLight()) {
         boolean rod = stack.getItem() instanceof net.minecraft.world.item.FishingRodItem;
         pose.translate(0.0F, 8.0F / 16.0F, 4.0F / 16.0F);
         pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(rod ? 45.0F : -135.0F));
         pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(25.0F));
         pose.scale(1.7F, 1.7F, 1.7F);
      }

  // undo the 1.21 first-person display transform that submit() applies (translate, rotate XYZ, scale)
      net.minecraft.client.resources.model.cuboid.ItemTransform vanilla = RenderStates.firstTransform(state);
      if (vanilla != net.minecraft.client.resources.model.cuboid.ItemTransform.NO_TRANSFORM) {
         pose.scale(1.0F / vanilla.scale().x(), 1.0F / vanilla.scale().y(), 1.0F / vanilla.scale().z());
         pose.mulPose(new org.joml.Quaternionf().rotationXYZ(
            (float)Math.toRadians(vanilla.rotation().x()), (float)Math.toRadians(vanilla.rotation().y()), (float)Math.toRadians(vanilla.rotation().z())).invert());
         pose.translate(-vanilla.translation().x(), -vanilla.translation().y(), -vanilla.translation().z());
      }
  // (both versions end with the same -0.5 centring, so it cancels out)

      // Fun > Item Spin：这条 1.8 手部路径直接 submit，不经过 ItemInHandRenderer.renderItem，旋转在这里补一次
      wtf.moonlight.module.impl.fun.ItemSpin.applyToPose(pose, player, net.minecraft.world.InteractionHand.MAIN_HAND, stack);

      state.submit(pose, collector, light, net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, 0);
      pose.popPose();
      return true;
   }
}
