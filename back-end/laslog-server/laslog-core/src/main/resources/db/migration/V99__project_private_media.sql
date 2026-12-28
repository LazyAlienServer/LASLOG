-- Project-owned documents use the existing physical object inventory and durable deletion queue.
ALTER TABLE laslog.content_files DROP CONSTRAINT content_files_owner_kind_check;
ALTER TABLE laslog.content_files ADD CONSTRAINT content_files_owner_kind_check
    CHECK (owner_kind IN ('WORK', 'ANNOUNCEMENT', 'POLL', 'PROJECT_MEDIA'));

-- Composite project ownership for the already-installed V97 post source.
ALTER TABLE laslog.project_posts ADD CONSTRAINT project_posts_project_post UNIQUE (project_id, post_id);

CREATE TABLE laslog.project_media_documents (
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    document_kind text NOT NULL CONSTRAINT project_media_document_kind CHECK
        (document_kind IN ('DESCRIPTION', 'COVER', 'TASK', 'TASK_COMPLETION', 'STAGE', 'MILESTONE', 'PROJECT_POST')),
    document_id uuid NOT NULL,
    state text NOT NULL CHECK (state IN ('STAGING', 'BOUND', 'RELEASED')),
    attempt_principal uuid REFERENCES laslog.platform_principals(principal_id),
    attempt_target uuid,
    attempt_base text CHECK (char_length(attempt_base) BETWEEN 1 AND 240),
    attempt_until timestamptz,
    bound_task uuid GENERATED ALWAYS AS
        (CASE WHEN state='BOUND' AND document_kind IN ('TASK','TASK_COMPLETION') THEN document_id END) STORED,
    bound_stage uuid GENERATED ALWAYS AS
        (CASE WHEN state='BOUND' AND document_kind IN ('STAGE','MILESTONE') THEN document_id END) STORED,
    bound_post uuid GENERATED ALWAYS AS
        (CASE WHEN state='BOUND' AND document_kind='PROJECT_POST' THEN document_id END) STORED,
    PRIMARY KEY (project_id, document_kind, document_id),
    FOREIGN KEY (project_id, bound_task) REFERENCES laslog.project_tasks(project_id, task_id),
    FOREIGN KEY (project_id, bound_stage) REFERENCES laslog.project_progress_stages(project_id, stage_id),
    FOREIGN KEY (project_id, bound_post) REFERENCES laslog.project_posts(project_id, post_id),
    CHECK (document_kind NOT IN ('DESCRIPTION','COVER') OR document_id=project_id),
    CHECK ((state='STAGING' AND attempt_principal IS NOT NULL AND attempt_target IS NOT NULL
            AND attempt_base IS NOT NULL AND attempt_until IS NOT NULL)
        OR (state<>'STAGING' AND attempt_principal IS NULL AND attempt_target IS NULL
            AND attempt_base IS NULL AND attempt_until IS NULL))
);
CREATE INDEX project_media_attempt_expiry ON laslog.project_media_documents(attempt_until)
    WHERE state='STAGING';
CREATE INDEX project_media_bound_task ON laslog.project_media_documents(project_id,bound_task) WHERE bound_task IS NOT NULL;
CREATE INDEX project_media_bound_stage ON laslog.project_media_documents(project_id,bound_stage) WHERE bound_stage IS NOT NULL;
CREATE INDEX project_media_bound_post ON laslog.project_media_documents(project_id,bound_post) WHERE bound_post IS NOT NULL;

CREATE TABLE laslog.project_media_images (
    image_id uuid PRIMARY KEY REFERENCES laslog.content_files(file_id),
    project_id uuid NOT NULL,
    document_kind text NOT NULL,
    document_id uuid NOT NULL,
    uploader_id uuid REFERENCES laslog.platform_principals(principal_id) ON DELETE SET NULL,
    upload_key uuid NOT NULL,
    media_type text NOT NULL CHECK (media_type IN ('image/jpeg', 'image/png', 'image/webp', 'image/gif')),
    width integer NOT NULL CHECK (width > 0),
    height integer NOT NULL CHECK (height > 0),
    animated boolean NOT NULL,
    unreferenced_at timestamptz,
    FOREIGN KEY (project_id, document_kind, document_id)
        REFERENCES laslog.project_media_documents(project_id, document_kind, document_id),
    UNIQUE (project_id, document_kind, document_id, uploader_id, upload_key)
);
CREATE INDEX project_media_scope ON laslog.project_media_images(project_id,document_kind,document_id);
CREATE INDEX project_media_expiry ON laslog.project_media_images(unreferenced_at, image_id)
    WHERE unreferenced_at IS NOT NULL;
CREATE UNIQUE INDEX project_media_one_cover ON laslog.project_media_images(project_id)
    WHERE document_kind = 'COVER' AND unreferenced_at IS NULL;
