-- Restricted access has its own exact attempted evidence identity, including denied lookups.
ALTER TABLE laslog.poll_investigation_access ALTER COLUMN actor_id DROP NOT NULL;
ALTER TABLE laslog.poll_investigation_access ALTER COLUMN poll_id DROP NOT NULL;
ALTER TABLE laslog.poll_investigation_access ALTER COLUMN subject_id DROP NOT NULL;
ALTER TABLE laslog.poll_investigation_access ALTER COLUMN reason DROP NOT NULL;
ALTER TABLE laslog.poll_investigation_access ADD COLUMN actor_issuer text;
ALTER TABLE laslog.poll_investigation_access ADD COLUMN actor_subject uuid;
CREATE TABLE laslog.announcement_investigation_access(
 event_id uuid PRIMARY KEY,announcement_id uuid NOT NULL,revision_id uuid NOT NULL,file_id uuid,actor_id uuid,
 actor_issuer text NOT NULL,actor_subject uuid NOT NULL,reason text,outcome varchar(16) NOT NULL CHECK(outcome IN('SUCCEEDED','DENIED','UNAVAILABLE')),
 occurred_at timestamptz NOT NULL,retain_until timestamptz NOT NULL
);
CREATE INDEX announcement_investigation_retention ON laslog.announcement_investigation_access(retain_until,event_id);
CREATE INDEX poll_investigation_retention ON laslog.poll_investigation_access(retain_until,event_id);
CREATE INDEX poll_history_retention ON laslog.poll_ballots(history_until,ballot_id) WHERE history_until IS NOT NULL;
CREATE INDEX poll_association_retention ON laslog.poll_ballots(association_until,ballot_id) WHERE association_until IS NOT NULL;
CREATE INDEX poll_deadline_due ON laslog.polls(deadline,poll_id) WHERE state='OPEN';
CREATE INDEX poll_changes_retention ON laslog.poll_changes(retain_until,event_id);
CREATE INDEX poll_operations_retention ON laslog.poll_operations(retain_until,operation_id);
CREATE TABLE laslog.poll_lifecycle_context(transaction_id bigint NOT NULL,kind text NOT NULL,record_id uuid NOT NULL,PRIMARY KEY(transaction_id,kind,record_id));
CREATE TABLE laslog.poll_deidentified_audit_ballots(ballot_id uuid PRIMARY KEY,poll_id uuid NOT NULL REFERENCES laslog.polls(poll_id),state varchar(16) NOT NULL CHECK(state IN('CURRENT','SUPERSEDED','WITHDRAWN')),abstention boolean NOT NULL,retain_until timestamptz NOT NULL,UNIQUE(poll_id,ballot_id));
CREATE TABLE laslog.poll_deidentified_audit_choices(ballot_id uuid NOT NULL,poll_id uuid NOT NULL,option_id uuid NOT NULL,PRIMARY KEY(ballot_id,option_id),FOREIGN KEY(poll_id,ballot_id) REFERENCES laslog.poll_deidentified_audit_ballots(poll_id,ballot_id),FOREIGN KEY(poll_id,option_id) REFERENCES laslog.poll_options(poll_id,option_id));
REVOKE ALL ON laslog.poll_lifecycle_context FROM PUBLIC;

