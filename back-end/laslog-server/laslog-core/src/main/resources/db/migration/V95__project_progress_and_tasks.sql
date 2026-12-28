CREATE TABLE laslog.project_progress (
    project_id uuid PRIMARY KEY REFERENCES laslog.projects(project_id) ON DELETE CASCADE,
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    manual boolean NOT NULL DEFAULT false,
    manual_percent integer CHECK (manual_percent BETWEEN 0 AND 100),
    last_activity timestamptz,
    CHECK (NOT manual OR manual_percent IS NOT NULL)
);

CREATE TABLE laslog.project_progress_stages (
    project_id uuid NOT NULL REFERENCES laslog.project_progress(project_id) ON DELETE CASCADE,
    stage_id uuid NOT NULL,
    title text NOT NULL CHECK (char_length(title) BETWEEN 1 AND 120),
    description text CHECK (char_length(description) <= 16000),
    position integer NOT NULL CHECK (position BETWEEN 0 AND 99),
    primary_stage boolean NOT NULL DEFAULT false,
    completed_at timestamptz,
    PRIMARY KEY (project_id, stage_id),
    UNIQUE (project_id, position) DEFERRABLE INITIALLY DEFERRED
);
CREATE UNIQUE INDEX project_progress_primary_stage
    ON laslog.project_progress_stages(project_id) WHERE primary_stage;

CREATE TABLE laslog.project_tasks (
    project_id uuid NOT NULL REFERENCES laslog.project_progress(project_id) ON DELETE CASCADE,
    task_id uuid NOT NULL,
    stage_id uuid,
    creator_id uuid NOT NULL,
    title text NOT NULL CHECK (char_length(title) BETWEEN 1 AND 120),
    description text CHECK (char_length(description) <= 16000),
    priority integer NOT NULL CHECK (priority BETWEEN 0 AND 2),
    state varchar(12) NOT NULL CHECK (state IN ('TODO', 'IN_PROGRESS', 'BLOCKED', 'COMPLETED')),
    deadline timestamptz,
    participant_cap integer CHECK (participant_cap BETWEEN 1 AND 100),
    completed_at timestamptz,
    completed_by uuid,
    completion_note text CHECK (char_length(completion_note) <= 16000),
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL,
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    PRIMARY KEY (project_id, task_id),
    FOREIGN KEY (project_id, stage_id) REFERENCES laslog.project_progress_stages(project_id, stage_id)
        DEFERRABLE INITIALLY DEFERRED,
    CHECK ((state = 'COMPLETED') = (completed_at IS NOT NULL AND completed_by IS NOT NULL)),
    CHECK (state = 'COMPLETED' OR (completed_at IS NULL AND completed_by IS NULL AND completion_note IS NULL))
);
CREATE INDEX project_task_stage_counts ON laslog.project_tasks(project_id, stage_id, state);
CREATE INDEX project_task_default_order ON laslog.project_tasks(project_id, priority, deadline, created_at DESC, task_id);

ALTER TABLE laslog.project_memberships ADD CONSTRAINT project_membership_scope_key UNIQUE (project_id, membership_id);
CREATE TABLE laslog.project_task_assignments (
    project_id uuid NOT NULL,
    task_id uuid NOT NULL,
    membership_id uuid NOT NULL,
    PRIMARY KEY (project_id, task_id, membership_id),
    FOREIGN KEY (project_id, task_id) REFERENCES laslog.project_tasks(project_id, task_id) ON DELETE CASCADE,
    FOREIGN KEY (project_id, membership_id) REFERENCES laslog.project_memberships(project_id, membership_id) ON DELETE CASCADE
);
CREATE INDEX project_task_assignment_membership ON laslog.project_task_assignments(project_id, membership_id, task_id);

CREATE TABLE laslog.project_task_checklist (
    project_id uuid NOT NULL,
    task_id uuid NOT NULL,
    item_id uuid NOT NULL,
    label text NOT NULL CHECK (char_length(label) BETWEEN 1 AND 250),
    position integer NOT NULL CHECK (position BETWEEN 0 AND 99),
    checked boolean NOT NULL DEFAULT false,
    PRIMARY KEY (project_id, task_id, item_id),
    UNIQUE (project_id, task_id, position) DEFERRABLE INITIALLY DEFERRED,
    FOREIGN KEY (project_id, task_id) REFERENCES laslog.project_tasks(project_id, task_id) ON DELETE CASCADE
);

