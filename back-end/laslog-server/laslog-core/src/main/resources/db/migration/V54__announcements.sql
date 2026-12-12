CREATE TABLE laslog.announcements(
 announcement_id uuid PRIMARY KEY,scope_kind varchar(16) NOT NULL CHECK(scope_kind IN('PLATFORM','SERVER','PROJECT')),
 server_id uuid REFERENCES laslog.managed_servers(server_id),project_id uuid REFERENCES laslog.projects(project_id),
 state varchar(16) NOT NULL DEFAULT 'DRAFT' CHECK(state IN('DRAFT','PUBLISHED','ARCHIVED','WITHDRAWN')),
 ever_published boolean NOT NULL DEFAULT false,current_revision uuid,
 priority varchar(16) NOT NULL CHECK(priority IN('NORMAL','IMPORTANT','URGENT')),
 requires_ack boolean NOT NULL DEFAULT false,visitor_admission boolean NOT NULL DEFAULT false,
 expires_at timestamptz,pin_position integer CHECK(pin_position BETWEEN 1 AND 3),
 version bigint NOT NULL DEFAULT 0 CHECK(version>=0),created_at timestamptz NOT NULL,updated_at timestamptz NOT NULL,
 withdrawn_at timestamptz,withdrawal_explanation text,withdrawal_audit_id uuid,
 CHECK((scope_kind='PLATFORM' AND server_id IS NULL AND project_id IS NULL) OR(scope_kind='SERVER' AND server_id IS NOT NULL AND project_id IS NULL) OR(scope_kind='PROJECT' AND project_id IS NOT NULL AND server_id IS NULL)),
 CHECK(NOT requires_ack OR priority IN('IMPORTANT','URGENT')),CHECK(pin_position IS NULL OR state='PUBLISHED'),
 CHECK(state='DRAFT' OR ever_published),CHECK((state='WITHDRAWN')=(withdrawn_at IS NOT NULL AND withdrawal_explanation IS NOT NULL AND withdrawal_audit_id IS NOT NULL))
);
CREATE UNIQUE INDEX announcement_platform_pin ON laslog.announcements(pin_position) WHERE scope_kind='PLATFORM' AND pin_position IS NOT NULL;
CREATE UNIQUE INDEX announcement_server_pin ON laslog.announcements(server_id,pin_position) WHERE pin_position IS NOT NULL;
CREATE UNIQUE INDEX announcement_project_pin ON laslog.announcements(project_id,pin_position) WHERE pin_position IS NOT NULL;
CREATE INDEX announcement_scope_list ON laslog.announcements(scope_kind,created_at DESC,announcement_id DESC);
CREATE TABLE laslog.announcement_drafts(
 announcement_id uuid PRIMARY KEY REFERENCES laslog.announcements(announcement_id),title text NOT NULL,body text NOT NULL,
 base_revision uuid,updated_at timestamptz NOT NULL
);
CREATE TABLE laslog.announcement_revisions(
 revision_id uuid PRIMARY KEY,announcement_id uuid NOT NULL REFERENCES laslog.announcements(announcement_id),
 ordinal bigint NOT NULL CHECK(ordinal>0),title text NOT NULL,body text NOT NULL,published_at timestamptz NOT NULL,
 ended_at timestamptz,retain_until timestamptz,UNIQUE(announcement_id,ordinal),UNIQUE(announcement_id,revision_id),
 CHECK((ended_at IS NULL)=(retain_until IS NULL))
);
ALTER TABLE laslog.announcements ADD FOREIGN KEY(announcement_id,current_revision) REFERENCES laslog.announcement_revisions(announcement_id,revision_id) DEFERRABLE INITIALLY DEFERRED;
CREATE TABLE laslog.announcement_files(
 file_id uuid PRIMARY KEY REFERENCES laslog.content_files(file_id),announcement_id uuid NOT NULL REFERENCES laslog.announcements(announcement_id),
 uploader_id uuid NOT NULL,display_name text NOT NULL,media_type varchar(32) NOT NULL,
 UNIQUE(announcement_id,file_id)
);
CREATE TABLE laslog.announcement_draft_files(
 announcement_id uuid NOT NULL REFERENCES laslog.announcement_drafts(announcement_id),file_id uuid NOT NULL,
 PRIMARY KEY(announcement_id,file_id),FOREIGN KEY(announcement_id,file_id) REFERENCES laslog.announcement_files(announcement_id,file_id)
);
CREATE TABLE laslog.announcement_revision_files(
 announcement_id uuid NOT NULL,revision_id uuid NOT NULL,file_id uuid NOT NULL,
 PRIMARY KEY(revision_id,file_id),FOREIGN KEY(announcement_id,revision_id) REFERENCES laslog.announcement_revisions(announcement_id,revision_id),
 FOREIGN KEY(announcement_id,file_id) REFERENCES laslog.announcement_files(announcement_id,file_id)
);
CREATE TABLE laslog.announcement_acknowledgements(
 announcement_id uuid NOT NULL,revision_id uuid NOT NULL,principal_id uuid NOT NULL,acknowledged_at timestamptz NOT NULL,
 retain_until timestamptz,PRIMARY KEY(revision_id,principal_id),
 FOREIGN KEY(announcement_id,revision_id) REFERENCES laslog.announcement_revisions(announcement_id,revision_id)
);
CREATE TABLE laslog.announcement_operations(
 operation_id uuid PRIMARY KEY,actor_id uuid NOT NULL,announcement_id uuid NOT NULL,action varchar(64) NOT NULL,
 target_id uuid,outcome varchar(16) NOT NULL,version bigint,accepted_at timestamptz NOT NULL,retain_until timestamptz NOT NULL
);
CREATE TABLE laslog.announcement_operation_keys(
 actor_id uuid NOT NULL,key_digest varchar(64) NOT NULL,operation_id uuid UNIQUE,fingerprint varchar(64),
 created_at timestamptz NOT NULL,replay_until timestamptz NOT NULL,PRIMARY KEY(actor_id,key_digest)
);
CREATE TABLE laslog.announcement_changes(
 event_id uuid PRIMARY KEY,announcement_id uuid NOT NULL,actor_id uuid,action varchar(64) NOT NULL,
 target_id uuid,reason text,occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL
);
CREATE TABLE laslog.announcement_retention_context(transaction_id bigint NOT NULL,record_id uuid NOT NULL,PRIMARY KEY(transaction_id,record_id));
CREATE TABLE laslog.announcement_purge_context(transaction_id bigint NOT NULL,announcement_id uuid NOT NULL,PRIMARY KEY(transaction_id,announcement_id));
REVOKE ALL ON laslog.announcement_retention_context,laslog.announcement_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.announcement_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.announcement_purge_context WHERE transaction_id=txid_current() AND announcement_id=OLD.announcement_id)
 OR EXISTS(SELECT 1 FROM laslog.announcement_retention_context WHERE transaction_id=txid_current() AND record_id=COALESCE(to_jsonb(OLD)->>'revision_id',to_jsonb(OLD)->>'event_id')::uuid)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='announcement_revisions' AND (to_jsonb(NEW)-ARRAY['ended_at','retain_until'])=(to_jsonb(OLD)-ARRAY['ended_at','retain_until']) AND OLD.ended_at IS NULL AND NEW.ended_at IS NOT NULL THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Announcement evidence is immutable';
