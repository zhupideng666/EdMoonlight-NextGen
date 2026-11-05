package wtf.moonlight.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.ClientInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import wtf.moonlight.util.input.Keyboard;
import wtf.moonlight.util.misc.InstanceAccess;

public class MovementInputFromKeyboard extends ClientInput implements InstanceAccess {
   public float moveStrafe;
   public float moveForward;
   public boolean jump;
   public boolean sneak;

   public void updatePlayerMoveState() {
      this.tick();
   }

   @Override
   public void tick() {
      this.moveStrafe = 0.0F;
      this.moveForward = 0.0F;
      boolean forward = Keyboard.isKeyDown(keyCode(mc.options.keyUp));
      boolean backward = Keyboard.isKeyDown(keyCode(mc.options.keyDown));
      boolean left = Keyboard.isKeyDown(keyCode(mc.options.keyLeft));
      boolean right = Keyboard.isKeyDown(keyCode(mc.options.keyRight));
      if (forward) {
         this.moveForward++;
      }

      if (backward) {
         this.moveForward--;
      }

      if (left) {
         this.moveStrafe++;
      }

      if (right) {
         this.moveStrafe--;
      }

      this.jump = Keyboard.isKeyDown(keyCode(mc.options.keyJump));
      this.sneak = Keyboard.isKeyDown(keyCode(mc.options.keyShift));
      if (this.sneak) {
         this.moveStrafe = (float)(this.moveStrafe * 0.3);
         this.moveForward = (float)(this.moveForward * 0.3);
      }

      this.keyPresses = new Input(forward, backward, left, right, this.jump, this.sneak, mc.options.keySprint.isDown());
      this.moveVector = new Vec2(this.moveStrafe, this.moveForward);
   }

   private static int keyCode(KeyMapping mapping) {
      return InputConstants.getKey(mapping.saveString()).getValue();
   }
}
