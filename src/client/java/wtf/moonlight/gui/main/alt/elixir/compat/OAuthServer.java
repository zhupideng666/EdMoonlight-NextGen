// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.gui.main.alt.elixir.compat;



import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import wtf.moonlight.gui.main.alt.elixir.account.MicrosoftAccount;

public class OAuthServer {
   private final OAuthHandler handler;
   private final MicrosoftAccount.AuthMethod authMethod;
   private final HttpServer httpServer;
   private final String context;
   private final ThreadPoolExecutor threadPoolExecutor;

   public OAuthServer(OAuthHandler handler, MicrosoftAccount.AuthMethod authMethod) throws IOException {
      this.handler = handler;
      this.authMethod = authMethod;
      this.httpServer = HttpServer.create(new InetSocketAddress("localhost", 21919), 0);
      this.context = "/login";
      this.threadPoolExecutor = (ThreadPoolExecutor)Executors.newFixedThreadPool(10);
   }

   public void start() {
      this.httpServer.createContext(this.context, new OAuthServer.OAuthHttpHandler(this, this.authMethod));
      this.httpServer.setExecutor(this.threadPoolExecutor);
      this.httpServer.start();
      this.handler
         .openUrl(
            MicrosoftAccount.replaceKeys(
               this.authMethod,
               "https://login.live.com/oauth20_authorize.srf?client_id=<client_id>&redirect_uri=<redirect_uri>&response_type=code&display=touch&scope=<scope>&prompt=select_account"
            )
         );
   }

   public void stop(boolean isInterrupt) {
      this.httpServer.stop(0);
      this.threadPoolExecutor.shutdown();
      if (isInterrupt) {
         this.handler.authError("Has been interrupted");
      }
   }

   static class OAuthHttpHandler implements HttpHandler {
      private OAuthServer server;
      private MicrosoftAccount.AuthMethod authMethod;

      OAuthHttpHandler(OAuthServer server, MicrosoftAccount.AuthMethod authMethod) {
         this.server = server;
         this.authMethod = authMethod;
      }

      @Override
      public void handle(HttpExchange exchange) throws IOException {
         Map<String, String> query = this.getQueryParams(exchange.getRequestURI().getQuery());
         if (query.containsKey("code")) {
            try {
               this.server.handler.authResult(MicrosoftAccount.buildFromAuthCode(query.get("code"), this.authMethod));
               this.response(exchange, "Login Success", 200);
            } catch (Exception var4) {
               var4.printStackTrace();
               this.server.handler.authError(var4.toString());
               this.response(exchange, "Error: " + var4, 500);
            }
         } else {
            this.server.handler.authError("No code in the query");
            this.response(exchange, "No code in the query", 500);
         }

         this.server.stop(false);
      }

      private Map<String, String> getQueryParams(String query) {
         Map<String, String> params = new HashMap<>();
         if (query != null) {
            String[] pairs = query.split("&");

            for (String pair : pairs) {
               int idx = pair.indexOf("=");
               params.put(pair.substring(0, idx), pair.substring(idx + 1));
            }
         }

         return params;
      }

      private void response(HttpExchange exchange, String message, int code) throws IOException {
         byte[] bytes = message.getBytes();
         exchange.sendResponseHeaders(code, bytes.length);
         OutputStream os = exchange.getResponseBody();
         os.write(bytes);
         os.close();
      }
   }
}
