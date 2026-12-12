CREATE TABLE laslog.works (
    work_id uuid PRIMARY KEY,
    owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),
    owner_principal_id uuid REFERENCES laslog.platform_principals(principal_id),
    project_id uuid REFERENCES laslog.projects(project_id),
    created_by_principal_id uuid NOT NULL,
    title text NOT NULL, summary text, body text,
    state varchar(16) NOT NULL CHECK(state IN('DRAFT','PUBLISHED','ARCHIVED')),
    ever_published boolean NOT NULL DEFAULT false,
    visibility varchar(24) CHECK(visibility IN('MEMBER_VISIBLE','PRIVATE')),
    visitor_admission boolean NOT NULL DEFAULT false,
    version bigint NOT NULL DEFAULT 0 CHECK(version>=0),
    files_version bigint NOT NULL DEFAULT 0 CHECK(files_version>=0),
    file_bytes bigint NOT NULL DEFAULT 0 CHECK(file_bytes>=0),
    created_at timestamptz NOT NULL, updated_at timestamptz NOT NULL,
    CHECK((owner_type='PERSONAL' AND owner_principal_id IS NOT NULL AND project_id IS NULL AND visibility IS NOT NULL)
        OR(owner_type='PROJECT' AND owner_principal_id IS NULL AND project_id IS NOT NULL AND visibility IS NULL AND NOT visitor_admission)),
    CHECK(state='DRAFT' OR ever_published)
);
CREATE INDEX work_discovery ON laslog.works(created_at DESC,work_id DESC);
CREATE INDEX work_project ON laslog.works(project_id,work_id);
CREATE INDEX work_personal ON laslog.works(owner_principal_id,work_id);
CREATE FUNCTION laslog.work_identity_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.work_id,NEW.owner_type,NEW.owner_principal_id,NEW.project_id,NEW.created_by_principal_id,NEW.created_at)
        IS DISTINCT FROM (OLD.work_id,OLD.owner_type,OLD.owner_principal_id,OLD.project_id,OLD.created_by_principal_id,OLD.created_at)
        OR (OLD.ever_published AND NOT NEW.ever_published) THEN RAISE EXCEPTION 'Immutable work identity'; END IF;
    RETURN NEW;
END;$$;
CREATE TRIGGER work_identity_immutable BEFORE UPDATE ON laslog.works FOR EACH ROW EXECUTE FUNCTION laslog.work_identity_immutable();
CREATE TABLE laslog.work_file_store(singleton boolean PRIMARY KEY DEFAULT true CHECK(singleton),store_id uuid NOT NULL UNIQUE);
CREATE TABLE laslog.work_files(
    file_id uuid PRIMARY KEY, work_id uuid NOT NULL REFERENCES laslog.works(work_id) ON DELETE RESTRICT,
    uploader_principal_id uuid NOT NULL,store_id uuid NOT NULL REFERENCES laslog.work_file_store(store_id),
    display_name text NOT NULL,size bigint NOT NULL CHECK(size>=0),sha256 varchar(64) NOT NULL CHECK(sha256 ~ '^[0-9a-f]{64}$'),
    state varchar(16) NOT NULL CHECK(state IN('ACTIVE','DELETING')),created_at timestamptz NOT NULL,
    image_media_type varchar(16),image_width integer,image_height integer,
    UNIQUE(work_id,file_id),
    CHECK((image_media_type IS NULL AND image_width IS NULL AND image_height IS NULL) OR
        (image_media_type IS NOT NULL AND image_width IS NOT NULL AND image_height IS NOT NULL
          AND image_media_type IN('image/jpeg','image/png','image/webp','image/gif') AND image_width>0 AND image_height>0))
);
CREATE INDEX work_file_inventory ON laslog.work_files(work_id,created_at,file_id) WHERE state='ACTIVE';
CREATE FUNCTION laslog.work_file_immutable() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF (NEW.file_id,NEW.work_id,NEW.uploader_principal_id,NEW.store_id,NEW.display_name,NEW.size,NEW.sha256,NEW.created_at)
        IS DISTINCT FROM (OLD.file_id,OLD.work_id,OLD.uploader_principal_id,OLD.store_id,OLD.display_name,OLD.size,OLD.sha256,OLD.created_at)
        OR (OLD.state='DELETING' AND NEW.state<>'DELETING')
        OR (OLD.image_media_type IS NOT NULL AND (NEW.image_media_type,NEW.image_width,NEW.image_height) IS DISTINCT FROM (OLD.image_media_type,OLD.image_width,OLD.image_height))
        THEN RAISE EXCEPTION 'Immutable file facts'; END IF;RETURN NEW;
