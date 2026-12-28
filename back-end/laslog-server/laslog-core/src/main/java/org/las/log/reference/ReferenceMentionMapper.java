package org.las.log.reference;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReferenceMentionMapper {
    record Seen(UUID id, boolean included, boolean notified) {}

    record Mention(UUID id, boolean notified) {}

    List<Seen> seen(@Param("source") ReferenceSource source, @Param("ids") Set<UUID> ids);

    int clearUnsent(@Param("source") ReferenceSource source, @Param("current") Set<UUID> current);

    int retireSent(@Param("source") ReferenceSource source, @Param("current") Set<UUID> current);

    int include(@Param("source") ReferenceSource source, @Param("rows") List<Mention> rows);
}