CREATE FUNCTION laslog.poll_hard_cutoff(root uuid) RETURNS timestamptz LANGUAGE sql STABLE AS $$
 SELECT ((closed_at AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC' FROM laslog.polls WHERE poll_id=root AND privacy='PROTECTED' AND closed_at IS NOT NULL
$$;
CREATE OR REPLACE FUNCTION laslog.anchor_poll_ballots(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE row laslog.polls;at_time timestamptz;cutoff timestamptz;changed integer;
BEGIN
 SELECT * INTO row FROM laslog.polls WHERE poll_id=root FOR UPDATE;
 at_time:=CASE WHEN row.state='CANCELLED' THEN row.cancelled_at ELSE row.closed_at END;
 IF at_time IS NULL OR row.state NOT IN('CLOSED','CANCELLED') THEN RAISE EXCEPTION 'Terminal poll anchor required';END IF;
 cutoff:=((at_time AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC';
 INSERT INTO laslog.poll_lifecycle_context VALUES(txid_current(),'ANCHOR',root) ON CONFLICT DO NOTHING;
 UPDATE laslog.poll_ballots SET history_until=CASE WHEN row.state='CANCELLED' THEN cutoff WHEN state<>'CURRENT' THEN at_time+interval '2160 hours' ELSE NULL END,
 association_until=CASE WHEN row.privacy='PROTECTED' AND state='CURRENT' THEN COALESCE(laslog.poll_hard_cutoff(root),cutoff) ELSE NULL END WHERE poll_id=root;
 GET DIAGNOSTICS changed=ROW_COUNT;
 DELETE FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='ANCHOR' AND record_id=root;RETURN changed;
END;$$;

CREATE OR REPLACE FUNCTION laslog.poll_contract_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' THEN
  IF EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) THEN RETURN OLD;END IF;
  RAISE EXCEPTION 'Published poll has no independent deletion operation';
 END IF;
 IF OLD.ever_opened AND (to_jsonb(NEW)-ARRAY['state','archived','version','deadline','closed_at','cancelled_at','cancellation_reason','cancelled_by','updated_at']) IS DISTINCT FROM(to_jsonb(OLD)-ARRAY['state','archived','version','deadline','closed_at','cancelled_at','cancellation_reason','cancelled_by','updated_at']) THEN RAISE EXCEPTION 'Opened poll contract is immutable';END IF;
 IF OLD.ever_opened AND NOT NEW.ever_opened OR OLD.closed_at IS NOT NULL AND NEW.closed_at IS DISTINCT FROM OLD.closed_at OR OLD.cancelled_at IS NOT NULL AND NEW.cancelled_at IS DISTINCT FROM OLD.cancelled_at THEN RAISE EXCEPTION 'Poll terminal anchor is immutable';END IF;
 IF OLD.state IN('CLOSED','CANCELLED') AND NEW.state<>OLD.state AND NEW.state<>'CANCELLED' THEN RAISE EXCEPTION 'Terminal poll cannot reopen';END IF;
 IF OLD.state='CANCELLED' AND NEW.state<>'CANCELLED' THEN RAISE EXCEPTION 'Cancelled poll is irreversible';END IF;
 IF OLD.state='OPEN' AND NEW.state NOT IN('OPEN','CLOSED','CANCELLED') OR OLD.state='DRAFT' AND NEW.state NOT IN('DRAFT','OPEN') THEN RAISE EXCEPTION 'Invalid poll transition';END IF;
 RETURN NEW;
END;$$;
CREATE TRIGGER poll_delete_guard BEFORE DELETE ON laslog.polls FOR EACH ROW EXECUTE FUNCTION laslog.poll_contract_guard();
CREATE FUNCTION laslog.poll_option_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=COALESCE(NEW.poll_id,OLD.poll_id) AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=COALESCE(NEW.poll_id,OLD.poll_id)) THEN RAISE EXCEPTION 'Opened poll options are immutable';END IF;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
CREATE TRIGGER poll_options_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_options FOR EACH ROW EXECUTE FUNCTION laslog.poll_option_guard();
CREATE FUNCTION laslog.poll_ballot_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE root uuid:=COALESCE(NEW.poll_id,OLD.poll_id);row laslog.polls;
BEGIN
 IF TG_OP='DELETE' THEN
  IF EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root) OR EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='BALLOT_DELETE' AND record_id=OLD.ballot_id) THEN RETURN OLD;END IF;
  RAISE EXCEPTION 'Ballot deletion requires governed expiry';
 END IF;
 SELECT * INTO row FROM laslog.polls WHERE poll_id=root FOR UPDATE;
 IF TG_OP='INSERT' THEN
  IF row.state<>'OPEN' OR NEW.state<>'CURRENT' OR NEW.principal_id IS NULL OR NEW.ended_at IS NOT NULL OR NEW.history_until IS NOT NULL OR NEW.association_until IS NOT NULL OR row.deadline IS NOT NULL AND NEW.accepted_at>=row.deadline THEN RAISE EXCEPTION 'Only an effective open poll accepts a ballot';END IF;RETURN NEW;
 END IF;
 IF EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='ANCHOR' AND record_id=root) AND (to_jsonb(NEW)-ARRAY['history_until','association_until'])=(to_jsonb(OLD)-ARRAY['history_until','association_until']) THEN RETURN NEW;END IF;
 IF row.state='OPEN' AND OLD.state='CURRENT' AND NEW.state IN('SUPERSEDED','WITHDRAWN') AND NEW.ended_at IS NOT NULL AND (row.deadline IS NULL OR NEW.ended_at<row.deadline) AND (to_jsonb(NEW)-ARRAY['state','ended_at'])=(to_jsonb(OLD)-ARRAY['state','ended_at']) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Accepted ballot is immutable';
