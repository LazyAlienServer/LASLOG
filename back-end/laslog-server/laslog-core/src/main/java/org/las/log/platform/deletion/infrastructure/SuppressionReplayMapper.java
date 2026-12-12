package org.las.log.platform.deletion.infrastructure;

import java.util.UUID;
import org.apache.ibatis.annotations.*;

@Mapper
public interface SuppressionReplayMapper {
    record Checkpoint(UUID ledgerId,long sequence) { }
    Checkpoint checkpoint();
    int checkpointSave(@Param("ledger")UUID ledger,@Param("sequence")long sequence);
}
