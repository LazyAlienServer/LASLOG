package org.las.log.platform.profile;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("laslog.profile.avatar")
public record AvatarBudgetProperties(@DefaultValue("16") int requestLimit, @DefaultValue("4") int perActorLimit,
        @DefaultValue("2") int databaseLimit, @DefaultValue("8") int writeLimit,
        @DefaultValue("2") int uploadLimit, @DefaultValue("1") int perActorUploadLimit,
        @DefaultValue("150994944") long bufferBytes, @DefaultValue("134217728") long decodeBytes,
        @DefaultValue("5000") long writeTimeoutMillis, @DefaultValue("false") boolean reverify) {
    AvatarBudget create(int poolSize) {
        if(databaseLimit>=poolSize)throw new IllegalArgumentException("avatar database limit must leave capacity in the business connection pool");
        return new AvatarBudget(requestLimit,perActorLimit,databaseLimit,writeLimit,uploadLimit,perActorUploadLimit,
                bufferBytes,decodeBytes,writeTimeoutMillis);
    }
}
