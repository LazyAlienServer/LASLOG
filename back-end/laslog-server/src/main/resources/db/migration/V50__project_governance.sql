CREATE TABLE laslog.projects(
    project_id uuid PRIMARY KEY,
    name varchar(64) NOT NULL CHECK(char_length(name) BETWEEN 1 AND 64),
    summary varchar(500) CHECK(summary IS NULL OR char_length(summary)<=500),
    lifecycle varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK(lifecycle IN('ACTIVE','ARCHIVED')),
    visibility varchar(24) NOT NULL DEFAULT 'MEMBER_VISIBLE' CHECK(visibility IN('MEMBER_VISIBLE','PROJECT_PRIVATE')),
    visitor_admission boolean NOT NULL DEFAULT false,
    management_version bigint NOT NULL DEFAULT 0 CHECK(management_version>=0),
    owner_set_version bigint NOT NULL DEFAULT 0 CHECK(owner_set_version>=0),
    suspension_imposed boolean NOT NULL DEFAULT false,
    suspension_until timestamptz,
    created_at timestamptz NOT NULL,
    updated_at timestamptz NOT NULL
);
CREATE TABLE laslog.project_memberships(
    membership_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    joined_at timestamptz NOT NULL,
    ended_at timestamptz
);
CREATE UNIQUE INDEX project_current_member ON laslog.project_memberships(project_id,principal_id) WHERE ended_at IS NULL;
CREATE TABLE laslog.project_owners(
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    established_at timestamptz NOT NULL,
    PRIMARY KEY(project_id,principal_id)
);
CREATE TABLE laslog.project_administrator_capabilities(
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    capability varchar(64) NOT NULL CHECK(capability IN('project.member.manage','project.role_assignment.manage','project.profile.update')),
    PRIMARY KEY(project_id,capability)
);
CREATE TABLE laslog.project_administrator_assignments(
    assignment_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    created_at timestamptz NOT NULL,
    expires_at timestamptz,
    ended_at timestamptz,
    CHECK(expires_at IS NULL OR expires_at>created_at)
);
CREATE UNIQUE INDEX project_current_administrator ON laslog.project_administrator_assignments(project_id,principal_id) WHERE ended_at IS NULL;
CREATE INDEX project_discovery_keyset ON laslog.projects(created_at DESC,project_id DESC);
CREATE INDEX project_member_principal ON laslog.project_memberships(principal_id,project_id) WHERE ended_at IS NULL;
COMMENT ON TABLE laslog.projects IS 'Independent project governance with approved required Unicode name1-64 and optional plain-text summary<=500; audience remains current project visibility, never anonymous.';
ALTER TABLE laslog.project_memberships ADD COLUMN revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0), ADD COLUMN end_reason varchar(32);
ALTER TABLE laslog.project_administrator_assignments ADD COLUMN revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0);
CREATE TABLE laslog.project_roles(role_id uuid PRIMARY KEY,project_id uuid NOT NULL REFERENCES laslog.projects(project_id),name text NOT NULL,administrator_assignable boolean NOT NULL DEFAULT false,retired boolean NOT NULL DEFAULT false,revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0));
CREATE TABLE laslog.project_role_capabilities(role_id uuid NOT NULL REFERENCES laslog.project_roles(role_id),capability varchar(64) NOT NULL,PRIMARY KEY(role_id,capability));
CREATE TABLE laslog.project_role_assignments(assignment_id uuid PRIMARY KEY,project_id uuid NOT NULL REFERENCES laslog.projects(project_id),principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),role_id uuid NOT NULL REFERENCES laslog.project_roles(role_id),created_at timestamptz NOT NULL,expires_at timestamptz,ended_at timestamptz,revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),CHECK(expires_at IS NULL OR expires_at>created_at));
CREATE UNIQUE INDEX project_current_role_assignment ON laslog.project_role_assignments(project_id,principal_id,role_id) WHERE ended_at IS NULL;
CREATE TABLE laslog.project_member_invitations(invitation_id uuid PRIMARY KEY,project_id uuid NOT NULL REFERENCES laslog.projects(project_id),target_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),issuer_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),issued_at timestamptz NOT NULL,expires_at timestamptz NOT NULL,state varchar(16) NOT NULL CHECK(state IN('PENDING','ACCEPTED','DECLINED','REVOKED')),revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),ended_at timestamptz,CHECK(expires_at=issued_at+interval '7 days'),CHECK((state='PENDING')=(ended_at IS NULL)));
CREATE TABLE laslog.project_changes(event_id uuid PRIMARY KEY,project_id uuid NOT NULL,actor_id uuid,action varchar(48) NOT NULL,target_id uuid,reason text,occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
CREATE TRIGGER project_changes_append_only BEFORE UPDATE OR DELETE ON laslog.project_changes FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.project_operation_keys(actor_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,operation_id uuid NOT NULL UNIQUE,fingerprint varchar(64),created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL,PRIMARY KEY(actor_id,idempotency_key));
CREATE TABLE laslog.project_operations(operation_id uuid PRIMARY KEY,actor_id uuid NOT NULL,project_id uuid NOT NULL,target_id uuid,action varchar(48) NOT NULL,outcome varchar(16) NOT NULL,management_version bigint NOT NULL,owner_set_version bigint NOT NULL,accepted_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
-- No existing SSO ordering functions/triggers are replaced or reordered.
ALTER TABLE laslog.projects ADD COLUMN archive_reason varchar(32)
    CHECK(archive_reason IS NULL OR archive_reason IN('SOLE_OWNER_DELETED','SOLE_OWNER_DEMOTED'));
INSERT INTO laslog.platform_responsibility_domains(domain_key) VALUES('projects');

-- Trust is acquired only by the eligible observed-publication trigger below, never ordering watermarks.
CREATE TABLE laslog.project_trusted_deleted_subjects(
    issuer varchar(2048) NOT NULL,
    subject uuid NOT NULL,
    deleted_at timestamptz NOT NULL,
    first_eligible_at timestamptz NOT NULL,
    audit_id uuid NOT NULL,
    PRIMARY KEY(issuer,subject)
);
CREATE TRIGGER project_trusted_deleted_subjects_immutable BEFORE UPDATE OR DELETE ON laslog.project_trusted_deleted_subjects
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.project_trusted_deleted_subjects IS 'Project-only durable terminal facts from eligible nonconflicted DENIED ACCOUNT_DELETED publication. Not sso_deleted_principals ordering evidence. Retain across project-root purge and replay before project traffic.';

CREATE FUNCTION laslog.end_project_account_relationships(p_principal uuid,p_reason text)
RETURNS TABLE(recipient uuid) LANGUAGE plpgsql AS $$
DECLARE
    scope_record record;
    principal_issuer text;
    occurred timestamptz:=clock_timestamp();
    event uuid;
    lost_owner boolean;
    sole_owner boolean;
    memberships bigint;
    administrations bigint;
    assignments bigint;
    actual bigint;
    notified uuid;
    recipients uuid[]:=ARRAY[]::uuid[];
BEGIN
    IF p_reason NOT IN('PLATFORM_DEMOTED','ACCOUNT_DELETED') THEN RAISE EXCEPTION 'Unsupported project account ending'; END IF;
    -- Same order as protected project commands: exclusive platform gate, ascending project IDs.
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing platform authority gate'; END IF;
    SELECT issuer INTO principal_issuer FROM laslog.platform_principals WHERE principal_id=p_principal;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing account principal'; END IF;
    IF p_reason='ACCOUNT_DELETED' AND NOT EXISTS(
        SELECT 1 FROM laslog.project_trusted_deleted_subjects t JOIN laslog.platform_principals p USING(issuer,subject)
        WHERE p.principal_id=p_principal
    ) THEN RAISE EXCEPTION 'Project account ending requires trusted terminal marker'; END IF;
    FOR scope_record IN
        SELECT p.project_id,p.management_version,p.owner_set_version FROM laslog.projects p WHERE
            EXISTS(SELECT 1 FROM laslog.project_memberships m WHERE m.project_id=p.project_id AND m.principal_id=p_principal AND m.ended_at IS NULL)
            OR EXISTS(SELECT 1 FROM laslog.project_administrator_assignments a WHERE a.project_id=p.project_id AND a.principal_id=p_principal AND a.ended_at IS NULL)
            OR EXISTS(SELECT 1 FROM laslog.project_role_assignments a WHERE a.project_id=p.project_id AND a.principal_id=p_principal AND a.ended_at IS NULL)
            OR EXISTS(SELECT 1 FROM laslog.project_owners o WHERE o.project_id=p.project_id AND o.principal_id=p_principal)
        ORDER BY p.project_id FOR UPDATE
    LOOP
        SELECT EXISTS(SELECT 1 FROM laslog.project_owners WHERE project_id=scope_record.project_id AND principal_id=p_principal) INTO lost_owner;
        sole_owner:=lost_owner AND NOT EXISTS(SELECT 1 FROM laslog.project_owners WHERE project_id=scope_record.project_id AND principal_id<>p_principal);
        SELECT count(*) INTO memberships FROM laslog.project_memberships WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        SELECT count(*) INTO administrations FROM laslog.project_administrator_assignments WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        SELECT count(*) INTO assignments FROM laslog.project_role_assignments WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        UPDATE laslog.project_memberships SET ended_at=occurred,end_reason=p_reason,revision=revision+1
            WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>memberships THEN RAISE EXCEPTION 'Required project membership ending missing'; END IF;
        UPDATE laslog.project_administrator_assignments SET ended_at=occurred,revision=revision+1
            WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>administrations THEN RAISE EXCEPTION 'Required project administration ending missing'; END IF;
        UPDATE laslog.project_role_assignments SET ended_at=occurred,revision=revision+1
            WHERE project_id=scope_record.project_id AND principal_id=p_principal AND ended_at IS NULL;
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>assignments THEN RAISE EXCEPTION 'Required project role ending missing'; END IF;
        DELETE FROM laslog.project_owners WHERE project_id=scope_record.project_id AND principal_id=p_principal;
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>(CASE WHEN lost_owner THEN 1 ELSE 0 END) THEN RAISE EXCEPTION 'Required project ownership ending missing'; END IF;
        UPDATE laslog.projects SET management_version=management_version+1,
            owner_set_version=owner_set_version+CASE WHEN lost_owner THEN 1 ELSE 0 END,
            lifecycle=CASE WHEN sole_owner THEN 'ARCHIVED' ELSE lifecycle END,
            archive_reason=CASE WHEN sole_owner THEN CASE WHEN p_reason='ACCOUNT_DELETED' THEN 'SOLE_OWNER_DELETED' ELSE 'SOLE_OWNER_DEMOTED' END ELSE archive_reason END,
            updated_at=occurred
            WHERE project_id=scope_record.project_id AND management_version=scope_record.management_version AND owner_set_version=scope_record.owner_set_version;
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>1 THEN RAISE EXCEPTION 'Required project account version advance missing'; END IF;
        event:=uuidv7();
        INSERT INTO laslog.platform_audit_events(event_id,actor_kind,actor_issuer,actor_subject,action,target_id,outcome,reason,request_id,occurred_at,retain_until)
            VALUES(event,'SYSTEM',principal_issuer,NULL,CASE WHEN p_reason='ACCOUNT_DELETED' THEN 'PROJECT_ACCOUNT_DELETED' ELSE 'PROJECT_MEMBERSHIP_REMOVED' END,
                scope_record.project_id,'SUCCEEDED',p_reason,event::text,occurred,occurred+interval '2 years');
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>1 THEN RAISE EXCEPTION 'Required project account audit missing'; END IF;
        INSERT INTO laslog.project_changes(event_id,project_id,actor_id,action,target_id,reason,occurred_at,retain_until)
            VALUES(event,scope_record.project_id,NULL,CASE WHEN p_reason='ACCOUNT_DELETED' THEN 'PROJECT_ACCOUNT_DELETED' ELSE 'PROJECT_MEMBERSHIP_REMOVED' END,
                p_principal,p_reason,occurred,occurred+interval '2 years');
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>1 THEN RAISE EXCEPTION 'Required project account history missing'; END IF;
        FOR notified IN SELECT principal_id FROM laslog.project_owners WHERE project_id=scope_record.project_id
            UNION SELECT p_principal WHERE p_reason='PLATFORM_DEMOTED'
        LOOP
            INSERT INTO laslog.platform_notification_outbox(event_id,recipient_id,kind,created_at)
                VALUES(event,notified,CASE WHEN p_reason='ACCOUNT_DELETED' THEN 'PROJECT_ACCOUNT_DELETED' ELSE 'PROJECT_MEMBERSHIP_REMOVED' END,occurred);
            GET DIAGNOSTICS actual=ROW_COUNT;
            IF actual<>1 THEN RAISE EXCEPTION 'Required project account notification intent missing'; END IF;
            recipients:=array_append(recipients,notified);
        END LOOP;
    END LOOP;
    RETURN QUERY SELECT DISTINCT unnest(recipients);
END;
$$;

CREATE FUNCTION laslog.observe_project_trusted_deletion() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    occurred timestamptz:=clock_timestamp();
    event uuid:=uuidv7();
    principal uuid;
    actual bigint;
BEGIN
    IF NOT NEW.security_effects_eligible OR NEW.conflicted OR NEW.decision<>'DENIED' OR NEW.reason<>'ACCOUNT_DELETED' THEN RETURN NEW; END IF;
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing platform authority gate'; END IF;
    INSERT INTO laslog.project_trusted_deleted_subjects(issuer,subject,deleted_at,first_eligible_at,audit_id)
        VALUES(NEW.issuer,NEW.subject,COALESCE(NEW.changed_at,occurred),occurred,event) ON CONFLICT DO NOTHING;
    GET DIAGNOSTICS actual=ROW_COUNT;
    IF NOT EXISTS(SELECT 1 FROM laslog.project_trusted_deleted_subjects WHERE issuer=NEW.issuer AND subject=NEW.subject) THEN
        RAISE EXCEPTION 'Required trusted project deletion marker missing';
    END IF;
    IF actual=1 THEN
        INSERT INTO laslog.platform_audit_events(event_id,actor_kind,actor_issuer,actor_subject,action,target_id,outcome,reason,request_id,occurred_at,retain_until)
            VALUES(event,'SYSTEM',NEW.issuer,NULL,'PROJECT_ACCOUNT_DELETED',NEW.subject,'SUCCEEDED','ACCOUNT_DELETED',event::text,occurred,occurred+interval '2 years');
        GET DIAGNOSTICS actual=ROW_COUNT;
        IF actual<>1 THEN RAISE EXCEPTION 'Required trusted project deletion audit missing'; END IF;
    END IF;
    SELECT principal_id INTO principal FROM laslog.platform_principals WHERE issuer=NEW.issuer AND subject=NEW.subject;
    IF FOUND THEN PERFORM recipient FROM laslog.end_project_account_relationships(principal,'ACCOUNT_DELETED'); END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER project_trusted_account_deletion AFTER INSERT OR UPDATE ON laslog.observed_sso_access
    FOR EACH ROW EXECUTE FUNCTION laslog.observe_project_trusted_deletion();

CREATE FUNCTION laslog.replay_project_trusted_deletions() RETURNS integer LANGUAGE plpgsql AS $$
DECLARE terminal record; replayed integer:=0;
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Missing platform authority gate'; END IF;
    FOR terminal IN SELECT p.principal_id FROM laslog.project_trusted_deleted_subjects t
        JOIN laslog.platform_principals p USING(issuer,subject) ORDER BY t.issuer,t.subject
    LOOP
        PERFORM recipient FROM laslog.end_project_account_relationships(terminal.principal_id,'ACCOUNT_DELETED');
        replayed:=replayed+1;
    END LOOP;
    RETURN replayed;
END;
$$;

ALTER TABLE laslog.server_suppression_checkpoint RENAME TO suppression_checkpoint;
ALTER TABLE laslog.projects ADD COLUMN deletion_executing boolean NOT NULL DEFAULT false;
ALTER TABLE laslog.project_owners ADD COLUMN source varchar(48) NOT NULL DEFAULT 'INITIAL_OWNER'
    CHECK(source IN('INITIAL_OWNER','OWNER_CONSENSUS','PLATFORM_INTERVENTION_REPLACEMENT'));
CREATE TABLE laslog.project_owner_proposals(
    proposal_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id),
    proposer_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    candidate_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    owner_set_version bigint NOT NULL CHECK(owner_set_version>=0),
    state varchar(16) NOT NULL CHECK(state IN('PENDING','APPROVED','REJECTED','CANCELLED','STALE')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),
    created_at timestamptz NOT NULL,
    ended_at timestamptz,
    CHECK((state='PENDING')=(ended_at IS NULL)),
    CHECK(proposer_id<>candidate_id)
);
CREATE UNIQUE INDEX project_pending_owner_candidate ON laslog.project_owner_proposals(project_id,candidate_id) WHERE state='PENDING';
CREATE INDEX project_owner_proposal_keyset ON laslog.project_owner_proposals(project_id,created_at DESC,proposal_id DESC);
CREATE TABLE laslog.project_owner_responses(
    proposal_id uuid NOT NULL REFERENCES laslog.project_owner_proposals(proposal_id),
    principal_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id),
    response varchar(8) NOT NULL CHECK(response IN('APPROVE','REJECT')),
    responded_at timestamptz NOT NULL,
    owner_set_version bigint NOT NULL CHECK(owner_set_version>=0),
    PRIMARY KEY(proposal_id,principal_id)
);
CREATE TRIGGER project_owner_responses_immutable BEFORE UPDATE OR DELETE ON laslog.project_owner_responses
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.stale_project_owner_consents() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.owner_set_version<>OLD.owner_set_version THEN
        UPDATE laslog.project_owner_proposals SET state='STALE',revision=revision+1,ended_at=NEW.updated_at
            WHERE project_id=NEW.project_id AND state='PENDING';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER project_owner_consents_stale AFTER UPDATE OF owner_set_version ON laslog.projects
    FOR EACH ROW EXECUTE FUNCTION laslog.stale_project_owner_consents();
