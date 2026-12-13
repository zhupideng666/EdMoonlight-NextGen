// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.utils;
import wtf.moonlight.gui.main.alt.auth.SessionManager;

import net.minecraft.ChatFormatting;
import net.minecraft.client.User;

import wtf.moonlight.util.misc.InstanceAccess;

public final class AltLoginThread extends Thread {
   private final String password;
   private String status;
   private final String username;

   public AltLoginThread(String username, String password) {
      super("Alt Login Thread");
      this.username = username;
      this.password = password;
      this.status = ChatFormatting.GRAY + "Waiting...";
   }

   private User createSession(String username, String password) {
  // EdMoonlight: 1.8 used OpenAuth's credentials login; MinecraftAuth has the same Microsoft credentials flow
      try {
         net.raphimc.minecraftauth.java.JavaAuthManager auth = net.raphimc.minecraftauth.java.JavaAuthManager.create(net.raphimc.minecraftauth.MinecraftAuth.createHttpClient())
            .login(net.raphimc.minecraftauth.msa.service.impl.CredentialsMsaAuthService::new, new net.raphimc.minecraftauth.msa.model.MsaCredentials(username, password));
         net.raphimc.minecraftauth.java.model.MinecraftProfile profile = auth.getMinecraftProfile().getUpToDate();
         return SessionManager.create(profile.getName(), profile.getId(), auth.getMinecraftToken().getUpToDate().getToken(), "microsoft");
      } catch (Exception var4) {
         return null;
      }
   }

   @Override
   public void run() {
      if (this.password.isEmpty()) {
         SessionManager.setSession(SessionManager.create(this.username, "", "", "mojang"));
         this.status = ChatFormatting.GREEN + "Logged in. (" + this.username + " - offline name)";
      } else {
         this.status = ChatFormatting.YELLOW + "Logging in...";
         User auth = this.createSession(this.username, this.password);
         if (auth == null) {
            this.status = ChatFormatting.RED + "Login failed!";
         } else {
            this.status = ChatFormatting.GREEN + "Logged in as " + auth.getName();
            SessionManager.setSession(auth);
         }
      }
   }

   public String getStatus() {
      return this.status;
   }

   public void setStatus(String status) {
      this.status = status;
   }
}
