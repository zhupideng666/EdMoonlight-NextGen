package wtf.moonlight.module.impl.visual;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;

import com.cubk.EventTarget;
import java.awt.Color;
import java.util.ArrayList;
import wtf.moonlight.events.render.Render3DEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.impl.display.Interface;
import wtf.moonlight.module.impl.player.ChestStealer;
import wtf.moonlight.module.impl.visual.xylitol.XylitolBlockESP;
import wtf.moonlight.module.values.impl.BoolValue;
import wtf.moonlight.module.values.impl.ColorValue;
import wtf.moonlight.module.values.impl.ListValue;
import wtf.moonlight.util.player.BlockUtil;
import wtf.moonlight.util.render.RenderUtil;

@ModuleInfo(
   name = "ChestESP",
   category = Categor.Visual
)
public class ChestESP extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Default", "Box (Xylitol)", "TwoD (Xylitol)", "Outline (Xylitol)"}, "Default", this);
   public final BoolValue outline = new BoolValue("Outline", false, this, () -> this.mode.is("Default"));
   public final BoolValue filled = new BoolValue("Filled", true, this, () -> this.mode.is("Default"));
   // Xylitol BlockESP 的 Rainbow（只在 Xylitol 模式下显示）
   public final BoolValue rainbow = new BoolValue("Rainbow", false, this, () -> !this.mode.is("Default"));
   public final BoolValue syncColor = new BoolValue("Sync Color", false, this);
   public final ColorValue color = new ColorValue("Color", new Color(255, 255, 128, 150), this, () -> !this.syncColor.get());
   public final ColorValue openedColor = new ColorValue("Opened Color", new Color(255, 0, 0, 50), this);

   @EventTarget
   public void onRender3D(Render3DEvent event) {
      ArrayList<BlockPos> openedChest = ChestStealer.getOpenedChest();
      if (!this.mode.is("Default")) {
         // Xylitol BlockESP 的渲染方式，对象换成箱子 / 末影箱（BlockID / Radius 搜索不需要）
         Color base = this.rainbow.get() ? XylitolBlockESP.rainbow() : (this.syncColor.get() ? new Color(this.getModule(Interface.class).color(0), true) : this.color.getValue());

         for (BlockEntity tileEntity : BlockUtil.blockEntities()) {
            if ((tileEntity instanceof ChestBlockEntity || tileEntity instanceof EnderChestBlockEntity) && !tileEntity.isRemoved()) {
               XylitolBlockESP.render(this.mode.getValue(), tileEntity.getBlockPos(), openedChest.contains(tileEntity.getBlockPos()) ? this.openedColor.getValue() : base);
            }
         }

         return;
      }

      for (BlockEntity tileEntity : BlockUtil.blockEntities()) {
         if ((tileEntity instanceof ChestBlockEntity || tileEntity instanceof EnderChestBlockEntity)
            && !tileEntity.isRemoved()
            && mc.level.getBlockState(tileEntity.getBlockPos()) != null) {
            if (openedChest.contains(tileEntity.getBlockPos())) {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.openedColor.getValue().getRGB(), this.outline.get(), this.filled.get());
            } else if (this.syncColor.get()) {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.getModule(Interface.class).color(0), this.outline.get(), this.filled.get());
            } else {
               RenderUtil.renderBlock(tileEntity.getBlockPos(), this.color.getValue().getRGB(), this.outline.get(), this.filled.get());
            }
         }
      }
   }
}
