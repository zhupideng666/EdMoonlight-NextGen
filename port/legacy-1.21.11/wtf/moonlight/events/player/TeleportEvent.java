package wtf.moonlight.events.player;

import com.cubk.impl.CancellableEvent;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

public final class TeleportEvent extends CancellableEvent {
   private ServerboundMovePlayerPacket response;
   private double posX;
   private double posY;
   private double posZ;
   private float yaw;
   private float pitch;

   public ServerboundMovePlayerPacket getResponse() {
      return this.response;
   }

   public double getPosX() {
      return this.posX;
   }

   public double getPosY() {
      return this.posY;
   }

   public double getPosZ() {
      return this.posZ;
   }

   public float getYaw() {
      return this.yaw;
   }

   public float getPitch() {
      return this.pitch;
   }

   public void setResponse(ServerboundMovePlayerPacket response) {
      this.response = response;
   }

   public void setPosX(double posX) {
      this.posX = posX;
   }

   public void setPosY(double posY) {
      this.posY = posY;
   }

   public void setPosZ(double posZ) {
      this.posZ = posZ;
   }

   public void setYaw(float yaw) {
      this.yaw = yaw;
   }

   public void setPitch(float pitch) {
      this.pitch = pitch;
   }

   public TeleportEvent(ServerboundMovePlayerPacket response, double posX, double posY, double posZ, float yaw, float pitch) {
      this.response = response;
      this.posX = posX;
      this.posY = posY;
      this.posZ = posZ;
      this.yaw = yaw;
      this.pitch = pitch;
   }
}
