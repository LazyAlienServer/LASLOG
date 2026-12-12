ALTER TABLE laslog.content_files DROP CONSTRAINT content_files_owner_kind_check;
ALTER TABLE laslog.content_files ADD CONSTRAINT content_files_owner_kind_check CHECK(owner_kind IN('WORK','ANNOUNCEMENT','POLL'));
CREATE TABLE laslog.polls(
 poll_id uuid PRIMARY KEY,scope_kind varchar(16) NOT NULL CHECK(scope_kind IN('PLATFORM','SERVER','PROJECT')),
 server_id uuid REFERENCES laslog.managed_servers(server_id),project_id uuid REFERENCES laslog.projects(project_id),
 title text NOT NULL,description text NOT NULL,state varchar(16) NOT NULL CHECK(state IN('DRAFT','OPEN','CLOSED','CANCELLED')),
 archived boolean NOT NULL DEFAULT false,ever_opened boolean NOT NULL DEFAULT false,version bigint NOT NULL DEFAULT 0,
 privacy varchar(16) NOT NULL CHECK(privacy IN('NAMED','PROTECTED')),selection_mode varchar(24) NOT NULL CHECK(selection_mode IN('SINGLE_CHOICE','MULTIPLE_CHOICE')),
 max_selections integer NOT NULL CHECK(max_selections>0),abstention boolean NOT NULL,
 result_visibility varchar(16) NOT NULL CHECK(result_visibility IN('AFTER_CLOSE','AFTER_VOTE','LIVE')),
 outcome_type varchar(16) NOT NULL CHECK(outcome_type IN('SURVEY','DECISION')),quorum bigint CHECK(quorum>0),
 ratio_numerator bigint,ratio_denominator bigint,
 visitor_admission boolean NOT NULL,visitor_voting boolean NOT NULL,
 deadline timestamptz,opened_at timestamptz,closed_at timestamptz,cancelled_at timestamptz,cancellation_reason text,cancelled_by uuid,
 created_at timestamptz NOT NULL,updated_at timestamptz NOT NULL,
 CHECK((scope_kind='PLATFORM' AND server_id IS NULL AND project_id IS NULL) OR(scope_kind='SERVER' AND server_id IS NOT NULL AND project_id IS NULL) OR(scope_kind='PROJECT' AND project_id IS NOT NULL AND server_id IS NULL)),
 CHECK((ratio_numerator IS NULL)=(ratio_denominator IS NULL)),CHECK(ratio_denominator IS NULL OR ratio_denominator>0),CHECK(ratio_numerator IS NULL OR ratio_numerator>0 AND ratio_numerator<=ratio_denominator),
 CHECK(NOT visitor_voting OR visitor_admission),CHECK(NOT archived OR state IN('CLOSED','CANCELLED'))
);
CREATE TABLE laslog.poll_options(poll_id uuid NOT NULL REFERENCES laslog.polls(poll_id),option_id uuid NOT NULL,label text NOT NULL,position integer NOT NULL,PRIMARY KEY(poll_id,option_id),UNIQUE(poll_id,position));
CREATE TABLE laslog.poll_ballots(
 ballot_id uuid PRIMARY KEY,poll_id uuid NOT NULL REFERENCES laslog.polls(poll_id),principal_id uuid,
 state varchar(16) NOT NULL CHECK(state IN('CURRENT','SUPERSEDED','WITHDRAWN')),abstention boolean NOT NULL,
 accepted_at timestamptz NOT NULL,ended_at timestamptz,history_until timestamptz,association_until timestamptz
);
CREATE UNIQUE INDEX poll_one_current_ballot ON laslog.poll_ballots(poll_id,principal_id) WHERE state='CURRENT' AND principal_id IS NOT NULL;
CREATE TABLE laslog.poll_ballot_choices(ballot_id uuid NOT NULL REFERENCES laslog.poll_ballots(ballot_id),poll_id uuid NOT NULL,option_id uuid NOT NULL,PRIMARY KEY(ballot_id,option_id),FOREIGN KEY(poll_id,option_id) REFERENCES laslog.poll_options(poll_id,option_id));
CREATE TABLE laslog.poll_operations(operation_id uuid PRIMARY KEY,actor_id uuid NOT NULL,poll_id uuid NOT NULL,action varchar(48) NOT NULL,outcome varchar(16) NOT NULL,version bigint,accepted_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
CREATE TABLE laslog.poll_operation_keys(actor_id uuid NOT NULL,key_digest varchar(64) NOT NULL,operation_id uuid,fingerprint varchar(64),replay_until timestamptz NOT NULL,PRIMARY KEY(actor_id,key_digest));
CREATE TABLE laslog.poll_changes(event_id uuid PRIMARY KEY,poll_id uuid NOT NULL,actor_id uuid,action varchar(48) NOT NULL,reason text,occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
CREATE TABLE laslog.poll_investigation_access(event_id uuid PRIMARY KEY,poll_id uuid NOT NULL,actor_id uuid NOT NULL,subject_id uuid NOT NULL,reason text NOT NULL,outcome varchar(16) NOT NULL,occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL);
CREATE TABLE laslog.poll_retention_context(transaction_id bigint NOT NULL,record_id uuid NOT NULL,PRIMARY KEY(transaction_id,record_id));
CREATE TABLE laslog.poll_purge_context(transaction_id bigint NOT NULL,poll_id uuid NOT NULL,PRIMARY KEY(transaction_id,poll_id));
REVOKE ALL ON laslog.poll_retention_context,laslog.poll_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.poll_contract_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF OLD.ever_opened AND (to_jsonb(NEW)-ARRAY['state','archived','version','deadline','closed_at','cancelled_at','cancellation_reason','cancelled_by','updated_at']) IS DISTINCT FROM(to_jsonb(OLD)-ARRAY['state','archived','version','deadline','closed_at','cancelled_at','cancellation_reason','cancelled_by','updated_at']) THEN RAISE EXCEPTION 'Opened poll contract is immutable';END IF;
 IF OLD.state IN('CLOSED','CANCELLED') AND NEW.state<>OLD.state AND NEW.state<>'CANCELLED' THEN RAISE EXCEPTION 'Terminal poll cannot reopen';END IF;
 IF OLD.state='CANCELLED' AND NEW.state<>'CANCELLED' THEN RAISE EXCEPTION 'Cancelled poll is irreversible';END IF;RETURN NEW;
END;$$;
CREATE TRIGGER poll_contract_immutable BEFORE UPDATE ON laslog.polls FOR EACH ROW EXECUTE FUNCTION laslog.poll_contract_guard();
ALTER TABLE laslog.project_administrator_capabilities DROP CONSTRAINT project_administrator_capabilities_capability_check;
ALTER TABLE laslog.project_administrator_capabilities ADD CONSTRAINT project_administrator_capabilities_capability_check CHECK(capability IN('project.member.manage','project.role_assignment.manage','project.profile.update','project.work.create','project.work.edit','project.work.publish','project.work.archive','project.work.attribution.manage','project.work.draft.delete','project.announcement.manage','project.poll.manage'));
INSERT INTO laslog.visitor_resource_domains(scope_type) VALUES('POLL');