COMMENT ON TABLE laslog.project_owner_proposals IS 'No artificial expiry. Owner-set revision invalidates pending proposals and immutable consents, including account lifecycle ownership endings.';
COMMENT ON TABLE laslog.project_owner_responses IS 'Each APPROVE is a current initiating-login 900-second password-authenticated owner command. Never counted against a different owner set.';
INSERT INTO laslog.visitor_resource_domains(scope_type) VALUES('PROJECT');
ALTER TABLE laslog.project_operations ALTER COLUMN project_id DROP NOT NULL;
CREATE TABLE laslog.project_creation_restrictions(
    principal_id uuid PRIMARY KEY REFERENCES laslog.platform_profiles(principal_id),
    imposed boolean NOT NULL,
    restriction_until timestamptz,
    revision bigint NOT NULL CHECK(revision>0),
    reason text,
    updated_at timestamptz NOT NULL,
    CHECK(imposed OR restriction_until IS NULL)
);
CREATE TABLE laslog.project_creation_restriction_events(
    event_id uuid PRIMARY KEY,
    principal_id uuid NOT NULL,
    actor_id uuid NOT NULL,
    imposed boolean NOT NULL,
    restriction_until timestamptz,
    reason text NOT NULL CHECK(length(btrim(reason))>0),
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at)
);
CREATE TRIGGER project_creation_restriction_events_append_only BEFORE UPDATE OR DELETE ON laslog.project_creation_restriction_events
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TABLE laslog.project_visibility_events(
    event_id uuid PRIMARY KEY,
    project_id uuid NOT NULL,
    actor_issuer varchar(2048) NOT NULL,
    actor_subject uuid NOT NULL,
    previous_visibility varchar(24),
    resulting_visibility varchar(24),
    outcome varchar(16) NOT NULL CHECK(outcome IN('SUCCEEDED','DENIED','UNAVAILABLE')),
    reason_code varchar(64) NOT NULL,
    request_source varchar(128) NOT NULL,
    occurred_at timestamptz NOT NULL,
    retain_until timestamptz NOT NULL CHECK(retain_until>occurred_at)
);
CREATE INDEX project_visibility_event_history ON laslog.project_visibility_events(project_id,occurred_at DESC,event_id DESC);
CREATE TRIGGER project_visibility_events_append_only BEFORE UPDATE OR DELETE ON laslog.project_visibility_events
    FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
