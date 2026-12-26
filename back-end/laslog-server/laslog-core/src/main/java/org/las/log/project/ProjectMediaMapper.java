package org.las.log.project;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.*;
import org.apache.ibatis.type.ArrayTypeHandler;
import org.las.log.project.ProjectMediaDocuments.Key;

@Mapper
public interface ProjectMediaMapper {
    @Select(
            """
        SELECT NOT EXISTS (
          SELECT 1 FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
          WHERE c.owner_kind<>'PROJECT_MEDIA' OR c.owner_id<>i.project_id OR c.state<>'ACTIVE'
             OR c.size<=0
        ) AND NOT EXISTS (
          SELECT 1 FROM laslog.content_files c WHERE c.owner_kind='PROJECT_MEDIA'
          AND NOT EXISTS (SELECT 1 FROM laslog.project_media_images i WHERE i.image_id=c.file_id)
        )
        """)
    boolean fileCatalogConsistent();

    record Article(String description, String derivedSummary) {}

    record Due(UUID projectId, UUID imageId) {}

    record Document(String state, UUID principal, UUID target, String base, Instant until) {}

    record Usage(long bytes, int images, long maxImageBytes) {}

    record DocumentRow(
            UUID project, ProjectMediaDocuments.Kind kind, UUID document, String state) {}

    record RestorationRow(
            UUID project,
            ProjectMediaDocuments.Kind kind,
            UUID document,
            String state,
            long bytes,
            int images,
            long maxImageBytes,
            UUID[] linked,
            boolean ownerExists,
            String markdown) {}

    record SourceRow(UUID project, UUID document, String markdown) {}

    @Select(
            """
        <script>
        SELECT s.project_id, s.document_id, s.markdown
        FROM (
          <choose>
            <when test="kind.name() == 'DESCRIPTION'">
              SELECT project_id, project_id AS document_id, description AS markdown
              FROM laslog.project_presentations
            </when>
            <when test="kind.name() == 'TASK'">
              SELECT project_id, task_id AS document_id, description AS markdown
              FROM laslog.project_tasks
            </when>
            <when test="kind.name() == 'TASK_COMPLETION'">
              SELECT project_id, task_id AS document_id, completion_note AS markdown
              FROM laslog.project_tasks
            </when>
            <otherwise>
              SELECT s.project_id, s.stage_id AS document_id, s.description AS markdown
              FROM laslog.project_progress_stages s JOIN laslog.projects p USING(project_id)
              WHERE p.project_type=CASE WHEN #{kind}='STAGE' THEN 'ENGINEERING' ELSE 'LONG_TERM' END
            </otherwise>
          </choose>
        ) s
        WHERE s.markdown IS NOT NULL AND s.markdown&lt;&gt;''
        <if test="after != null">
          AND (s.project_id,s.document_id)&gt;(#{after.project},#{after.document})
        </if>
        AND NOT EXISTS (
          SELECT 1 FROM laslog.project_media_documents d
          WHERE d.project_id=s.project_id AND d.document_kind=#{kind}
            AND d.document_id=s.document_id AND d.state='BOUND'
        )
        ORDER BY s.project_id,s.document_id LIMIT #{limit}
        </script>
        """)
    List<SourceRow> sourcesWithoutBinding(
            @Param("kind") ProjectMediaDocuments.Kind kind,
            @Param("after") SourceRow after,
            @Param("limit") int limit);

    @Select(
            """
        SELECT state,attempt_principal,attempt_target,attempt_base,attempt_until FROM laslog.project_media_documents
        WHERE project_id=#{key.project} AND document_kind=#{key.kind} AND document_id=#{key.document}
        """)
    Document document(@Param("key") ProjectMediaDocuments.Key key);

    @Insert(
            """
        INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state)
        VALUES(#{key.project},#{key.kind},#{key.document},'BOUND')
        ON CONFLICT(project_id,document_kind,document_id) DO NOTHING
        """)
    int bind(@Param("key") ProjectMediaDocuments.Key key);

    @Insert(
            """
        INSERT INTO laslog.project_media_documents(project_id,document_kind,document_id,state,
            attempt_principal,attempt_target,attempt_base,attempt_until)
        VALUES(#{key.project},#{key.kind},#{key.document},'STAGING',
            #{owner.principal},#{owner.target},#{owner.base},#{until})
        """)
    int reserve(
            @Param("key") ProjectMediaDocuments.Key key,
            @Param("owner") ProjectMediaDocuments.AttemptOwner owner,
            @Param("until") Instant until);

