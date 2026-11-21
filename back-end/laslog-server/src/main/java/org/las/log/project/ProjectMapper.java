package org.las.log.project;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
public interface ProjectMapper {
    record Row(UUID projectId,String lifecycle,String visibility,boolean visitorAdmission,long managementVersion,long ownerSetVersion,boolean suspensionImposed,Instant suspensionUntil,Instant createdAt,String archiveReason,String name,String summary) { }
    record Access(UUID projectId,Row project,boolean owner,boolean member,boolean administrator,boolean memberManage,boolean readable,boolean suspended,Instant authorityUntil,boolean profileUpdate) { }
    Access access(@Param("id") UUID id,@Param("principal") UUID principal,@Param("platformMember") boolean platformMember,@Param("platformAdmin") boolean platformAdmin,@Param("at") Instant at);
    List<Access> list(@Param("principal") UUID principal,@Param("platformMember") boolean platformMember,@Param("platformAdmin") boolean platformAdmin,@Param("relationship") String relationship,@Param("at") Instant at,@Param("lastTime") Instant lastTime,@Param("lastId") UUID lastId,@Param("limit") int limit);
    List<ProjectQueryService.Member> members(@Param("id") UUID id,@Param("after") UUID after,@Param("limit") int limit);
}
