-- No backfill: historical bodies are not retroactively reinterpreted as relationships.
-- Source owner deletion/retention removes its projection without another purge entry point.
CREATE TABLE laslog.reference_documents (
    document_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    source_field text NOT NULL,
    source_id uuid NOT NULL,
    work_id uuid REFERENCES laslog.works(work_id) ON DELETE CASCADE,
    announcement_revision uuid,
    poll_id uuid REFERENCES laslog.polls(poll_id) ON DELETE CASCADE,
    source_project uuid REFERENCES laslog.projects(project_id) ON DELETE CASCADE,
    task_id uuid,
    stage_id uuid,
    CONSTRAINT reference_owner_shape CHECK (
        (source_field = 'WORK_BODY' AND work_id IS NOT NULL AND work_id = source_id
            AND announcement_revision IS NULL AND poll_id IS NULL
            AND source_project IS NULL AND task_id IS NULL AND stage_id IS NULL)
        OR (source_field = 'ANNOUNCEMENT_BODY' AND announcement_revision IS NOT NULL
            AND work_id IS NULL AND poll_id IS NULL
            AND source_project IS NULL AND task_id IS NULL AND stage_id IS NULL)
        OR (source_field = 'POLL_DESCRIPTION' AND poll_id IS NOT NULL AND poll_id = source_id
            AND work_id IS NULL AND announcement_revision IS NULL
            AND source_project IS NULL AND task_id IS NULL AND stage_id IS NULL)
        OR (source_field = 'PROJECT_DESCRIPTION' AND source_project IS NOT NULL AND source_project = source_id
            AND work_id IS NULL AND announcement_revision IS NULL AND poll_id IS NULL
            AND task_id IS NULL AND stage_id IS NULL)
        OR (source_field IN ('TASK_DESCRIPTION','TASK_COMPLETION') AND source_project IS NOT NULL
            AND task_id IS NOT NULL AND task_id = source_id
            AND work_id IS NULL AND announcement_revision IS NULL AND poll_id IS NULL AND stage_id IS NULL)
        OR (source_field IN ('STAGE_DESCRIPTION','MILESTONE_DESCRIPTION') AND source_project IS NOT NULL
            AND stage_id IS NOT NULL AND stage_id = source_id
            AND work_id IS NULL AND announcement_revision IS NULL AND poll_id IS NULL AND task_id IS NULL)
    ),
    FOREIGN KEY (source_id, announcement_revision)
        REFERENCES laslog.announcement_revisions(announcement_id, revision_id) ON DELETE CASCADE,
    FOREIGN KEY (source_project, task_id) REFERENCES laslog.project_tasks(project_id, task_id) ON DELETE CASCADE,
    FOREIGN KEY (source_project, stage_id) REFERENCES laslog.project_progress_stages(project_id, stage_id) ON DELETE CASCADE,
    UNIQUE NULLS NOT DISTINCT (source_field, source_id, announcement_revision, source_project)
);

CREATE UNIQUE INDEX reference_documents_work ON laslog.reference_documents (work_id) WHERE work_id IS NOT NULL;
CREATE UNIQUE INDEX reference_documents_announcement ON laslog.reference_documents (announcement_revision) WHERE announcement_revision IS NOT NULL;
CREATE UNIQUE INDEX reference_documents_poll ON laslog.reference_documents (poll_id) WHERE poll_id IS NOT NULL;
CREATE INDEX reference_documents_project ON laslog.reference_documents (source_project) WHERE source_project IS NOT NULL;
CREATE INDEX reference_task_target_lookup ON laslog.project_tasks (task_id);
CREATE INDEX reference_stage_target_lookup ON laslog.project_progress_stages (stage_id);

CREATE TABLE laslog.resource_references (
    document_id bigint NOT NULL REFERENCES laslog.reference_documents(document_id) ON DELETE CASCADE,
    target_kind text NOT NULL CHECK (target_kind IN (
        'USER', 'PROJECT', 'WORK', 'SERVER', 'ANNOUNCEMENT', 'POLL', 'TASK', 'STAGE', 'MILESTONE'
    )),
    target_id uuid NOT NULL,
    frozen_title text CHECK (char_length(frozen_title) BETWEEN 1 AND 500),
    PRIMARY KEY (document_id, target_kind, target_id)
);
CREATE INDEX resource_references_reverse
    ON laslog.resource_references (target_kind, target_id, document_id);

