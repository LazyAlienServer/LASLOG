package org.las.log.authorization.infrastructure;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface AuthorizationFactsMapper {
    /** ready is populated only by the protected readiness projections. */
    record Facts(UUID id,String issuer,UUID subject,boolean terminal,boolean entered,boolean member,boolean suspended,long revision,boolean administrator,Boolean ready) {
        public boolean sameAuthorization(Facts other){return id.equals(other.id)&&issuer.equals(other.issuer)&&subject.equals(other.subject)&&terminal==other.terminal&&entered==other.entered&&member==other.member&&suspended==other.suspended&&revision==other.revision&&administrator==other.administrator;}
    }
    Facts own(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Facts ownWithReadiness(@Param("issuer") String issuer,@Param("subject") UUID subject);
    Facts target(@Param("id") UUID id);
    Facts targetWithReadiness(@Param("id") UUID id);
    List<UUID> shareProfiles(@Param("ids") List<UUID> ids);
    long platformRevision();
}
