package org.las.log.work;
import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
@Mapper
public interface WorkOperationMapper {
 record Operation(UUID operationId,UUID actorId,UUID workId,UUID targetId,String action,String outcome,Instant acceptedAt,Instant retainUntil,Long workVersion,Long filesVersion) { }
 record Key(UUID operationId,String fingerprint,Instant replayUntil) { }
 boolean keyLock(@Param("actor") UUID actor,@Param("key") String key);
 Key key(@Param("actor") UUID actor,@Param("digest") String digest);
 Operation operation(@Param("id") UUID id,@Param("actor") UUID actor);
 int insert(Operation row);
 int keyInsert(@Param("actor") UUID actor,@Param("digest") String digest,@Param("operation") UUID operation,@Param("fingerprint") String fingerprint,@Param("at") Instant at);
}
