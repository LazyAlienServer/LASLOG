package org.las.log.platform.audit;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface InvestigationAccessMapper {
    @Insert(
            "INSERT INTO laslog.poll_investigation_access(event_id,poll_id,actor_id,subject_id,reason,outcome,occurred_at,retain_until,actor_issuer,actor_subject) VALUES(#{event},#{poll},#{actor},#{subject},#{reason},#{outcome},#{at},#{until},#{issuer},#{actorSubject})")
    int access(
            @Param("event") UUID event,
            @Param("poll") UUID poll,
            @Param("actor") UUID actor,
            @Param("subject") UUID subject,
            @Param("reason") String reason,
            @Param("outcome") String outcome,
            @Param("at") Instant at,
            @Param("until") Instant until,
            @Param("issuer") String issuer,
            @Param("actorSubject") UUID actorSubject);

    @Insert(
            "INSERT INTO laslog.announcement_investigation_access(event_id,announcement_id,revision_id,file_id,actor_id,actor_issuer,actor_subject,reason,outcome,occurred_at,retain_until) VALUES(#{event},#{announcement},#{revision},#{file},#{actor},#{issuer},#{actorSubject},#{reason},#{outcome},#{at},#{until})")
    int announcementAccess(
            @Param("event") UUID event,
            @Param("announcement") UUID announcement,
            @Param("revision") UUID revision,
            @Param("file") UUID file,
            @Param("actor") UUID actor,
            @Param("issuer") String issuer,
            @Param("actorSubject") UUID actorSubject,
            @Param("reason") String reason,
            @Param("outcome") String outcome,
            @Param("at") Instant at,
            @Param("until") Instant until);
}
