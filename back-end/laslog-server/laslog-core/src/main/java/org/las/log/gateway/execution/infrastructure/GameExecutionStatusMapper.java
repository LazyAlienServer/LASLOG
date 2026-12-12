package org.las.log.gateway.execution.infrastructure;

import java.util.UUID;
import org.apache.ibatis.annotations.*;

/** Shared SQL contract inherited by owning domain mappers;authorization stays with each owner. */
@Mapper
public interface GameExecutionStatusMapper {
    record Counts(long pending,long applied,long unattributed) { }
    Counts gameExecutionCounts(@Param("kind") String kind,@Param("id") UUID id,@Param("target") UUID target);
}
