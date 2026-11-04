package org.las.log.persistence;

import java.time.Instant;
import java.util.UUID;

import org.apache.ibatis.annotations.Param;

/** Test-only fixture registered explicitly, never a production domain mapper. */
public interface MyBatisFixtureMapper {
    enum State { ACTIVE, ENDED }
    record Row(UUID id, Instant changedAt, Instant expiresAt, long version, State state, String note) { }

    int insert(Row row);
    Row find(@Param("id") UUID id);
    Row lock(@Param("id") UUID id);
    int update(@Param("id") UUID id, @Param("version") long version, @Param("note") String note);
    UUID insertReturning(Row row);
}