-- One logical publication history across source revisions, with no names or bodies.
CREATE TABLE laslog.reference_mention_state (
    source_field text NOT NULL,
    source_id uuid NOT NULL,
    -- Record inclusion without testing whether an authored opaque identifier exists.
    recipient uuid NOT NULL,
    included boolean NOT NULL,
    notified boolean NOT NULL,
    work_id uuid REFERENCES laslog.works(work_id) ON DELETE CASCADE,
    announcement_id uuid REFERENCES laslog.announcements(announcement_id) ON DELETE CASCADE,
    poll_id uuid REFERENCES laslog.polls(poll_id) ON DELETE CASCADE,
    PRIMARY KEY (source_field, source_id, recipient),
    CHECK (included OR notified),
    CHECK (
        (source_field='WORK_BODY' AND work_id IS NOT NULL AND work_id=source_id AND announcement_id IS NULL AND poll_id IS NULL)
        OR (source_field='ANNOUNCEMENT_BODY' AND announcement_id IS NOT NULL AND announcement_id=source_id AND work_id IS NULL AND poll_id IS NULL)
        OR (source_field='POLL_DESCRIPTION' AND poll_id IS NOT NULL AND poll_id=source_id AND work_id IS NULL AND announcement_id IS NULL)
    )
);

CREATE INDEX reference_mention_recipient ON laslog.reference_mention_state (recipient);

-- Both tables follow their exact source owners through foreign-key cascades.
-- Keep the registries closed to every other work_id/poll_id relation.
DO $migration$
DECLARE
    work_definition text;
    poll_definition text;
    work_boundary constant text := $needle$'work_tag_links']) THEN RAISE EXCEPTION 'Unregistered work deletion owner:$needle$;
    poll_boundary constant text := $needle$'poll_deidentified_audit_choices']) THEN RAISE EXCEPTION 'Unregistered poll deletion owner:$needle$;
    added_tail constant text := $tail$, 'reference_documents', 'reference_mention_state'])$tail$;
BEGIN
    SELECT pg_get_functiondef('laslog.purge_work_contents(uuid)'::regprocedure) INTO STRICT work_definition;
    SELECT pg_get_functiondef('laslog.purge_poll_contents(uuid)'::regprocedure) INTO STRICT poll_definition;
    IF strpos(work_definition, work_boundary) = 0 OR strpos(poll_definition, poll_boundary) = 0 THEN
        RAISE EXCEPTION 'Reference source purge owner inventories not found';
    END IF;
    EXECUTE replace(work_definition, work_boundary,
        replace(work_boundary, '])', added_tail));
    EXECUTE replace(poll_definition, poll_boundary,
        replace(poll_boundary, '])', added_tail));
END;
$migration$;

-- Existing owner erasure removes duplicated publication labels; source text is not rewritten.
CREATE FUNCTION laslog.erase_resource_reference_target() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    DELETE FROM laslog.resource_references
    WHERE target_kind=TG_ARGV[0] AND target_id=(to_jsonb(OLD)->>TG_ARGV[1])::uuid;
    RETURN OLD;
END;
$$;

CREATE TRIGGER reference_purge_work AFTER DELETE ON laslog.works
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('WORK','work_id');
CREATE TRIGGER reference_purge_announcement AFTER DELETE ON laslog.announcements
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('ANNOUNCEMENT','announcement_id');
CREATE TRIGGER reference_purge_poll AFTER DELETE ON laslog.polls
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('POLL','poll_id');
CREATE TRIGGER reference_purge_project AFTER DELETE ON laslog.projects
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('PROJECT','project_id');
CREATE TRIGGER reference_purge_server AFTER DELETE ON laslog.managed_servers
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('SERVER','server_id');
CREATE TRIGGER reference_purge_task AFTER DELETE ON laslog.project_tasks
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('TASK','task_id');
CREATE TRIGGER reference_purge_stage AFTER DELETE ON laslog.project_progress_stages
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('STAGE','stage_id');
CREATE TRIGGER reference_purge_milestone AFTER DELETE ON laslog.project_progress_stages
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('MILESTONE','stage_id');
CREATE TRIGGER reference_purge_user AFTER DELETE ON laslog.platform_profiles
    FOR EACH ROW EXECUTE FUNCTION laslog.erase_resource_reference_target('USER','principal_id');

CREATE FUNCTION laslog.erase_terminal_reference_recipient() RETURNS trigger
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
BEGIN
    DELETE FROM laslog.resource_references WHERE target_kind='USER' AND target_id=NEW.principal_id;
    DELETE FROM laslog.reference_mention_state WHERE recipient=NEW.principal_id;
    RETURN NULL;
END;
$$;

CREATE TRIGGER reference_purge_terminal_user AFTER UPDATE OF terminal ON laslog.platform_principals
    FOR EACH ROW WHEN (NEW.terminal AND NOT OLD.terminal) EXECUTE FUNCTION laslog.erase_terminal_reference_recipient();
