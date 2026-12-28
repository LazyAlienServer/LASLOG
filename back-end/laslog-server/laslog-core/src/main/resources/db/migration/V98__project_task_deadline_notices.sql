CREATE TABLE laslog.project_task_deadline_notices (
    project_id uuid NOT NULL,
    task_id uuid NOT NULL,
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id) ON DELETE CASCADE,
    deadline timestamptz NOT NULL,
    phase smallint NOT NULL CHECK (phase IN (0,1,3)),
    event_id uuid NOT NULL UNIQUE,
    PRIMARY KEY (project_id,task_id,principal_id,deadline,phase),
    FOREIGN KEY (project_id,task_id) REFERENCES laslog.project_tasks(project_id,task_id) ON DELETE CASCADE
);
CREATE INDEX project_task_open_deadline ON laslog.project_tasks(deadline,project_id,task_id)
    WHERE deadline IS NOT NULL AND state <> 'COMPLETED';

-- Register the descendant even though ordinary task deletion also cascades to it.
DO $$
DECLARE
    definition text;
    anchor CONSTANT text := '''project_task_assignments'',';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO definition;
    IF strpos(definition, anchor) = 0 THEN
        RAISE EXCEPTION 'Expected verified V95 project purge manifest';
    END IF;
    EXECUTE replace(definition, anchor, '''project_task_deadline_notices'',' || anchor);
END;
$$;
