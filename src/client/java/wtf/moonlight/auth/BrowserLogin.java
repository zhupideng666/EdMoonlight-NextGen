package wtf.moonlight.auth;

import java.util.concurrent.CompletableFuture;

/** A running browser sign-in. {@link #cancel()} is safe to call at any time and more than once. */
public final class BrowserLogin {
  /** Called once the site handed out a code (any thread). */
   public interface Listener {
      void started(String code, String url, long deadlineMillis);
   }

   final CompletableFuture<AuthResult> result = new CompletableFuture<>();
   volatile Thread worker;
   volatile boolean cancelled;

   BrowserLogin() {
   }

  /** Completes with the outcome (never exceptionally). */
   public CompletableFuture<AuthResult> result() {
      return this.result;
   }

   public boolean isRunning() {
      return !this.result.isDone();
   }

   public void cancel() {
      this.cancelled = true;
      Thread t = this.worker;
      if (t != null) {
         t.interrupt();
      }
   }
}