COMMENT ON TABLE laslog.project_creation_restrictions IS 'Stored stable creation-only restriction; expiry evaluated on every current eligibility read. Does not change existing project authority.';
COMMENT ON TABLE laslog.project_creation_restriction_events IS 'Immutable two-year reason/transition evidence; no historical reason overwrite. Parent BUSINESS retention owns erasure.';
COMMENT ON TABLE laslog.project_visibility_events IS 'Immutable two-calendar-year attempted/completed visibility evidence. No FK so absent-project denied attempts remain auditable; no public hidden-resource disclosure.';

CREATE TABLE laslog.project_deletion_requests(
    request_id uuid PRIMARY KEY,project_id uuid NOT NULL REFERENCES laslog.projects(project_id),actor_id uuid NOT NULL,
    requested_at timestamptz NOT NULL,due_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN('WAITING','HELD','CANCELLED','EXECUTING')),
    revision bigint NOT NULL CHECK(revision>=0),execution_id uuid,audit_id uuid,irreversible_at timestamptz,
    attempt_order bigint NOT NULL DEFAULT 0,request_order bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    CHECK(due_at=requested_at+interval '720 hours'),
    CHECK((state='EXECUTING')=(execution_id IS NOT NULL AND audit_id IS NOT NULL AND irreversible_at IS NOT NULL))
);
CREATE UNIQUE INDEX project_one_pending_deletion ON laslog.project_deletion_requests(project_id) WHERE state IN('WAITING','HELD','EXECUTING');
CREATE SEQUENCE laslog.project_deletion_attempt_order;
CREATE TABLE laslog.project_deletion_tombstones(project_id uuid PRIMARY KEY,deleted_at timestamptz NOT NULL,audit_id uuid NOT NULL);
CREATE TABLE laslog.project_suppression_roots(
    project_id uuid PRIMARY KEY,ledger_id uuid NOT NULL,sequence bigint NOT NULL CHECK(sequence>0),deleted_at timestamptz NOT NULL,
    scope_version integer NOT NULL CHECK(scope_version=1),audit_id uuid NOT NULL,execution_id uuid NOT NULL,UNIQUE(ledger_id,sequence)
);
CREATE TRIGGER project_suppression_roots_immutable BEFORE UPDATE OR DELETE ON laslog.project_suppression_roots FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER project_deletion_tombstones_immutable BEFORE UPDATE OR DELETE ON laslog.project_deletion_tombstones FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.prevent_deleted_project_reuse() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF EXISTS(SELECT 1 FROM laslog.project_deletion_tombstones WHERE project_id=NEW.project_id)
        OR EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=NEW.project_id) THEN RAISE EXCEPTION 'Deleted project identity cannot be reused'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER project_identity_nonreuse BEFORE INSERT OR UPDATE OF project_id ON laslog.projects FOR EACH ROW EXECUTE FUNCTION laslog.prevent_deleted_project_reuse();