    @Update(
            """
        UPDATE laslog.project_media_documents SET state='BOUND',attempt_principal=NULL,attempt_target=NULL,
            attempt_base=NULL,attempt_until=NULL
        WHERE project_id=#{key.project} AND document_kind=#{key.kind} AND document_id=#{key.document}
        AND state='STAGING' AND attempt_principal=#{owner.principal} AND attempt_target=#{owner.target}
        AND attempt_base=#{owner.base} AND attempt_until>#{at}
        """)
    int adoptAttempt(
            @Param("key") ProjectMediaDocuments.Key key,
            @Param("owner") ProjectMediaDocuments.AttemptOwner owner,
            @Param("at") Instant at);

    @Update(
            """
        UPDATE laslog.project_media_images SET unreferenced_at=#{at}
        WHERE project_id=#{key.project} AND document_kind=#{key.kind} AND document_id=#{key.document}
        AND unreferenced_at IS NULL
        """)
    int unlinkAll(@Param("key") ProjectMediaDocuments.Key key, @Param("at") Instant at);

    @Update(
            """
        UPDATE laslog.project_media_documents SET state='RELEASED',attempt_principal=NULL,
            attempt_target=NULL,attempt_base=NULL,attempt_until=NULL
        WHERE project_id=#{key.project} AND document_kind=#{key.kind} AND document_id=#{key.document}
        AND state<>'RELEASED'
        """)
    int release(@Param("key") ProjectMediaDocuments.Key key);

    @Select(
            """
        SELECT project_id,document_kind,document_id,state FROM laslog.project_media_documents d
        WHERE (state='RELEASED' OR state='STAGING' AND attempt_until<=#{at})
        AND NOT EXISTS(SELECT 1 FROM laslog.project_media_images i
          WHERE (i.project_id,i.document_kind,i.document_id)=(d.project_id,d.document_kind,d.document_id))
        ORDER BY project_id,document_kind,document_id LIMIT #{limit}
        """)
    List<DocumentRow> emptyExpired(@Param("at") Instant at, @Param("limit") int limit);

    @Delete(
            """
        DELETE FROM laslog.project_media_documents d WHERE (project_id,document_kind,document_id)=
        (#{key.project},#{key.kind},#{key.document}) AND (state='RELEASED' OR state='STAGING' AND attempt_until<=#{at})
        AND NOT EXISTS(SELECT 1 FROM laslog.project_media_images i
          WHERE (i.project_id,i.document_kind,i.document_id)=(d.project_id,d.document_kind,d.document_id))
        """)
    int forget(@Param("key") ProjectMediaDocuments.Key key, @Param("at") Instant at);

