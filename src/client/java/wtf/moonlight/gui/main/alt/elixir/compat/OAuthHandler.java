// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.elixir.compat;



import wtf.moonlight.gui.main.alt.elixir.account.MicrosoftAccount;

public interface OAuthHandler {
   void openUrl(String var1);

   void authResult(MicrosoftAccount var1);

   void authError(String var1);
}
