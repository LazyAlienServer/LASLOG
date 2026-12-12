package org.las.log.identity.access;

/** No remote payload, transport details or credentials escape into errors/logs. */
public final class SsoStateUnavailableException extends RuntimeException {
    public enum Kind { STATE_UNAVAILABLE,QUERY_BUDGET,RATE_LIMITED }
    private final Kind kind;
    private final java.time.Duration retryAfter;
    public SsoStateUnavailableException() {
        this(Kind.STATE_UNAVAILABLE,null);
    }
    public SsoStateUnavailableException(Kind kind,java.time.Duration retryAfter) {
        super("SSO account state could not be confirmed.");
        this.kind=kind;this.retryAfter=retryAfter;
    }
    public Kind kind(){return kind;}
    public java.time.Duration retryAfter(){return retryAfter;}
}
