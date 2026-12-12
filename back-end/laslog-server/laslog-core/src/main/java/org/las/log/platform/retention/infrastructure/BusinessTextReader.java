package org.las.log.platform.retention.infrastructure;

import java.time.Instant;
import java.util.*;
import org.apache.ibatis.annotations.*;

/** Inherited by owning mappers; metadata only, never a second copy of the text. */
public interface BusinessTextReader {
    record Field(String name,Instant expiresAt,boolean hasText,boolean erased) { }
    @Select("SELECT public_field,expires_at,has_text,erased FROM laslog.business_text_fields WHERE resource_kind=#{kind} AND record_id=#{id} ORDER BY public_field")
    @ConstructorArgs({@Arg(column="public_field",javaType=String.class),@Arg(column="expires_at",javaType=Instant.class),@Arg(column="has_text",javaType=boolean.class),@Arg(column="erased",javaType=boolean.class)})
    @Options(useCache=false)
    List<Field> textFields(@Param("kind")String kind,@Param("id")UUID id);
}
