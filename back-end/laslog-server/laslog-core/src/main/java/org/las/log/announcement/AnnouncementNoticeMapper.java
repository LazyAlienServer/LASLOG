package org.las.log.announcement;

import java.time.Instant;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.las.log.platform.notification.NoticeContext;

@Mapper
public interface AnnouncementNoticeMapper extends NoticeContext.Reader {
    @Override
    List<NoticeContext.Match> read(
            @Param("viewer") NoticeContext.Viewer viewer,
            @Param("references") List<NoticeContext.Reference> references,
            @Param("now") Instant now);
}
