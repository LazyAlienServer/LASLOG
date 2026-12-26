CREATE TABLE laslog.project_completion_occurrences (
    completion_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id) ON DELETE CASCADE,
    completion_audit_id uuid NOT NULL UNIQUE,
    completed_at timestamptz NOT NULL,
    reopened_at timestamptz,
    summary_markdown text CHECK (char_length(summary_markdown) BETWEEN 1 AND 16000),
    UNIQUE (project_id, completion_id),
    CHECK (reopened_at IS NULL OR reopened_at >= completed_at)
);
CREATE UNIQUE INDEX project_completion_current
    ON laslog.project_completion_occurrences(project_id) WHERE reopened_at IS NULL;
CREATE INDEX project_completion_history
    ON laslog.project_completion_occurrences(project_id, completed_at DESC, completion_id DESC);

ALTER TABLE laslog.project_activity_events
    ADD COLUMN completion_id uuid,
    ADD CONSTRAINT project_activity_completion_only CHECK (completion_id IS NULL OR kind = 'PROJECT_COMPLETED'),
    ADD CONSTRAINT project_activity_completion_owner FOREIGN KEY (project_id, completion_id)
        REFERENCES laslog.project_completion_occurrences(project_id, completion_id)
        ON DELETE SET NULL (completion_id);
CREATE UNIQUE INDEX project_activity_completion_occurrence
    ON laslog.project_activity_events (completion_id) WHERE completion_id IS NOT NULL;

ALTER TABLE laslog.project_media_documents
    DROP CONSTRAINT project_media_document_kind,
    ADD CONSTRAINT project_media_document_kind CHECK (document_kind IN
        ('DESCRIPTION','COVER','TASK','TASK_COMPLETION','STAGE','MILESTONE','PROJECT_POST','PROJECT_COMPLETION')),
    ADD COLUMN completion_first_upload_key uuid CHECK
        (completion_first_upload_key IS NULL OR document_kind='PROJECT_COMPLETION'),
    ADD COLUMN bound_completion uuid GENERATED ALWAYS AS
        (CASE WHEN state='BOUND' AND document_kind='PROJECT_COMPLETION' THEN document_id END) STORED,
    ADD CONSTRAINT project_media_completion_owner FOREIGN KEY (project_id,bound_completion)
        REFERENCES laslog.project_completion_occurrences(project_id,completion_id);
CREATE INDEX project_media_bound_completion ON laslog.project_media_documents(project_id,bound_completion)
    WHERE bound_completion IS NOT NULL;
CREATE UNIQUE INDEX project_completion_first_upload ON laslog.project_media_documents
    (project_id,attempt_principal,completion_first_upload_key)
    WHERE document_kind='PROJECT_COMPLETION' AND state='STAGING' AND completion_first_upload_key IS NOT NULL;

ALTER TABLE laslog.reference_documents
    ADD COLUMN completion_id uuid,
    ADD CONSTRAINT reference_completion_owner FOREIGN KEY (source_project,completion_id)
        REFERENCES laslog.project_completion_occurrences(project_id,completion_id) ON DELETE CASCADE;
CREATE UNIQUE INDEX reference_documents_project_completion ON laslog.reference_documents(completion_id)
    WHERE completion_id IS NOT NULL;

DO $$
DECLARE
    owners text;
    definition text;
    media_owner CONSTANT text := '''project_media_documents'',';
BEGIN
    SELECT pg_get_expr(conbin,conrelid) INTO STRICT owners
        FROM pg_constraint WHERE conrelid='laslog.reference_documents'::regclass AND conname='reference_owner_shape';
    ALTER TABLE laslog.reference_documents DROP CONSTRAINT reference_owner_shape;
    EXECUTE 'ALTER TABLE laslog.reference_documents ADD CONSTRAINT reference_owner_shape CHECK ('
        || '(completion_id IS NULL AND (' || owners || ')) OR '
        || '(source_field=''PROJECT_COMPLETION'' AND completion_id IS NOT NULL AND completion_id=source_id '
        || 'AND work_id IS NULL AND announcement_revision IS NULL AND poll_id IS NULL AND source_project IS NOT NULL '
        || 'AND task_id IS NULL AND stage_id IS NULL))';

    SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO STRICT definition;
    IF length(definition)-length(replace(definition,media_owner,''))<>length(media_owner) THEN
        RAISE EXCEPTION 'Expected exactly one registered project media document purge owner';
    END IF;
    EXECUTE replace(definition,media_owner,media_owner||'''project_completion_occurrences'',');
END; $$;
