package org.las.log.authorization.infrastructure;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AuthorizationFactsMapper {
    record Facts(UUID id,String issuer,UUID subject,boolean terminal,boolean entered,boolean member,boolean suspended,long revision,boolean administrator) { }
    Facts own(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Facts target(@Param("id") UUID id);
    List<UUID> shareProfiles(@Param("ids") List<UUID> ids);
    long platformRevision();
}
