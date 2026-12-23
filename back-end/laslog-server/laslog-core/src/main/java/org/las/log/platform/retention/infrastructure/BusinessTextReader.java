package org.las.log.platform.retention.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.las.log.platform.retention.BusinessTextMetadata;

/** Read only visibility metadata, not a second copy of the business text. */
@Mapper
public interface BusinessTextReader extends BusinessTextMetadata {
    @Override
    @Select(
            """
            <script>
            SELECT record_id, public_field, expires_at, has_text, erased
            FROM laslog.business_text_fields
            WHERE resource_kind = #{kind} AND record_id IN
            <foreach item="id" collection="ids" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY public_field COLLATE "C"
            </script>
            """)
    @ConstructorArgs({
        @Arg(column = "record_id", javaType = UUID.class),
        @Arg(column = "public_field", javaType = String.class),
        @Arg(column = "expires_at", javaType = Instant.class),
        @Arg(column = "has_text", javaType = boolean.class),
        @Arg(column = "erased", javaType = boolean.class)
    })
    @Options(useCache = false)
    List<Field> textFields(@Param("kind") String kind, @Param("ids") List<UUID> ids);
}
