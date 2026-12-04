-- A wall-clock correction cannot stop an owned terminal transition. Keep the observed
-- timestamps, required state and actor/evidence checks, and actual expiry cutoffs.
DO $$
DECLARE
    target record;
    old_name name;
BEGIN
    FOR target IN SELECT * FROM (VALUES
        ('laslog.whitelist_applications'::regclass, 'ended_at >= submitted_at'),
        ('laslog.whitelist_entitlements'::regclass, 'ended_at >= created_at'),
        ('laslog.server_bans'::regclass, 'ended_at >= created_at'),
        ('laslog.server_ban_appeals'::regclass, 'ended_at >= submitted_at')
    ) AS constraints(relation, comparison) LOOP
        SELECT conname INTO STRICT old_name FROM pg_constraint
        WHERE conrelid=target.relation AND contype='c'
          AND strpos(pg_get_constraintdef(oid),target.comparison)>0;
        EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I',target.relation,old_name);
    END LOOP;
END $$;

ALTER TABLE laslog.server_bans ADD CONSTRAINT server_ban_ending_shape CHECK(
    (state='ACTIVE' AND ended_at IS NULL AND ending_actor_id IS NULL AND ending_reason IS NULL)
    OR (state='EXPIRED' AND expires_at IS NOT NULL AND ended_at>=expires_at AND ending_actor_id IS NULL AND ending_reason IS NULL)
    OR (state IN ('LIFTED','APPEAL_ACCEPTED') AND ending_actor_id IS NOT NULL
        AND ending_actor_id<>principal_id AND ending_reason IS NOT NULL AND length(btrim(ending_reason))>0));
ALTER TABLE laslog.server_ban_appeals ADD CONSTRAINT server_ban_appeal_ending_shape CHECK(
    (state='SUBMITTED' AND ended_at IS NULL AND reviewer_id IS NULL AND note IS NULL)
    OR (state IN ('WITHDRAWN','MOOT') AND reviewer_id IS NULL AND note IS NULL)
    OR (state='ACCEPTED' AND reviewer_id IS NOT NULL AND reviewer_id<>principal_id)
    OR (state='REJECTED' AND reviewer_id IS NOT NULL AND reviewer_id<>principal_id
        AND note IS NOT NULL AND length(btrim(note))>0));

CREATE OR REPLACE FUNCTION laslog.guard_project_assignment_overlap() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    overlaps_existing boolean;
    upper_bound timestamptz := LEAST(NEW.expires_at,NEW.ended_at);
    -- An assignment already ended before its recorded start has an empty UTC interval.
    -- This projection never changes the actual audit timestamp or the live expiry.
    effective_new tstzrange := tstzrange(LEAST(NEW.created_at,upper_bound),upper_bound,'[)');
BEGIN
    PERFORM project_id FROM laslog.projects WHERE project_id=NEW.project_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Project assignment requires existing project'; END IF;
    IF TG_TABLE_NAME='project_administrator_assignments' THEN
        SELECT EXISTS(SELECT 1 FROM laslog.project_administrator_assignments a
            WHERE a.project_id=NEW.project_id AND a.principal_id=NEW.principal_id
              AND a.assignment_id<>NEW.assignment_id
              AND tstzrange(LEAST(a.created_at,a.expires_at,a.ended_at),LEAST(a.expires_at,a.ended_at),'[)')
                  && effective_new) INTO overlaps_existing;
    ELSIF TG_TABLE_NAME='project_role_assignments' THEN
        SELECT EXISTS(SELECT 1 FROM laslog.project_role_assignments a
            WHERE a.project_id=NEW.project_id AND a.principal_id=NEW.principal_id AND a.role_id=NEW.role_id
              AND a.assignment_id<>NEW.assignment_id
              AND tstzrange(LEAST(a.created_at,a.expires_at,a.ended_at),LEAST(a.expires_at,a.ended_at),'[)')
                  && effective_new) INTO overlaps_existing;
    ELSE
        RAISE EXCEPTION 'Unsupported project assignment owner';
    END IF;
    IF overlaps_existing THEN RAISE EXCEPTION 'Overlapping project assignment' USING ERRCODE='23505'; END IF;
    RETURN NEW;
END $$;