END;$$;
CREATE TRIGGER poll_ballots_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_ballots FOR EACH ROW EXECUTE FUNCTION laslog.poll_ballot_guard();
CREATE FUNCTION laslog.poll_choice_guard() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE root uuid:=COALESCE(NEW.poll_id,OLD.poll_id);ballot uuid:=COALESCE(NEW.ballot_id,OLD.ballot_id);
BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root) OR EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='BALLOT_DELETE' AND record_id=ballot)) THEN RETURN OLD;END IF;
 IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM laslog.poll_ballots b JOIN laslog.polls p USING(poll_id) WHERE b.ballot_id=ballot AND b.poll_id=root AND b.state='CURRENT' AND p.state='OPEN' AND b.xmin::text::bigint=txid_current()%4294967296) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Accepted ballot choices are immutable';
END;$$;
CREATE TRIGGER poll_choices_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_ballot_choices FOR EACH ROW EXECUTE FUNCTION laslog.poll_choice_guard();
CREATE FUNCTION laslog.poll_deidentified_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=NEW.poll_id) THEN RETURN NEW;END IF;
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) OR EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='CANCEL_EXPIRE' AND record_id=OLD.poll_id)) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Deidentified selections are immutable';
END;$$;
CREATE TRIGGER poll_deidentified_ballots_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_deidentified_ballots FOR EACH ROW EXECUTE FUNCTION laslog.poll_deidentified_guard();
CREATE TRIGGER poll_deidentified_choices_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_deidentified_choices FOR EACH ROW EXECUTE FUNCTION laslog.poll_deidentified_guard();

-- The hard boundary removes link fields, not a recently created access audit event.
CREATE OR REPLACE FUNCTION laslog.poll_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.event_id) OR EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND TG_TABLE_NAME='poll_investigation_access' AND NEW.poll_id IS NULL AND NEW.subject_id IS NULL AND NEW.reason IS NULL AND (to_jsonb(NEW)-ARRAY['poll_id','subject_id','reason'])=(to_jsonb(OLD)-ARRAY['poll_id','subject_id','reason']) AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='ACCESS_UNLINK' AND record_id=OLD.event_id) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Immutable poll evidence';
END;$$;
CREATE FUNCTION laslog.announcement_investigation_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.event_id) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Immutable announcement investigation evidence';
END;$$;
CREATE TRIGGER announcement_investigation_immutable BEFORE UPDATE OR DELETE ON laslog.announcement_investigation_access FOR EACH ROW EXECUTE FUNCTION laslog.announcement_investigation_guard();
CREATE FUNCTION laslog.poll_platform_audit_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND laslog.retention_delete_allowed(to_jsonb(OLD)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND OLD.action='POLL_PROTECTED_INVESTIGATED' AND NEW.target_id IS NULL AND NEW.before_relationship IS NULL AND NEW.after_relationship IS NULL AND (to_jsonb(NEW)-ARRAY['target_id','before_relationship','after_relationship'])=(to_jsonb(OLD)-ARRAY['target_id','before_relationship','after_relationship']) AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='ACCESS_UNLINK' AND record_id=OLD.event_id) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Platform audit is append-only';
END;$$;
DROP TRIGGER platform_audit_append_only ON laslog.platform_audit_events;
CREATE TRIGGER platform_audit_append_only BEFORE UPDATE OR DELETE ON laslog.platform_audit_events FOR EACH ROW EXECUTE FUNCTION laslog.poll_platform_audit_guard();