END;$$;
CREATE TRIGGER announcement_revision_immutable BEFORE UPDATE OR DELETE ON laslog.announcement_revisions FOR EACH ROW EXECUTE FUNCTION laslog.announcement_evidence_guard();
CREATE TRIGGER announcement_audit_immutable BEFORE UPDATE OR DELETE ON laslog.announcement_changes FOR EACH ROW EXECUTE FUNCTION laslog.announcement_evidence_guard();
CREATE FUNCTION laslog.announcement_identity_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF (NEW.announcement_id,NEW.scope_kind,NEW.server_id,NEW.project_id,NEW.created_at) IS DISTINCT FROM(OLD.announcement_id,OLD.scope_kind,OLD.server_id,OLD.project_id,OLD.created_at)
 OR (OLD.ever_published AND NOT NEW.ever_published) OR (OLD.state='WITHDRAWN' AND (NEW.state,NEW.withdrawn_at,NEW.withdrawal_explanation,NEW.withdrawal_audit_id) IS DISTINCT FROM(OLD.state,OLD.withdrawn_at,OLD.withdrawal_explanation,OLD.withdrawal_audit_id)) THEN RAISE EXCEPTION 'Immutable announcement identity';END IF;RETURN NEW;
END;$$;
CREATE TRIGGER announcement_identity_immutable BEFORE UPDATE ON laslog.announcements FOR EACH ROW EXECUTE FUNCTION laslog.announcement_identity_guard();
ALTER TABLE laslog.project_administrator_capabilities DROP CONSTRAINT project_administrator_capabilities_capability_check;
ALTER TABLE laslog.project_administrator_capabilities ADD CONSTRAINT project_administrator_capabilities_capability_check CHECK(capability IN('project.member.manage','project.role_assignment.manage','project.profile.update','project.work.create','project.work.edit','project.work.publish','project.work.archive','project.work.attribution.manage','project.work.draft.delete','project.announcement.manage'));
INSERT INTO laslog.visitor_resource_domains(scope_type) VALUES('ANNOUNCEMENT');
CREATE FUNCTION laslog.discard_announcement_unreferenced(root uuid,at_time timestamptz) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE files uuid[];changed integer;
BEGIN
 SELECT array_agg(f.file_id) INTO files FROM laslog.announcement_files f WHERE f.announcement_id=root AND NOT EXISTS(SELECT 1 FROM laslog.announcement_draft_files d WHERE d.file_id=f.file_id) AND NOT EXISTS(SELECT 1 FROM laslog.announcement_revision_files r WHERE r.file_id=f.file_id);
 INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at) SELECT store_id,file_id,size,sha256,at_time,at_time FROM laslog.content_files WHERE file_id=ANY(files) ON CONFLICT(store_id,file_id) DO NOTHING;
 DELETE FROM laslog.announcement_files WHERE file_id=ANY(files);GET DIAGNOSTICS changed=ROW_COUNT;
 DELETE FROM laslog.content_files WHERE file_id=ANY(files);RETURN changed;
END;$$;