CREATE INDEX project_media_uploader ON laslog.project_media_images(uploader_id)
    WHERE uploader_id IS NOT NULL;

CREATE FUNCTION laslog.erase_deleted_project_media_uploader()
RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE principal uuid;
BEGIN
    SELECT principal_id INTO principal FROM laslog.platform_principals WHERE issuer=NEW.issuer AND subject=NEW.subject;
    UPDATE laslog.project_media_documents SET state='RELEASED',attempt_principal=NULL,attempt_target=NULL,
        attempt_base=NULL,attempt_until=NULL WHERE attempt_principal=principal;
    UPDATE laslog.project_media_images SET uploader_id=NULL WHERE uploader_id=principal;
    RETURN NEW;
END; $$;
CREATE TRIGGER project_media_deleted_uploader AFTER INSERT ON laslog.project_trusted_deleted_subjects
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_deleted_project_media_uploader();

CREATE TABLE laslog.project_presentations (
    project_id uuid PRIMARY KEY REFERENCES laslog.projects(project_id),
    description text CHECK (char_length(description) BETWEEN 1 AND 16000),
    derived_summary text CHECK (char_length(derived_summary) BETWEEN 1 AND 240),
    CHECK (description IS NOT NULL OR derived_summary IS NULL)
);

CREATE FUNCTION laslog.retire_project_media_image(image uuid, at_time timestamptz)
RETURNS boolean LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE owning_project uuid;
BEGIN
    SELECT project_id INTO owning_project FROM laslog.project_media_images WHERE image_id=image FOR UPDATE;
    IF NOT FOUND THEN RETURN false; END IF;
    INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at)
        SELECT store_id,file_id,size,sha256,at_time,at_time FROM laslog.content_files
        WHERE file_id=image AND owner_kind='PROJECT_MEDIA' AND owner_id=owning_project;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing exact project media inventory'; END IF;
    DELETE FROM laslog.project_media_images WHERE image_id=image;
    DELETE FROM laslog.content_files WHERE file_id=image AND owner_kind='PROJECT_MEDIA' AND owner_id=owning_project;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing project media inventory'; END IF;
    RETURN true;
END; $$;

CREATE FUNCTION laslog.purge_project_media(root uuid) RETURNS integer
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE image uuid; total integer := 0;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=root AND scope_version=1)
        OR NOT EXISTS (SELECT 1 FROM laslog.project_purge_context WHERE transaction_id=txid_current() AND project_id=root) THEN
        RAISE EXCEPTION 'Verified project purge context required';
    END IF;
    FOR image IN SELECT image_id FROM laslog.project_media_images WHERE project_id=root ORDER BY image_id LOOP
        IF NOT laslog.retire_project_media_image(image, clock_timestamp()) THEN RAISE EXCEPTION 'Incomplete project media purge'; END IF;
        total := total + 1;
    END LOOP;
    IF EXISTS(SELECT 1 FROM laslog.content_files WHERE owner_kind='PROJECT_MEDIA' AND owner_id=root) THEN
        RAISE EXCEPTION 'Incomplete project media catalog purge';
    END IF;
    RETURN total;
END; $$;
REVOKE ALL ON FUNCTION laslog.purge_project_media(uuid) FROM PUBLIC;

-- Registered media documents must leave before task/progress or later post/occurrence owner rows.
DO $$
DECLARE definition text;
    prefix CONSTANT text := 'manifest text[]:=ARRAY[''works'',';
    v98_owners CONSTANT text := '''project_posts'',''project_activity_events'',''project_task_deadline_notices'',''project_task_assignments'',';
    existing_cleanup CONSTANT text := 'total:=laslog.purge_project_works(root)+laslog.purge_parent_announcements(''PROJECT'',root)+laslog.purge_parent_polls(''PROJECT'',root);';
    cleanup_at integer;
    manifest_loop integer;
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO STRICT definition;
    IF (length(definition)-length(replace(definition,prefix||v98_owners,'')))<>length(prefix||v98_owners) THEN
        RAISE EXCEPTION 'Expected exactly one verified V98 project purge manifest containing V97 and V98 owners';
    END IF;
    cleanup_at := strpos(definition, existing_cleanup);
    manifest_loop := strpos(definition, 'FOREACH table_name IN ARRAY manifest LOOP');
    IF cleanup_at=0 OR manifest_loop<=cleanup_at
        OR (length(definition)-length(replace(definition,existing_cleanup,'')))<>length(existing_cleanup) THEN
        RAISE EXCEPTION 'Expected existing content cleanup exactly once before the V98 project purge manifest loop';
    END IF;
    definition := replace(definition,prefix||v98_owners,
        prefix||'''project_media_images'',''project_media_documents'',''project_presentations'','||v98_owners);
    EXECUTE replace(definition,existing_cleanup,
        left(existing_cleanup,-1)||'+laslog.purge_project_media(root);');
END; $$;
