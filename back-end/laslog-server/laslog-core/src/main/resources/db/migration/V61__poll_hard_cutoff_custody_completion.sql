-- Participant-only notices can otherwise preserve an identity/time chain indefinitely while pending.
-- The original management audit remains immutable; only expired association custody is removed.
CREATE FUNCTION laslog.unlink_poll_notice_custody(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE changed integer;total integer:=0;
BEGIN
 IF NOT EXISTS(SELECT 1 FROM laslog.poll_lifecycle_context WHERE transaction_id=txid_current() AND kind='DEIDENTIFY' AND record_id=root) THEN RAISE EXCEPTION 'Exact protected hard-cutoff context required';END IF;
 DELETE FROM laslog.platform_notifications WHERE event_id IN(SELECT event_id FROM laslog.platform_audit_events WHERE target_id=root AND action IN('POLL_CLOSE','POLL_EXTEND','POLL_DEADLINE_CLOSED'));
 GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 DELETE FROM laslog.platform_notification_outbox WHERE event_id IN(SELECT event_id FROM laslog.platform_audit_events WHERE target_id=root AND action IN('POLL_CLOSE','POLL_EXTEND','POLL_DEADLINE_CLOSED'));
 GET DIAGNOSTICS changed=ROW_COUNT;RETURN total+changed;
END;$$;
CREATE FUNCTION laslog.poll_hard_notice_unlink() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 PERFORM laslog.unlink_poll_notice_custody(NEW.record_id);RETURN NEW;
END;$$;
CREATE TRIGGER poll_hard_notice_unlink AFTER INSERT ON laslog.poll_lifecycle_context FOR EACH ROW WHEN(NEW.kind='DEIDENTIFY') EXECUTE FUNCTION laslog.poll_hard_notice_unlink();
REVOKE ALL ON FUNCTION laslog.unlink_poll_notice_custody(uuid) FROM PUBLIC;
CREATE OR REPLACE FUNCTION laslog.poll_file_contract_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP<>'INSERT' AND EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=OLD.poll_id AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) THEN RAISE EXCEPTION 'Opened poll attachment set is immutable';END IF;
 IF TG_OP<>'DELETE' AND EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=NEW.poll_id AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=NEW.poll_id) THEN RAISE EXCEPTION 'Opened poll attachment set is immutable';END IF;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
CREATE OR REPLACE FUNCTION laslog.poll_option_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP<>'INSERT' AND EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=OLD.poll_id AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id) THEN RAISE EXCEPTION 'Opened poll options are immutable';END IF;
 IF TG_OP<>'DELETE' AND EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=NEW.poll_id AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=NEW.poll_id) THEN RAISE EXCEPTION 'Opened poll options are immutable';END IF;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
