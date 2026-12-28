package org.las.log.platform.visitor.infrastructure;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.AdminHistoryPage;
import org.las.log.platform.visitor.VisitorHistory;

@Mapper
public interface VisitorHistoryMapper {
    List<VisitorHistory.Assignment> list(
            @Param("issuer") String issuer,
            @Param("now") Instant now,
            @Param("filter") VisitorHistory.Filter filter,
            @Param("position") AdminHistoryPage.Position position,
            @Param("limit") int limit);
}
