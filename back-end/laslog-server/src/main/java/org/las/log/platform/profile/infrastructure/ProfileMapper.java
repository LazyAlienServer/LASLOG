package org.las.log.platform.profile.infrastructure;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProfileMapper {
    record Row(UUID id,String issuer,UUID subject,boolean terminal,boolean suspended,String displayName,String bio,
               Instant enteredAt,Instant updatedAt,long revision) {
        @Override public String toString(){return "ProfileRow[personal text REDACTED]";}
    }
    Row own(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Row lockOwn(@Param("issuer") String issuer,@Param("subject") UUID subject);
    int update(@Param("id") UUID id,@Param("revision") long revision,@Param("displayName") String displayName,
               @Param("bio") String bio,@Param("time") Instant time);
}
