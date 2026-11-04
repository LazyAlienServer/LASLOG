package org.las.log.api;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/** RFC9562 UUIDv7 for new business/audit records; random bits, never authorization or clock authority. */
public final class BusinessIds {
    private static final SecureRandom RANDOM=new SecureRandom();
    private BusinessIds(){ }
    public static UUID at(Instant time) {
        long millis=time.toEpochMilli();
        if(millis<0 || millis>0xffffffffffffL) throw new IllegalArgumentException("Business ID time is outside UUIDv7 range");
        return new UUID((millis<<16) | 0x7000L | (RANDOM.nextLong() & 0xfffL),
                (RANDOM.nextLong() & 0x3fffffffffffffffL) | 0x8000000000000000L);
    }
}
