package org.las.log.identity.session;

/** Fixed safe error: never attach token, key, payload or SQL exception messages. */
public final class SecurityStateException extends RuntimeException {
    public SecurityStateException() {
        super("LASLOG security state is unavailable or no longer current");
    }
}