-- Root-local transaction permission, populated only inside verified-root purge. Never SET flags or disable triggers.
CREATE TABLE laslog.project_purge_context(transaction_id bigint PRIMARY KEY,project_id uuid NOT NULL);
REVOKE ALL ON laslog.project_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.project_purge_allowed(row_data jsonb) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.project_purge_context c WHERE c.transaction_id=txid_current() AND (
        row_data->>'project_id'=c.project_id::text
        OR (row_data->>'scope_type'='PROJECT' AND row_data->>'scope_id'=c.project_id::text)
        OR EXISTS(SELECT 1 FROM laslog.project_owner_proposals p WHERE p.proposal_id::text=row_data->>'proposal_id' AND p.project_id=c.project_id)
        OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=row_data->>'assignment_id' AND a.scope_type='PROJECT' AND a.scope_id=c.project_id)
    ))
$$;
CREATE FUNCTION laslog.reject_project_purge_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    -- Required evidence is NOT business payload: even a verified root cannot erase it early.
    IF TG_TABLE_NAME IN('project_changes','project_visibility_events','project_creation_restriction_events','project_owner_consent_evidence') THEN
        IF TG_TABLE_NAME='project_changes' AND TG_OP='UPDATE' AND laslog.business_text_change_allowed(TG_TABLE_NAME,to_jsonb(OLD)) THEN RETURN NEW;END IF;
        IF TG_OP='DELETE' AND laslog.project_retention_delete_allowed(TG_TABLE_NAME,OLD.event_id) THEN RETURN OLD;END IF;
        RAISE EXCEPTION 'Required project evidence retains its original deadline';
    END IF;
    IF TG_OP='DELETE' AND laslog.project_purge_allowed(to_jsonb(OLD)) THEN RETURN OLD;END IF;
    RAISE EXCEPTION 'Project evidence is immutable outside its privileged lifecycle';
