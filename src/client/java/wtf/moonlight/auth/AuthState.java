package wtf.moonlight.auth;

/** Website account state for the whole client. Only {@link #SIGNED_IN} may use online features (IRC, config market). */
public enum AuthState {
  /** Startup check not finished yet. */
   UNKNOWN,
  /** A token is stored and accepted (or could not be checked because the site was unreachable). */
   SIGNED_IN,
  /** No token, or the site rejected it. The client asks the user to sign in. */
   SIGNED_OUT,
  /** The user chose "skip sign-in" for this launch: restricted mode, online features are refused. */
   GUEST
}