    @ConstructorArgs({
        @Arg(column = "project_id", javaType = UUID.class),
        @Arg(column = "document_kind", javaType = ProjectMediaDocuments.Kind.class),
        @Arg(column = "document_id", javaType = UUID.class),
        @Arg(column = "state", javaType = String.class),
        @Arg(column = "bytes", javaType = long.class),
        @Arg(column = "images", javaType = int.class),
        @Arg(column = "max_image_bytes", javaType = long.class),
        @Arg(column = "linked", javaType = UUID[].class, typeHandler = ArrayTypeHandler.class),
        @Arg(column = "owner_exists", javaType = boolean.class),
        @Arg(column = "markdown", javaType = String.class)
    })
    @Select(
            """
        <script>
        WITH page AS MATERIALIZED (
            SELECT project_id,document_kind,document_id,state FROM laslog.project_media_documents
            <if test="after != null">WHERE (project_id,document_kind,document_id)&gt;
                (#{after.project},#{after.kind},#{after.document})</if>
            ORDER BY project_id,document_kind,document_id LIMIT #{limit}
        )
        SELECT d.project_id,d.document_kind,d.document_id,d.state,i.bytes,i.images,i.max_image_bytes,i.linked,
            CASE d.document_kind WHEN 'DESCRIPTION' THEN p.project_id IS NOT NULL
                WHEN 'TASK' THEN t.task_id IS NOT NULL WHEN 'TASK_COMPLETION' THEN t.task_id IS NOT NULL
                WHEN 'STAGE' THEN s.stage_id IS NOT NULL WHEN 'MILESTONE' THEN s.stage_id IS NOT NULL
                ELSE false END AS owner_exists,
            CASE d.document_kind WHEN 'DESCRIPTION' THEN a.description WHEN 'TASK' THEN t.description
                WHEN 'TASK_COMPLETION' THEN t.completion_note ELSE s.description END AS markdown
        FROM page d
        LEFT JOIN laslog.projects p ON p.project_id=d.project_id AND d.state='BOUND'
        LEFT JOIN laslog.project_presentations a ON a.project_id=p.project_id AND d.document_kind='DESCRIPTION'
        LEFT JOIN laslog.project_tasks t ON (t.project_id,t.task_id)=(d.project_id,d.document_id)
            AND d.state='BOUND' AND d.document_kind IN ('TASK','TASK_COMPLETION')
        LEFT JOIN laslog.project_progress_stages s ON (s.project_id,s.stage_id)=(p.project_id,d.document_id)
            AND ((d.document_kind='STAGE' AND p.project_type='ENGINEERING')
                OR (d.document_kind='MILESTONE' AND p.project_type='LONG_TERM'))
        CROSS JOIN LATERAL (
            SELECT COALESCE(sum(c.size),0)::bigint AS bytes,count(*)::int AS images,
                COALESCE(max(c.size),0)::bigint AS max_image_bytes,
                COALESCE(array_agg(m.image_id) FILTER (WHERE m.unreferenced_at IS NULL
                    AND c.owner_kind='PROJECT_MEDIA' AND c.owner_id=d.project_id AND c.state='ACTIVE'),
                    ARRAY[]::uuid[]) AS linked
            FROM laslog.project_media_images m JOIN laslog.content_files c ON c.file_id=m.image_id
            WHERE (m.project_id,m.document_kind,m.document_id)=(d.project_id,d.document_kind,d.document_id)
        ) i
        ORDER BY d.project_id,d.document_kind,d.document_id
        </script>
        """)
    List<RestorationRow> restorationPage(@Param("after") Key after, @Param("limit") int limit);

    @Select(
            "SELECT description,derived_summary FROM laslog.project_presentations WHERE project_id=#{project}")
    Article article(@Param("project") UUID project);

    @Insert(
            """
        INSERT INTO laslog.project_presentations(project_id,description,derived_summary)
        VALUES(#{project},#{description,jdbcType=VARCHAR},#{summary,jdbcType=VARCHAR})
        ON CONFLICT(project_id) DO UPDATE SET description=EXCLUDED.description,derived_summary=EXCLUDED.derived_summary
        """)
    int saveArticle(
            @Param("project") UUID project,
            @Param("description") String description,
            @Param("summary") String summary);

    @Update(
            """
        UPDATE laslog.projects SET management_version=management_version+1,updated_at=#{at}
        WHERE project_id=#{project} AND management_version=#{revision} AND management_version<9223372036854775807
        AND lifecycle='ACTIVE' AND NOT deletion_executing
        AND (NOT suspension_imposed OR suspension_until<=#{at})
        """)
    int revise(
            @Param("project") UUID project,
            @Param("revision") long revision,
            @Param("at") Instant at);

    @Select(
            """
        SELECT image_id FROM laslog.project_media_images WHERE project_id=#{project}
        AND document_id=#{project} AND document_kind='COVER' AND unreferenced_at IS NULL
        """)
    UUID cover(@Param("project") UUID project);

    @Select(
            """
        SELECT COALESCE(sum(c.size),0)::bigint FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
        WHERE i.project_id=#{project} AND i.document_kind=#{kind} AND i.document_id=#{document}
        """)
    long bytes(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document);

    @Select(
            """
        SELECT COALESCE(sum(c.size),0)::bigint AS bytes,count(*)::integer AS images,
               COALESCE(max(c.size),0)::bigint AS max_image_bytes
        FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
        WHERE (i.project_id,i.document_kind,i.document_id)=(#{key.project},#{key.kind},#{key.document})
        """)
    Usage usage(@Param("key") ProjectMediaDocuments.Key key);