END;$$;
CREATE TRIGGER work_file_immutable BEFORE UPDATE ON laslog.work_files FOR EACH ROW EXECUTE FUNCTION laslog.work_file_immutable();
CREATE TABLE laslog.work_file_uses(
    work_id uuid NOT NULL,file_id uuid NOT NULL,purpose varchar(24) NOT NULL CHECK(purpose IN('INLINE_IMAGE','COVER','DOWNLOAD_ATTACHMENT')),
    PRIMARY KEY(work_id,file_id,purpose),FOREIGN KEY(work_id,file_id) REFERENCES laslog.work_files(work_id,file_id) ON DELETE RESTRICT
);
CREATE UNIQUE INDEX work_one_cover ON laslog.work_file_uses(work_id) WHERE purpose='COVER';
CREATE TABLE laslog.work_file_deletions(
    store_id uuid NOT NULL,file_id uuid NOT NULL,expected_size bigint NOT NULL CHECK(expected_size>=0),
    expected_sha256 varchar(64) NOT NULL CHECK(expected_sha256 ~ '^[0-9a-f]{64}$'),created_at timestamptz NOT NULL,
    attempts integer NOT NULL DEFAULT 0 CHECK(attempts>=0),retry_at timestamptz NOT NULL,last_code varchar(48),
    PRIMARY KEY(store_id,file_id)
);
CREATE TABLE laslog.work_attribution_requests(
    request_id uuid PRIMARY KEY,work_id uuid NOT NULL REFERENCES laslog.works(work_id),principal_id uuid NOT NULL,
    type varchar(16) NOT NULL CHECK(type IN('AUTHOR','CONTRIBUTOR')),created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL,
    state varchar(16) NOT NULL CHECK(state IN('PENDING','ACCEPTED','REJECTED','CANCELLED','EXPIRED')),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),initiator_id uuid NOT NULL,ended_at timestamptz,
    CHECK(expires_at=created_at+interval '2592000 seconds'),CHECK((state='PENDING')=(ended_at IS NULL))
);
CREATE UNIQUE INDEX work_pending_consent ON laslog.work_attribution_requests(work_id,principal_id,type) WHERE state='PENDING';
CREATE INDEX work_consent_due ON laslog.work_attribution_requests(expires_at,work_id,request_id) WHERE state='PENDING';
CREATE INDEX work_consent_inbox ON laslog.work_attribution_requests(principal_id,created_at,request_id);
CREATE TABLE laslog.work_attributions(
    attribution_id uuid PRIMARY KEY,work_id uuid NOT NULL REFERENCES laslog.works(work_id),principal_id uuid NOT NULL,
    type varchar(16) NOT NULL CHECK(type IN('AUTHOR','CONTRIBUTOR')),position bigint NOT NULL CHECK(position>=0),
    revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0),accepted_at timestamptz NOT NULL,
    accepted_request_id uuid NOT NULL REFERENCES laslog.work_attribution_requests(request_id),
    UNIQUE(work_id,principal_id,type),UNIQUE(work_id,position)
);
CREATE INDEX work_attribution_principal ON laslog.work_attributions(principal_id,accepted_at,attribution_id);
CREATE TABLE laslog.work_operations(
    operation_id uuid PRIMARY KEY,actor_id uuid NOT NULL,work_id uuid NOT NULL,target_id uuid,
    action varchar(64) NOT NULL,outcome varchar(16) NOT NULL,accepted_at timestamptz NOT NULL,retain_until timestamptz NOT NULL,
    work_version bigint CHECK(work_version>=0),files_version bigint CHECK(files_version>=0)
);
CREATE TABLE laslog.work_operation_keys(
    actor_id uuid NOT NULL,key_digest varchar(64) NOT NULL CHECK(key_digest ~ '^[0-9a-f]{64}$'),
    operation_id uuid UNIQUE,fingerprint varchar(64),created_at timestamptz NOT NULL,replay_until timestamptz NOT NULL,
    PRIMARY KEY(actor_id,key_digest)
);
CREATE TABLE laslog.work_changes(
    event_id uuid PRIMARY KEY,work_id uuid NOT NULL,owner_type varchar(16) NOT NULL CHECK(owner_type IN('PERSONAL','PROJECT')),
    owner_id uuid NOT NULL,actor_id uuid,action varchar(64) NOT NULL,target_id uuid,outcome varchar(16) NOT NULL,
    reason text,state_before varchar(16),state_after varchar(16),work_version bigint,files_version bigint,
    occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL
);
CREATE INDEX work_audit_keyset ON laslog.work_changes(work_id,occurred_at DESC,event_id DESC);
CREATE TRIGGER work_changes_append_only BEFORE UPDATE OR DELETE ON laslog.work_changes FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
ALTER TABLE laslog.project_administrator_capabilities DROP CONSTRAINT project_administrator_capabilities_capability_check;
ALTER TABLE laslog.project_administrator_capabilities ADD CONSTRAINT project_administrator_capabilities_capability_check CHECK(capability IN(
    'project.member.manage','project.role_assignment.manage','project.profile.update',
    'project.work.create','project.work.edit','project.work.publish','project.work.archive','project.work.attribution.manage','project.work.draft.delete'));
ALTER TABLE laslog.project_role_capabilities ADD CONSTRAINT project_ordinary_work_capabilities CHECK(capability IN(
    'project.work.create','project.work.edit','project.work.publish','project.work.archive','project.work.attribution.manage','project.work.draft.delete'));
INSERT INTO laslog.visitor_resource_domains(scope_type) VALUES('WORK');
