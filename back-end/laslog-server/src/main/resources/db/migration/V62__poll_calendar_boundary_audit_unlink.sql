-- Calendar-year addition around leap-day closure can leave a pre-close event unexpired at hard cutoff.
ALTER TABLE laslog.poll_changes ALTER COLUMN poll_id DROP NOT NULL;
ALTER TABLE laslog.poll_operations ALTER COLUMN poll_id DROP NOT NULL;
CREATE FUNCTION laslog.unlink_poll_calendar_boundary() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE cutoff timestamptz:=laslog.poll_hard_cutoff(NEW.record_id);
BEGIN
 INSERT INTO laslog.poll_lifecycle_context SELECT txid_current(),'BALLOT_AUDIT_UNLINK',event_id FROM laslog.platform_audit_events WHERE target_id=NEW.record_id AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until>cutoff ON CONFLICT DO NOTHING;
 UPDATE laslog.platform_audit_events SET target_id=NULL,before_relationship=NULL,after_relationship=NULL WHERE target_id=NEW.record_id AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until>cutoff;
 DELETE FROM laslog.platform_notifications WHERE event_id IN(SELECT record_id FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='BALLOT_AUDIT_UNLINK');
 DELETE FROM laslog.platform_notification_outbox WHERE event_id IN(SELECT record_id FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='BALLOT_AUDIT_UNLINK');
 UPDATE laslog.poll_changes SET poll_id=NULL,reason=NULL WHERE poll_id=NEW.record_id AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until>cutoff;
 UPDATE laslog.poll_operation_keys SET fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.poll_operations WHERE poll_id=NEW.record_id AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until>cutoff);
 UPDATE laslog.poll_operations SET poll_id=NULL WHERE poll_id=NEW.record_id AND action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND retain_until>cutoff;
 RETURN NEW;
END;$$;
CREATE TRIGGER poll_calendar_boundary_unlink AFTER INSERT ON laslog.poll_lifecycle_context FOR EACH ROW WHEN(NEW.kind='DEIDENTIFY') EXECUTE FUNCTION laslog.unlink_poll_calendar_boundary();
CREATE OR REPLACE FUNCTION laslog.poll_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.event_id) OR EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' THEN
  IF TG_TABLE_NAME='poll_investigation_access' THEN
   IF NEW.poll_id IS NULL AND NEW.subject_id IS NULL AND NEW.reason IS NULL AND (to_jsonb(NEW)-ARRAY['poll_id','subject_id','reason'])=(to_jsonb(OLD)-ARRAY['poll_id','subject_id','reason']) AND laslog.poll_access_unlink_allowed(OLD.event_id,OLD.poll_id) THEN RETURN NEW;END IF;
  ELSIF TG_TABLE_NAME='poll_changes' THEN
   IF OLD.action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND NEW.poll_id IS NULL AND NEW.reason IS NULL AND (to_jsonb(NEW)-ARRAY['poll_id','reason'])=(to_jsonb(OLD)-ARRAY['poll_id','reason']) AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=OLD.poll_id) THEN RETURN NEW;END IF;
  END IF;
 END IF;
 RAISE EXCEPTION 'Immutable poll evidence';
END;$$;
CREATE OR REPLACE FUNCTION laslog.poll_platform_audit_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND laslog.retention_delete_allowed(to_jsonb(OLD)) THEN RETURN OLD;END IF;
 IF TG_OP='UPDATE' AND NEW.target_id IS NULL AND NEW.before_relationship IS NULL AND NEW.after_relationship IS NULL AND (to_jsonb(NEW)-ARRAY['target_id','before_relationship','after_relationship'])=(to_jsonb(OLD)-ARRAY['target_id','before_relationship','after_relationship']) AND ((OLD.action='POLL_PROTECTED_INVESTIGATED' AND laslog.poll_access_unlink_allowed(OLD.event_id,OLD.target_id)) OR (OLD.action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='BALLOT_AUDIT_UNLINK' AND record_id=OLD.event_id) AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=OLD.target_id))) THEN RETURN NEW;END IF;
 RAISE EXCEPTION 'Platform audit is append-only';
END;$$;
CREATE OR REPLACE FUNCTION laslog.poll_operation_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='UPDATE' AND NEW.poll_id IS NULL AND OLD.action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN') AND (to_jsonb(NEW)-'poll_id')=(to_jsonb(OLD)-'poll_id') AND EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=OLD.poll_id) THEN RETURN NEW;END IF;
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) OR EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.operation_id) OR EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=OLD.poll_id) AND OLD.action IN('POLL_BALLOT_SUBMITTED','POLL_BALLOT_WITHDRAWN')) THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Immutable poll operation receipt';
END;$$;