END $$;
-- Exact existing project triggers only; all unrelated immutability remains active.
DROP TRIGGER project_changes_append_only ON laslog.project_changes;
CREATE TRIGGER project_changes_append_only BEFORE UPDATE OR DELETE ON laslog.project_changes FOR EACH ROW EXECUTE FUNCTION laslog.reject_project_purge_change();
DROP TRIGGER project_owner_responses_immutable ON laslog.project_owner_responses;
CREATE TRIGGER project_owner_responses_immutable BEFORE UPDATE OR DELETE ON laslog.project_owner_responses FOR EACH ROW EXECUTE FUNCTION laslog.reject_project_purge_change();
DROP TRIGGER project_visibility_events_append_only ON laslog.project_visibility_events;
CREATE TRIGGER project_visibility_events_append_only BEFORE UPDATE OR DELETE ON laslog.project_visibility_events FOR EACH ROW EXECUTE FUNCTION laslog.reject_project_purge_change();
-- V34 already installed SERVER predicates on these exact shared triggers. Preserve that owner independently.
CREATE FUNCTION laslog.reject_scoped_root_purge_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
    IF TG_OP='DELETE' AND (laslog.project_purge_allowed(to_jsonb(OLD)) OR laslog.server_purge_allowed(to_jsonb(OLD))) THEN RETURN OLD; END IF;
    RAISE EXCEPTION 'Scoped evidence is immutable outside verified root deletion';
