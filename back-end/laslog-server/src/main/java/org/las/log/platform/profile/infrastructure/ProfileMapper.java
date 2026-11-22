package org.las.log.platform.profile.infrastructure;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ProfileMapper {
    record Row(UUID id,boolean member,String displayName,String bio,Instant enteredAt,Instant updatedAt,long revision) {
        @Override public String toString(){return "ProfileRow[REDACTED]";}
    }
    record Target(UUID id,String issuer,UUID subject,boolean member) { }
    record Text(UUID id,String displayName,String bio) {
        @Override public String toString(){return "ProfileText[REDACTED]";}
    }
    record Avatar(byte[] png) { }
    Row own(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Row lockOwn(@Param("issuer") String issuer,@Param("subject") UUID subject);
    int update(@Param("id") UUID id,@Param("revision") long revision,@Param("displayName") String displayName,
               @Param("bio") String bio,@Param("time") Instant time);
    boolean suppressed(@Param("id") UUID id);
    Target target(@Param("id") UUID id);
    Text presentation(@Param("id") UUID id);
    boolean hasAvatar(@Param("id") UUID id);
    Avatar avatar(@Param("id") UUID id);
    int putAvatar(@Param("id") UUID id,@Param("png") byte[] png);
    int deleteAvatar(@Param("id") UUID id);
    String contact(@Param("id") UUID id);
    int putContact(@Param("id") UUID id,@Param("qq") String qq);
    int deleteContact(@Param("id") UUID id);
    int touch(@Param("id") UUID id,@Param("revision") long revision,@Param("time") Instant time);
}