CREATE TABLE laslog.project_task_dependencies (
    project_id uuid NOT NULL,
    task_id uuid NOT NULL,
    prerequisite_id uuid NOT NULL,
    PRIMARY KEY (project_id, task_id, prerequisite_id),
    FOREIGN KEY (project_id, task_id) REFERENCES laslog.project_tasks(project_id, task_id) ON DELETE CASCADE,
    FOREIGN KEY (project_id, prerequisite_id) REFERENCES laslog.project_tasks(project_id, task_id) ON DELETE CASCADE,
    CHECK (task_id <> prerequisite_id)
);
CREATE INDEX project_task_dependency_reverse ON laslog.project_task_dependencies(project_id, prerequisite_id, task_id);

-- Only a delete's exact replay needs this fact once the resource has gone. It is erased with the receipt.
ALTER TABLE laslog.project_operations
    ADD COLUMN task_delete_by_creator boolean,
    ADD COLUMN task_notification_recorded boolean;

CREATE FUNCTION laslog.seed_project_progress(project uuid, kind text) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    IF kind IS NULL THEN RETURN; END IF;
    INSERT INTO laslog.project_progress(project_id) VALUES (project);
    IF kind = 'ENGINEERING' THEN
        INSERT INTO laslog.project_progress_stages(project_id, stage_id, title, position, primary_stage)
        SELECT project, uuidv7(), title, position, position = 0
        FROM (VALUES ('立项', 0), ('设计', 1), ('备料', 2), ('实装', 3), ('验收', 4), ('完成', 5)) AS seed(title, position);
    END IF;
END;
$$;

SELECT laslog.seed_project_progress(project_id, project_type) FROM laslog.projects WHERE project_type IS NOT NULL;

CREATE FUNCTION laslog.seed_classified_project_progress() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'INSERT' OR OLD.project_type IS NULL THEN
        PERFORM laslog.seed_project_progress(NEW.project_id, NEW.project_type);
    END IF;
    RETURN NULL;
END;
$$;
CREATE TRIGGER seed_classified_project_progress AFTER INSERT OR UPDATE OF project_type ON laslog.projects
    FOR EACH ROW WHEN (NEW.project_type IS NOT NULL) EXECUTE FUNCTION laslog.seed_classified_project_progress();

-- Current relationship loss applies to every exit, expulsion, demotion and permanent account ending.
-- Existing callers hold the same project lock as task commands before ending a relationship.
CREATE FUNCTION laslog.cut_project_task_assignments() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    WITH cut AS (
        DELETE FROM laslog.project_task_assignments a USING laslog.project_tasks t
        WHERE a.project_id = NEW.project_id AND a.membership_id = NEW.membership_id
          AND t.project_id = a.project_id AND t.task_id = a.task_id AND t.state <> 'COMPLETED'
        RETURNING a.task_id
    )
    UPDATE laslog.project_tasks t SET revision = revision + 1
    FROM cut WHERE t.project_id = NEW.project_id AND t.task_id = cut.task_id;
    RETURN NULL;
END;
$$;
CREATE TRIGGER cut_project_task_assignments AFTER UPDATE OF ended_at ON laslog.project_memberships
    FOR EACH ROW WHEN (OLD.ended_at IS NULL AND NEW.ended_at IS NOT NULL) EXECUTE FUNCTION laslog.cut_project_task_assignments();

-- Extend the verified-root manifest in descendant order, retaining the existing content owners.
DO $$
DECLARE
    definition text;
    manifest_start CONSTANT text := 'manifest text[]:=ARRAY[''works'',';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO definition;
    IF strpos(definition, manifest_start) = 0 THEN
        RAISE EXCEPTION 'Expected verified project purge manifest';
    END IF;
    EXECUTE replace(definition, manifest_start,
        'manifest text[]:=ARRAY[''works'',''project_task_assignments'',''project_task_checklist'',''project_task_dependencies'',''project_tasks'',''project_progress_stages'',''project_progress'',');
END;
$$;
