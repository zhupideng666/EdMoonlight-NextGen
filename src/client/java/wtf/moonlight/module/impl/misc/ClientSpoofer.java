// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.module.impl.misc;
import wtf.moonlight.util.packet.PacketUtils;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;

import com.cubk.EventTarget;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import wtf.moonlight.events.packet.PacketEvent;
import wtf.moonlight.module.Categor;
import wtf.moonlight.module.Module;
import wtf.moonlight.module.ModuleInfo;
import wtf.moonlight.module.values.impl.ListValue;

@ModuleInfo(
   name = "ClientSpoofer",
   category = Categor.Misc
)
public class ClientSpoofer extends Module {
   public final ListValue mode = new ListValue("Mode", new String[]{"Lunar", "Feather", "Vanilla", "Forge", "Fabric"}, "Lunar", this);

   @EventTarget
   public void onPacket(PacketEvent packetEvent) {
  // EdMoonlight: 1.8 改写 MC|Brand 的 C17 数据；1.21 的客户端品牌是 BrandPayload（配置阶段发送），换成伪装的品牌
      if (packetEvent.getPacket() instanceof ServerboundCustomPayloadPacket packet
         && packet.payload() instanceof net.minecraft.network.protocol.common.custom.BrandPayload) {
         if (wtf.moonlight.util.LunarCompat.isLunar()) {
  // 真的在 Lunar 里：Lunar 发的就是它自己的真实品牌，换成旧的假版本号只会和 Lunar 其它包对不上
            return;
         }

         String mode = this.mode.getValue();

         String data = switch (mode) {
            case "Lunar" -> "lunarclient:v2.14.5-2411";
            case "Feather" -> "Feather Forge";
  // Edge 3.0.0 ClientSpoof (ClientBrandSpoofer)
            case "Vanilla" -> "vanilla";
            case "Forge" -> "forge";
            case "Fabric" -> "fabric";
            default -> "";
         };
         packetEvent.setCancelled(true);
         PacketUtils.sendPacketNoEvent(new ServerboundCustomPayloadPacket(new net.minecraft.network.protocol.common.custom.BrandPayload(data)));
      }
   }
}
