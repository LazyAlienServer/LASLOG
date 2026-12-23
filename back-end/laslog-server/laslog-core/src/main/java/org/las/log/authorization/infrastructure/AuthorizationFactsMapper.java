package org.las.log.authorization.infrastructure;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
import org.las.log.authorization.AuthorizationSubjects;

/** Named bindings for the owner contract. The MyBatis proxy implements it directly. */
@Mapper
public interface AuthorizationFactsMapper extends AuthorizationSubjects {
    @Override
    Facts own(@Param("issuer") String issuer, @Param("subject") UUID subject);

    @Override
    Facts ownWithReadiness(@Param("issuer") String issuer, @Param("subject") UUID subject);

    @Override
    Facts target(@Param("id") UUID id);

    @Override
    Facts targetWithReadiness(@Param("id") UUID id);

    @Override
    List<UUID> shareProfiles(@Param("ids") List<UUID> ids);

    @Override
    long platformRevision();

    @Override
    List<Facts> activeProfilesAfter(@Param("after") UUID after, @Param("limit") int limit);
}
