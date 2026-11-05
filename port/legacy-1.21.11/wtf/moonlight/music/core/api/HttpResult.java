// EdMoonlight-PORT: mechanically pre-translated from 1.8, not reviewed yet
package wtf.moonlight.music.core.api;



import java.util.List;
import java.util.Map;
import java.util.Optional;

public record HttpResult(int status, String body, Map<String, List<String>> headers) {
   public List<String> headers(String name) {
      for (Map.Entry<String, List<String>> e : this.headers.entrySet()) {
         if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
            return e.getValue();
         }
      }

      return List.of();
   }

   public Optional<String> header(String name) {
      List<String> values = this.headers(name);
      return values.isEmpty() ? Optional.empty() : Optional.of(values.get(0));
   }
}
