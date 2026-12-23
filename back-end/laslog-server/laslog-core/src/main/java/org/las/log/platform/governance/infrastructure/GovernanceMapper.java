package org.las.log.platform.governance.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface GovernanceMapper {
    record Gate(boolean initialized, long revision) {}

    record Profile(
            UUID id,
            String issuer,
            UUID subject,
            boolean terminal,
            boolean member,
            boolean suspended,
            long revision,
            boolean administrator) {}

    record Change(
            UUID id,
            String issuer,
            UUID subject,
            UUID target,
            String targetIssuer,
            UUID targetSubject,
            boolean before,
            boolean after,
            long revision,
            Instant time) {}

    record AccessChange(
            UUID id,
            String issuer,
            UUID subject,
            UUID target,
            String action,
            boolean beforeMember,
            boolean afterMember,
            boolean beforeSuspended,
            boolean afterSuspended,
            long revision,
            String impactDigest,
            String reason,
            Instant time,
            Instant retainUntil) {}

    Gate lockGate();

    List<Profile> administrators();

    Profile profile(@Param("id") UUID id);

    int appoint(@Param("id") UUID id, @Param("time") Instant time);

    int revoke(@Param("id") UUID id);

    int advanceProfile(@Param("id") UUID id);

    int advanceGate();

    int recordChange(Change change);

    int recordReason(
            @Param("event") UUID event,
            @Param("reason") String reason,
            @Param("until") Instant until);

    List<String> responsibilityDomains();

    int accessState(
            @Param("id") UUID id,
            @Param("member") boolean member,
            @Param("suspended") boolean suspended);

    int recordAccessChange(AccessChange change);
}