END $$;
DROP TRIGGER visitor_assignment_changes_append_only ON laslog.visitor_assignment_changes;
CREATE TRIGGER visitor_assignment_changes_append_only BEFORE UPDATE OR DELETE ON laslog.visitor_assignment_changes FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('visitor_assignment_changes',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_scoped_root_purge_change();
DROP TRIGGER invitation_grant_snapshot_immutable ON laslog.invitation_grant_snapshots;
CREATE TRIGGER invitation_grant_snapshot_immutable BEFORE UPDATE OR DELETE ON laslog.invitation_grant_snapshots FOR EACH ROW EXECUTE FUNCTION laslog.reject_scoped_root_purge_change();
DROP TRIGGER invitation_assignment_source_immutable ON laslog.invitation_assignment_sources;
CREATE TRIGGER invitation_assignment_source_immutable BEFORE UPDATE OR DELETE ON laslog.invitation_assignment_sources FOR EACH ROW EXECUTE FUNCTION laslog.reject_scoped_root_purge_change();

CREATE FUNCTION laslog.purge_suppressed_project(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE table_name text;affected integer;remaining integer;total integer:=0;
    manifest text[]:=ARRAY['project_role_assignments','project_administrator_assignments','project_administrator_capabilities','project_member_invitations','project_memberships','project_owners','project_owner_proposals','project_roles','project_operations','project_deletion_requests'];
BEGIN
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
    IF NOT FOUND OR NOT EXISTS(SELECT 1 FROM laslog.project_suppression_roots WHERE project_id=root AND scope_version=1) THEN RAISE EXCEPTION 'Verified PROJECT suppression root required'; END IF;
    -- A future real owner must extend this actual manifest in its own cutover; unknown data fails closed.
    FOR table_name IN SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
        WHERE n.nspname='laslog' AND c.relkind IN('r','p') AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='project_id') LOOP
        IF NOT table_name=ANY(manifest||ARRAY['projects','project_suppression_roots','project_deletion_tombstones','project_purge_context','project_changes','project_visibility_events','project_owner_consent_evidence']) THEN RAISE EXCEPTION 'Unregistered project deletion owner: %',table_name; END IF;
    END LOOP;
    IF EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='laslog' AND c.relkind IN('r','p')
        AND c.relname NOT IN('visitor_access_assignments','invitation_grant_snapshots')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_id')
        AND EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=c.oid AND NOT a.attisdropped AND a.attname='scope_type')) THEN RAISE EXCEPTION 'Unregistered scoped project deletion owner'; END IF;
    INSERT INTO laslog.project_purge_context VALUES(txid_current(),root);
    UPDATE laslog.onboarding_invitations SET state='REVOKED',revoked_at=COALESCE(revoked_at,(SELECT deleted_at FROM laslog.project_suppression_roots WHERE project_id=root))
        WHERE state='ACTIVE' AND invitation_id IN(SELECT invitation_id FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root);
    DELETE FROM laslog.invitation_assignment_sources WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root);
    DELETE FROM laslog.visitor_assignment_changes WHERE assignment_id IN(SELECT assignment_id FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root);
    DELETE FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root;
    DELETE FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root;
    DELETE FROM laslog.project_owner_responses WHERE proposal_id IN(SELECT proposal_id FROM laslog.project_owner_proposals WHERE project_id=root);
    DELETE FROM laslog.project_role_capabilities WHERE role_id IN(SELECT role_id FROM laslog.project_roles WHERE project_id=root);
    -- Keep permanent original-key nonreuse, but erase receipt payloads and clear their replay fingerprint.
    INSERT INTO laslog.business_text_context(transaction_id,relation_name,field_name,record_id)
        SELECT txid_current(),'project_operation_keys','fingerprint',k.operation_id FROM laslog.project_operation_keys k
        JOIN laslog.project_operations o USING(operation_id) WHERE o.project_id=root AND k.fingerprint IS NOT NULL ON CONFLICT DO NOTHING;
    UPDATE laslog.project_operation_keys SET fingerprint=NULL,fingerprint_erased=true
        WHERE fingerprint IS NOT NULL AND operation_id IN(SELECT operation_id FROM laslog.project_operations WHERE project_id=root);
    DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current() AND relation_name='project_operation_keys' AND field_name='fingerprint'
        AND record_id IN(SELECT operation_id FROM laslog.project_operations WHERE project_id=root);
    FOREACH table_name IN ARRAY manifest LOOP
        EXECUTE format('DELETE FROM laslog.%I WHERE project_id=$1',table_name) USING root;
        GET DIAGNOSTICS affected=ROW_COUNT;total:=total+affected;
        EXECUTE format('SELECT count(*) FROM laslog.%I WHERE project_id=$1',table_name) INTO remaining USING root;
        IF remaining<>0 THEN RAISE EXCEPTION 'Incomplete project deletion owner: %',table_name; END IF;
    END LOOP;
    DELETE FROM laslog.projects WHERE project_id=root;
    IF EXISTS(SELECT 1 FROM laslog.projects WHERE project_id=root) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments WHERE scope_type='PROJECT' AND scope_id=root)
        OR EXISTS(SELECT 1 FROM laslog.invitation_grant_snapshots WHERE scope_type='PROJECT' AND scope_id=root) THEN RAISE EXCEPTION 'Incomplete PROJECT purge'; END IF;
    DELETE FROM laslog.project_purge_context WHERE transaction_id=txid_current();
    INSERT INTO laslog.project_deletion_tombstones SELECT project_id,deleted_at,audit_id FROM laslog.project_suppression_roots WHERE project_id=root ON CONFLICT DO NOTHING;
    IF NOT EXISTS(SELECT 1 FROM laslog.project_deletion_tombstones t JOIN laslog.project_suppression_roots s USING(project_id,deleted_at,audit_id) WHERE t.project_id=root) THEN RAISE EXCEPTION 'Missing or conflicting project tombstone'; END IF;
    RETURN total;
END $$;
COMMENT ON TABLE laslog.project_deletion_requests IS 'Independent 720-hour deadline. Hold/unhold never changes due_at. Any current owner cancels before committed irreversible claim; no human execute-now.';
COMMENT ON TABLE laslog.project_deletion_tombstones IS 'Only non-reusable project identity, deletion time and deletion-audit reference. Project trusted account markers and platform audit remain independently governed.';
COMMENT ON TABLE laslog.project_suppression_roots IS 'Local PROJECT-kind replay evidence from the existing independent ledger and global head, not a separate project ledger.';
-- Existing SharedRetentionService BUSINESS lane remains the only lifecycle runner.
ALTER TABLE laslog.project_changes ADD COLUMN reason_erased boolean NOT NULL DEFAULT false;
ALTER TABLE laslog.project_operation_keys ADD COLUMN fingerprint_erased boolean NOT NULL DEFAULT false;
CREATE INDEX project_business_history_keyset ON laslog.project_changes(project_id,occurred_at DESC,event_id DESC);
CREATE INDEX project_operations_retention ON laslog.project_operations(retain_until,operation_id);

ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v49;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v49() UNION ALL
    SELECT 'project_changes','event_id','reason','PROJECT_CHANGE','reason','t.retain_until','true' UNION ALL
    SELECT 'project_operation_keys','operation_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true' $$;
DO $$ DECLARE spec record;query text:='';BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        IF query<>'' THEN query:=query||' UNION ALL ';END IF;
        query:=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||query;