CREATE OR REPLACE FUNCTION laslog.purge_poll_retention(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[];root uuid;old_ballot uuid;replacement uuid;changed integer;total integer:=0;
BEGIN
 IF at_time IS NULL OR batch<1 OR batch>100 THEN RAISE EXCEPTION 'Invalid poll retention batch';END IF;
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 -- Old versions have no result role. A cancelled poll's evidence has its own two-year deadline.
 SELECT array_agg(ballot_id) INTO ids FROM(SELECT ballot_id FROM laslog.poll_ballots WHERE history_until<=at_time ORDER BY history_until,ballot_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_lifecycle_context SELECT txid_current(),'BALLOT_DELETE',id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.poll_ballot_choices WHERE ballot_id=ANY(ids);DELETE FROM laslog.poll_ballots WHERE ballot_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 -- One exact poll is atomic: no partial aggregate or reconnectable surviving map between batches.
 FOR root IN SELECT poll_id FROM laslog.polls p WHERE laslog.poll_hard_cutoff(p.poll_id)<=at_time AND (EXISTS(SELECT 1 FROM laslog.poll_ballots b WHERE b.poll_id=p.poll_id AND b.state='CURRENT') OR EXISTS(SELECT 1 FROM laslog.poll_investigation_access a WHERE a.poll_id=p.poll_id)) ORDER BY poll_id LIMIT batch FOR UPDATE LOOP
  INSERT INTO laslog.poll_lifecycle_context VALUES(txid_current(),'DEIDENTIFY',root) ON CONFLICT DO NOTHING;
  INSERT INTO laslog.poll_lifecycle_context SELECT txid_current(),'ACCESS_UNLINK',event_id FROM laslog.poll_investigation_access WHERE poll_id=root ON CONFLICT DO NOTHING;
  UPDATE laslog.platform_audit_events SET target_id=NULL,before_relationship=NULL,after_relationship=NULL WHERE event_id IN(SELECT event_id FROM laslog.poll_investigation_access WHERE poll_id=root);
  UPDATE laslog.poll_investigation_access SET poll_id=NULL,subject_id=NULL,reason=NULL WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
  -- Vote event IDs/receipt times can otherwise reconnect UUIDv7 ballots; purge them with all notification custody.
  INSERT INTO laslog.retention_purge_context VALUES(txid_current(),at_time) ON CONFLICT(transaction_id) DO UPDATE SET cutoff_at=EXCLUDED.cutoff_at;
  SELECT array_agg(event_id) INTO ids FROM laslog.platform_audit_events WHERE target_id=root AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until<=at_time;
  DELETE FROM laslog.platform_notifications WHERE event_id=ANY(ids);DELETE FROM laslog.platform_notification_outbox WHERE event_id=ANY(ids);
  DELETE FROM laslog.platform_audit_events WHERE event_id=ANY(ids);
  INSERT INTO laslog.poll_retention_context SELECT txid_current(),event_id FROM laslog.poll_changes WHERE poll_id=root AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') ON CONFLICT DO NOTHING;
  DELETE FROM laslog.poll_changes WHERE poll_id=root AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN');
  UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.poll_operations WHERE poll_id=root AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN'));
  DELETE FROM laslog.poll_operations WHERE poll_id=root AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN');
  FOR old_ballot IN SELECT ballot_id FROM laslog.poll_ballots WHERE poll_id=root AND state='CURRENT' ORDER BY gen_random_uuid() FOR UPDATE LOOP
   INSERT INTO laslog.poll_lifecycle_context VALUES(txid_current(),'BALLOT_DELETE',old_ballot) ON CONFLICT DO NOTHING;
   IF EXISTS(SELECT 1 FROM laslog.poll_ballots b JOIN laslog.polls p USING(poll_id) WHERE b.ballot_id=old_ballot AND b.state='CURRENT' AND p.state='CLOSED') THEN
    replacement:=gen_random_uuid();
    INSERT INTO laslog.poll_deidentified_ballots SELECT replacement,poll_id,abstention FROM laslog.poll_ballots WHERE ballot_id=old_ballot;
    INSERT INTO laslog.poll_deidentified_choices SELECT replacement,poll_id,option_id FROM laslog.poll_ballot_choices WHERE ballot_id=old_ballot;
   ELSIF EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=root AND state='CANCELLED') THEN
    replacement:=gen_random_uuid();
    INSERT INTO laslog.poll_deidentified_audit_ballots SELECT replacement,b.poll_id,b.state,b.abstention,b.history_until FROM laslog.poll_ballots b WHERE b.ballot_id=old_ballot;
    INSERT INTO laslog.poll_deidentified_audit_choices SELECT replacement,poll_id,option_id FROM laslog.poll_ballot_choices WHERE ballot_id=old_ballot;
   END IF;
   DELETE FROM laslog.poll_ballot_choices WHERE ballot_id=old_ballot;DELETE FROM laslog.poll_ballots WHERE ballot_id=old_ballot;total:=total+1;
  END LOOP;
  DELETE FROM laslog.retention_purge_context WHERE transaction_id=txid_current();
 END LOOP;
 FOR root IN SELECT poll_id FROM laslog.polls p WHERE state='CANCELLED' AND ((cancelled_at AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC'<=at_time AND (EXISTS(SELECT 1 FROM laslog.poll_deidentified_ballots b WHERE b.poll_id=p.poll_id) OR EXISTS(SELECT 1 FROM laslog.poll_deidentified_audit_ballots b WHERE b.poll_id=p.poll_id)) ORDER BY poll_id LIMIT batch FOR UPDATE LOOP
  INSERT INTO laslog.poll_lifecycle_context VALUES(txid_current(),'CANCEL_EXPIRE',root) ON CONFLICT DO NOTHING;
  DELETE FROM laslog.poll_deidentified_choices WHERE poll_id=root;DELETE FROM laslog.poll_deidentified_ballots WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
  DELETE FROM laslog.poll_deidentified_audit_choices WHERE poll_id=root;DELETE FROM laslog.poll_deidentified_audit_ballots WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 END LOOP;
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.poll_changes WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.poll_changes WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.poll_investigation_access WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.poll_investigation_access WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.announcement_investigation_access WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.announcement_investigation_access WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(operation_id) INTO ids FROM(SELECT operation_id FROM laslog.poll_operations WHERE retain_until<=at_time ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id=ANY(ids);DELETE FROM laslog.poll_operations WHERE operation_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 UPDATE laslog.poll_operation_keys SET fingerprint=NULL WHERE (actor_id,key_digest) IN(SELECT actor_id,key_digest FROM laslog.poll_operation_keys WHERE fingerprint IS NOT NULL AND replay_until<=at_time ORDER BY replay_until,actor_id,key_digest LIMIT batch);
 DELETE FROM laslog.poll_retention_context WHERE transaction_id=txid_current();DELETE FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current();RETURN total;
END;$$;

CREATE OR REPLACE FUNCTION laslog.reject_scoped_root_purge_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (laslog.project_purge_allowed(to_jsonb(OLD)) OR laslog.server_purge_allowed(to_jsonb(OLD)) OR laslog.work_purge_allowed(to_jsonb(OLD)) OR EXISTS(SELECT 1 FROM laslog.announcement_purge_context c WHERE c.transaction_id=txid_current() AND ((to_jsonb(OLD)->>'scope_type'='ANNOUNCEMENT' AND to_jsonb(OLD)->>'scope_id'=c.announcement_id::text) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=to_jsonb(OLD)->>'assignment_id' AND a.scope_type='ANNOUNCEMENT' AND a.scope_id=c.announcement_id))) OR EXISTS(SELECT 1 FROM laslog.poll_purge_context c WHERE c.transaction_id=txid_current() AND ((to_jsonb(OLD)->>'scope_type'='POLL' AND to_jsonb(OLD)->>'scope_id'=c.poll_id::text) OR EXISTS(SELECT 1 FROM laslog.visitor_access_assignments a WHERE a.assignment_id::text=to_jsonb(OLD)->>'assignment_id' AND a.scope_type='POLL' AND a.scope_id=c.poll_id)))) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Scoped evidence is immutable outside verified root deletion';
END;$$;
CREATE FUNCTION laslog.delete_poll_draft(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ DECLARE changed integer;BEGIN
 PERFORM poll_id FROM laslog.polls WHERE poll_id=root AND state='DRAFT' AND NOT ever_opened AND NOT EXISTS(SELECT 1 FROM laslog.poll_ballots WHERE poll_id=root) FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Only a never-opened ballot-free draft can be deleted';END IF;
 INSERT INTO laslog.poll_purge_context VALUES(txid_current(),root);
 INSERT INTO laslog.content_file_deletions(store_id,file_id,expected_size,expected_sha256,created_at,retry_at) SELECT store_id,file_id,size,sha256,clock_timestamp(),clock_timestamp() FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root ON CONFLICT(store_id,file_id) DO NOTHING;
 DELETE FROM laslog.poll_files WHERE poll_id=root;DELETE FROM laslog.content_files WHERE owner_kind='POLL' AND owner_id=root;DELETE FROM laslog.poll_options WHERE poll_id=root;
 DELETE FROM laslog.polls WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;
 DELETE FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=root;RETURN changed;
END;$$;
REVOKE ALL ON FUNCTION laslog.delete_poll_draft(uuid) FROM PUBLIC;
CREATE FUNCTION laslog.poll_operation_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) OR EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.operation_id) OR EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=OLD.poll_id) AND OLD.action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN')) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Immutable poll operation receipt';
END;$$;
CREATE TRIGGER poll_operations_immutable BEFORE UPDATE OR DELETE ON laslog.poll_operations FOR EACH ROW EXECUTE FUNCTION laslog.poll_operation_guard();
CREATE FUNCTION laslog.poll_key_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='UPDATE' AND NEW.actor_id=OLD.actor_id AND NEW.key_digest=OLD.key_digest AND NEW.replay_until=OLD.replay_until AND (NEW.operation_id IS NOT DISTINCT FROM OLD.operation_id OR NEW.operation_id IS NULL) AND (NEW.fingerprint IS NOT DISTINCT FROM OLD.fingerprint OR NEW.fingerprint IS NULL) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Poll idempotency keys cannot be reused';
END;$$;
CREATE TRIGGER poll_keys_nonreuse BEFORE UPDATE OR DELETE ON laslog.poll_operation_keys FOR EACH ROW EXECUTE FUNCTION laslog.poll_key_guard();
CREATE FUNCTION laslog.poll_expired_access_insert() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF laslog.poll_hard_cutoff(NEW.poll_id)<=NEW.occurred_at THEN NEW.poll_id:=NULL;NEW.subject_id:=NULL;NEW.reason:=NULL;END IF;RETURN NEW;
END;$$;
CREATE TRIGGER poll_expired_access_unlinked BEFORE INSERT ON laslog.poll_investigation_access FOR EACH ROW EXECUTE FUNCTION laslog.poll_expired_access_insert();
CREATE FUNCTION laslog.poll_expired_platform_insert() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.action='POLL_PROTECTED_INVESTIGATED' AND EXISTS(SELECT 1 FROM laslog.poll_investigation_access WHERE event_id=NEW.event_id AND poll_id IS NULL) THEN NEW.target_id:=NULL;NEW.before_relationship:=NULL;NEW.after_relationship:=NULL;END IF;RETURN NEW;
END;$$;
CREATE TRIGGER poll_expired_platform_unlinked BEFORE INSERT ON laslog.platform_audit_events FOR EACH ROW EXECUTE FUNCTION laslog.poll_expired_platform_insert();
ALTER TABLE laslog.poll_ballots ADD CONSTRAINT poll_ballot_identity UNIQUE(poll_id,ballot_id);
ALTER TABLE laslog.poll_ballot_choices ADD CONSTRAINT poll_choices_owner FOREIGN KEY(poll_id,ballot_id) REFERENCES laslog.poll_ballots(poll_id,ballot_id);
ALTER TABLE laslog.poll_deidentified_ballots ADD CONSTRAINT poll_deidentified_identity UNIQUE(poll_id,ballot_id);
ALTER TABLE laslog.poll_deidentified_choices ADD CONSTRAINT poll_deidentified_choices_owner FOREIGN KEY(poll_id,ballot_id) REFERENCES laslog.poll_deidentified_ballots(poll_id,ballot_id);
CREATE TRIGGER poll_deidentified_audit_ballots_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_deidentified_audit_ballots FOR EACH ROW EXECUTE FUNCTION laslog.poll_deidentified_guard();
CREATE TRIGGER poll_deidentified_audit_choices_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_deidentified_audit_choices FOR EACH ROW EXECUTE FUNCTION laslog.poll_deidentified_guard();
