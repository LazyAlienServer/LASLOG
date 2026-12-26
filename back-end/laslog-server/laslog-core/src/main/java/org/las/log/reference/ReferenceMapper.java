package org.las.log.reference;

import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ReferenceMapper {
    record Edge(ReferenceKey.Kind kind, UUID id, String frozenTitle) {
        ReferenceKey key() {
            return new ReferenceKey(kind, id);
        }
    }

    Long document(ReferenceSource source);

    List<UUID> scopedDocuments(
            @Param("project") UUID project, @Param("field") ReferenceSource.Field field);

    Long create(ReferenceSource source);

    List<Edge> edges(@Param("document") long document);

    int removeEdges(@Param("document") long document);

    int insertEdges(@Param("document") long document, @Param("edges") List<Edge> edges);
}