END $$;
CREATE TRIGGER project_change_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.project_changes FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER project_key_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.project_operation_keys FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();

-- Exact row permission, never caller-set session flags or a general deletion framework.
CREATE TABLE laslog.project_retention_context(transaction_id bigint NOT NULL,relation_name text NOT NULL CHECK(relation_name IN('project_visibility_events','project_creation_restriction_events','project_changes','project_owner_consent_evidence')),record_id uuid NOT NULL,PRIMARY KEY(transaction_id,relation_name,record_id));
REVOKE ALL ON laslog.project_retention_context FROM PUBLIC;
CREATE FUNCTION laslog.project_retention_delete_allowed(relation text,record uuid) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.project_retention_context c WHERE c.transaction_id=txid_current() AND c.relation_name=relation AND c.record_id=record)
$$;
DROP TRIGGER project_creation_restriction_events_append_only ON laslog.project_creation_restriction_events;
CREATE TRIGGER project_creation_restriction_events_append_only BEFORE UPDATE OR DELETE ON laslog.project_creation_restriction_events FOR EACH ROW EXECUTE FUNCTION laslog.reject_project_purge_change();

CREATE FUNCTION laslog.purge_project_retained_business(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE records uuid[];changed integer;total integer:=0;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid project retention batch';END IF;
    PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Missing project retention gate';END IF;
    SELECT array_agg(event_id) INTO records FROM(SELECT event_id FROM laslog.project_visibility_events WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    INSERT INTO laslog.project_retention_context SELECT txid_current(),'project_visibility_events',id FROM unnest(records) id;
    DELETE FROM laslog.project_visibility_events WHERE event_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete project visibility retention';END IF;total:=total+changed;
    SELECT array_agg(event_id) INTO records FROM(SELECT event_id FROM laslog.project_creation_restriction_events WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    INSERT INTO laslog.project_retention_context SELECT txid_current(),'project_creation_restriction_events',id FROM unnest(records) id;
    DELETE FROM laslog.project_creation_restriction_events WHERE event_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete project restriction history retention';END IF;total:=total+changed;
    SELECT array_agg(operation_id) INTO records FROM(SELECT operation_id FROM laslog.project_operations WHERE retain_until<=at_time ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    DELETE FROM laslog.project_operations WHERE operation_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete project operation retention';END IF;total:=total+changed;
    -- Current restriction is not retired while still active; erasure advances its real ETag revision.
    SELECT array_agg(principal_id) INTO records FROM(SELECT principal_id FROM laslog.project_creation_restrictions WHERE reason IS NOT NULL AND updated_at+interval '2 years'<=at_time AND (NOT imposed OR (restriction_until IS NOT NULL AND restriction_until<=at_time)) ORDER BY principal_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    UPDATE laslog.project_creation_restrictions SET reason=NULL,revision=revision+1 WHERE principal_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete project restriction reason retention';END IF;total:=total+changed;
    SELECT array_agg(event_id) INTO records FROM(SELECT c.event_id FROM laslog.project_changes c WHERE c.retain_until<=at_time AND EXISTS(SELECT 1 FROM laslog.project_deletion_tombstones t WHERE t.project_id=c.project_id) ORDER BY c.retain_until,c.event_id LIMIT batch FOR UPDATE OF c SKIP LOCKED) selected;
    INSERT INTO laslog.project_retention_context SELECT txid_current(),'project_changes',id FROM unnest(records) id;
    DELETE FROM laslog.project_changes WHERE event_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete rooted project audit retention';END IF;total:=total+changed;
    SELECT array_agg(event_id) INTO records FROM(SELECT event_id FROM laslog.project_owner_consent_evidence WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
    INSERT INTO laslog.project_retention_context SELECT txid_current(),'project_owner_consent_evidence',id FROM unnest(records) id;
    DELETE FROM laslog.project_owner_consent_evidence WHERE event_id=ANY(records);GET DIAGNOSTICS changed=ROW_COUNT;
    IF changed<>COALESCE(cardinality(records),0) THEN RAISE EXCEPTION 'Incomplete project owner consent retention';END IF;total:=total+changed;
    DELETE FROM laslog.project_retention_context WHERE transaction_id=txid_current();RETURN total;
END $$;
-- Preserve V36's exact immutable-field erasure mechanism and extend only the actual BUSINESS writer.
CREATE OR REPLACE FUNCTION laslog.purge_business_text(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE spec record;ids tid[];records uuid[];changed integer;total integer:=0;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid business text batch';END IF;
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Missing business text gate';END IF;
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        EXECUTE format('SELECT array_agg(row_tid),array_agg(record_id) FROM(SELECT t.ctid row_tid,t.%I record_id FROM laslog.%I t WHERE t.%I IS NOT NULL AND EXISTS(SELECT 1 FROM laslog.business_text_fields f WHERE f.relation_name=%L AND f.field_name=%L AND f.row_token=t.ctid::text AND f.expires_at<=$1) ORDER BY t.%I,t.ctid LIMIT $2 FOR UPDATE OF t SKIP LOCKED) selected',spec.id_column,spec.relation_name,spec.field_name,spec.relation_name,spec.field_name,spec.id_column) INTO ids,records USING at_time,batch;
        INSERT INTO laslog.business_text_context SELECT txid_current(),spec.relation_name,spec.field_name,id FROM unnest(records) id ON CONFLICT DO NOTHING;
        EXECUTE format('UPDATE laslog.%I SET %I=NULL,%I=true WHERE ctid=ANY($1)',spec.relation_name,spec.field_name,spec.field_name||'_erased') USING ids;
        GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete business text erasure';END IF;total:=total+changed;
    END LOOP;
    DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current();
    RETURN total+laslog.purge_project_retained_business(at_time,batch);
END $$;
COMMENT ON COLUMN laslog.project_changes.reason_erased IS 'Original two-year logical deadline, never refreshed; only minimal event/decision identifiers and explicit expired marker survive BUSINESS reason erasure.';
COMMENT ON TABLE laslog.project_operation_keys IS 'Permanent original actor/key nonreuse. Fingerprint erases at original 24-hour expires_at; operation receipt payload expires at original two years.';
DROP INDEX laslog.project_current_administrator;
DROP INDEX laslog.project_current_role_assignment;
CREATE INDEX project_administrator_assignment_lookup ON laslog.project_administrator_assignments(project_id,principal_id);
CREATE INDEX project_role_assignment_lookup ON laslog.project_role_assignments(project_id,principal_id,role_id);

-- The common project lock serializes every writer. Reject overlapping authority intervals,
-- while permitting a new record starting at or after an old record's unchanged expiry.
CREATE FUNCTION laslog.guard_project_assignment_overlap() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE overlaps_existing boolean;
BEGIN
    PERFORM project_id FROM laslog.projects WHERE project_id=NEW.project_id FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Project assignment requires existing project'; END IF;
    IF TG_TABLE_NAME='project_administrator_assignments' THEN
        SELECT EXISTS(SELECT 1 FROM laslog.project_administrator_assignments a
            WHERE a.project_id=NEW.project_id AND a.principal_id=NEW.principal_id
              AND a.assignment_id<>NEW.assignment_id
              AND tstzrange(a.created_at,LEAST(a.expires_at,a.ended_at),'[)')
                  && tstzrange(NEW.created_at,LEAST(NEW.expires_at,NEW.ended_at),'[)')) INTO overlaps_existing;
    ELSIF TG_TABLE_NAME='project_role_assignments' THEN
        SELECT EXISTS(SELECT 1 FROM laslog.project_role_assignments a
            WHERE a.project_id=NEW.project_id AND a.principal_id=NEW.principal_id AND a.role_id=NEW.role_id
              AND a.assignment_id<>NEW.assignment_id
              AND tstzrange(a.created_at,LEAST(a.expires_at,a.ended_at),'[)')
                  && tstzrange(NEW.created_at,LEAST(NEW.expires_at,NEW.ended_at),'[)')) INTO overlaps_existing;
    ELSE
        RAISE EXCEPTION 'Unsupported project assignment owner';
    END IF;
    IF overlaps_existing THEN RAISE EXCEPTION 'Overlapping project assignment' USING ERRCODE='23505'; END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER project_administrator_assignment_overlap BEFORE INSERT OR UPDATE ON laslog.project_administrator_assignments
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_project_assignment_overlap();
CREATE TRIGGER project_role_assignment_overlap BEFORE INSERT OR UPDATE ON laslog.project_role_assignments
    FOR EACH ROW EXECUTE FUNCTION laslog.guard_project_assignment_overlap();
CREATE TABLE laslog.project_owner_consent_evidence(
    event_id uuid PRIMARY KEY,
    project_id uuid NOT NULL,
    proposal_id uuid NOT NULL,
    principal_id uuid NOT NULL,
    proposer_id uuid NOT NULL,
    candidate_id uuid NOT NULL,
    response varchar(8) NOT NULL CHECK(response IN('APPROVE','REJECT')),
    responded_at timestamptz NOT NULL,
    owner_set_version bigint NOT NULL CHECK(owner_set_version>=0),
    retain_until timestamptz NOT NULL CHECK(retain_until=responded_at+interval '2 years'),
    UNIQUE(proposal_id,principal_id)
);
CREATE INDEX project_owner_consent_history ON laslog.project_owner_consent_evidence(project_id,proposal_id,responded_at DESC,event_id DESC);
CREATE FUNCTION laslog.record_project_owner_consent_evidence() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE inserted integer;
BEGIN
    INSERT INTO laslog.project_owner_consent_evidence(event_id,project_id,proposal_id,principal_id,proposer_id,candidate_id,response,responded_at,owner_set_version,retain_until)
        SELECT uuidv7(),p.project_id,NEW.proposal_id,NEW.principal_id,p.proposer_id,p.candidate_id,NEW.response,NEW.responded_at,NEW.owner_set_version,NEW.responded_at+interval '2 years'
        FROM laslog.project_owner_proposals p WHERE p.proposal_id=NEW.proposal_id;
    GET DIAGNOSTICS inserted=ROW_COUNT;IF inserted<>1 THEN RAISE EXCEPTION 'Required project owner consent evidence missing';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER project_owner_consent_required AFTER INSERT ON laslog.project_owner_responses FOR EACH ROW EXECUTE FUNCTION laslog.record_project_owner_consent_evidence();
-- Retains only actual governance identifiers/consent facts; no labels, profiles, grants, or former-owner ACL.
INSERT INTO laslog.project_owner_consent_evidence(event_id,project_id,proposal_id,principal_id,proposer_id,candidate_id,response,responded_at,owner_set_version,retain_until)
    SELECT uuidv7(),p.project_id,r.proposal_id,r.principal_id,p.proposer_id,p.candidate_id,r.response,r.responded_at,r.owner_set_version,r.responded_at+interval '2 years'
    FROM laslog.project_owner_responses r JOIN laslog.project_owner_proposals p USING(proposal_id);
CREATE TRIGGER project_owner_consent_evidence_immutable BEFORE UPDATE OR DELETE ON laslog.project_owner_consent_evidence FOR EACH ROW EXECUTE FUNCTION laslog.reject_project_purge_change();

COMMENT ON TABLE laslog.project_owner_consent_evidence IS 'Required immutable governance consent, not poll ballots or retained membership/ACL. Survives project root only until original response+2years; then BUSINESS physically deletes. Postroot reader requires current Platform Administration.';