    @Select(
            """
        <script>SELECT i.image_id,c.store_id,c.size,c.sha256,i.media_type,i.animated,i.unreferenced_at
        FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
            AND c.owner_kind='PROJECT_MEDIA' AND c.owner_id=i.project_id AND c.state='ACTIVE'
        WHERE i.project_id=#{project} AND i.document_kind=#{kind} AND i.document_id=#{document}
        AND (i.unreferenced_at IS NULL
        <if test="!refs.isEmpty()">OR i.image_id IN <foreach collection="refs" item="ref" open="(" separator="," close=")">#{ref}</foreach></if>)
        ORDER BY i.image_id</script>
        """)
    List<ProjectMediaService.StoredImage> referenced(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document,
            @Param("refs") java.util.Set<UUID> refs);

    @Select(
            """
        SELECT i.image_id,c.store_id,c.size,c.sha256,i.media_type,i.animated,i.unreferenced_at
        FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
            AND c.owner_kind='PROJECT_MEDIA' AND c.owner_id=i.project_id AND c.state='ACTIVE'
        WHERE i.project_id=#{project} AND i.document_kind=#{kind} AND i.document_id=#{document}
          AND i.image_id=#{id} AND i.unreferenced_at IS NULL
          AND EXISTS(SELECT 1 FROM laslog.project_media_documents d WHERE d.state='BOUND'
            AND (d.project_id,d.document_kind,d.document_id)=(i.project_id,i.document_kind,i.document_id))
        """)
    ProjectMediaService.StoredImage visible(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document,
            @Param("id") UUID id);

    @Select(
            """
        SELECT i.image_id,c.store_id,c.size,c.sha256,i.media_type,i.animated,i.unreferenced_at
        FROM laslog.project_media_images i JOIN laslog.content_files c ON c.file_id=i.image_id
            AND c.owner_kind='PROJECT_MEDIA' AND c.owner_id=i.project_id AND c.state='ACTIVE'
        WHERE i.project_id=#{project} AND i.document_kind=#{kind} AND i.document_id=#{document}
        AND i.uploader_id=#{actor} AND i.upload_key=#{key}
        """)
    ProjectMediaService.StoredImage upload(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document,
            @Param("actor") UUID actor,
            @Param("key") UUID key);

    @Insert(
            """
        INSERT INTO laslog.content_files(file_id,owner_kind,owner_id,store_id,size,sha256,state,created_at)
        VALUES(#{image.id},'PROJECT_MEDIA',#{project},#{image.store},#{image.size},#{image.sha256},'ACTIVE',#{at})
        """)
    int inventory(
            @Param("project") UUID project,
            @Param("image") ProjectMediaStorage.Image image,
            @Param("at") Instant at);

    @Insert(
            """
        INSERT INTO laslog.project_media_images(image_id,project_id,document_kind,document_id,uploader_id,upload_key,media_type,width,height,animated,unreferenced_at)
        VALUES(#{image.id},#{project},#{kind},#{document},#{actor},#{key},#{image.media},#{image.width},#{image.height},#{image.animated},#{at})
        """)
    int insert(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document,
            @Param("image") ProjectMediaStorage.Image image,
            @Param("actor") UUID actor,
            @Param("key") UUID key,
            @Param("at") Instant at);

    @Update(
            """
        UPDATE laslog.project_media_images SET unreferenced_at=#{at,jdbcType=TIMESTAMP_WITH_TIMEZONE}
        WHERE project_id=#{project} AND document_kind=#{kind} AND document_id=#{document} AND image_id=#{image}
        """)
    int reference(
            @Param("project") UUID project,
            @Param("kind") String kind,
            @Param("document") UUID document,
            @Param("image") UUID image,
            @Param("at") Instant at);

    @Select(
            """
        SELECT project_id,image_id FROM laslog.project_media_images
        WHERE unreferenced_at<=#{cutoff} ORDER BY unreferenced_at,image_id LIMIT #{limit}
        """)
    List<Due> due(@Param("cutoff") Instant cutoff, @Param("limit") int limit);

    @Select(
            value =
                    """
        SELECT CASE WHEN EXISTS (SELECT 1 FROM laslog.project_media_images
            WHERE project_id=#{project} AND image_id=#{image} AND unreferenced_at<=#{cutoff})
            THEN laslog.retire_project_media_image(#{image},#{at}) ELSE false END
        """,
            affectData = true)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    boolean retire(
            @Param("project") UUID project,
            @Param("image") UUID image,
            @Param("cutoff") Instant cutoff,
            @Param("at") Instant at);
}
