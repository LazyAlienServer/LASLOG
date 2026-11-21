CREATE TABLE laslog.poll_deidentified_ballots(ballot_id uuid PRIMARY KEY,poll_id uuid NOT NULL REFERENCES laslog.polls(poll_id),abstention boolean NOT NULL);
CREATE TABLE laslog.poll_deidentified_choices(ballot_id uuid NOT NULL REFERENCES laslog.poll_deidentified_ballots(ballot_id),poll_id uuid NOT NULL,option_id uuid NOT NULL,PRIMARY KEY(ballot_id,option_id),FOREIGN KEY(poll_id,option_id) REFERENCES laslog.poll_options(poll_id,option_id));
CREATE FUNCTION laslog.anchor_poll_ballots(root uuid) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE row laslog.polls;at_time timestamptz;cutoff timestamptz;changed integer;
BEGIN
 SELECT * INTO row FROM laslog.polls WHERE poll_id=root FOR UPDATE;
 at_time:=CASE WHEN row.state='CANCELLED' THEN row.cancelled_at ELSE row.closed_at END;
 IF at_time IS NULL THEN RAISE EXCEPTION 'Terminal poll anchor required';END IF;
 cutoff:=((at_time AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC';
 UPDATE laslog.poll_ballots SET history_until=CASE WHEN row.state='CANCELLED' THEN cutoff WHEN state<>'CURRENT' THEN at_time+interval '90 days' ELSE NULL END,
 association_until=CASE WHEN row.privacy='PROTECTED' AND state='CURRENT' THEN cutoff ELSE NULL END WHERE poll_id=root;GET DIAGNOSTICS changed=ROW_COUNT;RETURN changed;
END;$$;
CREATE FUNCTION laslog.purge_poll_retention(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE ids uuid[];roots uuid[];root uuid;changed integer;total integer:=0;
BEGIN
 IF at_time IS NULL OR batch<1 OR batch>100 THEN RAISE EXCEPTION 'Invalid poll retention batch';END IF;
 PERFORM singleton FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 SELECT array_agg(ballot_id) INTO ids FROM(SELECT ballot_id FROM laslog.poll_ballots WHERE history_until<=at_time ORDER BY history_until,ballot_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 DELETE FROM laslog.poll_ballot_choices WHERE ballot_id=ANY(ids);DELETE FROM laslog.poll_ballots WHERE ballot_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(ballot_id),array_agg(DISTINCT poll_id) INTO ids,roots FROM(SELECT ballot_id,poll_id FROM laslog.poll_ballots WHERE association_until<=at_time AND principal_id IS NOT NULL ORDER BY association_until,ballot_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 -- Before unlinking selections, destroy every actor/time receipt/audit join for these protected polls.
 FOR root IN SELECT unnest(roots) LOOP
  INSERT INTO laslog.poll_retention_context SELECT txid_current(),event_id FROM laslog.poll_changes WHERE poll_id=root AND retain_until<=at_time ON CONFLICT DO NOTHING;
  DELETE FROM laslog.poll_changes WHERE poll_id=root AND retain_until<=at_time;
  UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id IN(SELECT operation_id FROM laslog.poll_operations WHERE poll_id=root AND retain_until<=at_time);
  DELETE FROM laslog.poll_operations WHERE poll_id=root AND retain_until<=at_time;
 END LOOP;
 FOR root IN SELECT unnest(ids) LOOP
  DECLARE replacement uuid:=gen_random_uuid();BEGIN
   INSERT INTO laslog.poll_deidentified_ballots SELECT replacement,poll_id,abstention FROM laslog.poll_ballots WHERE ballot_id=root;
   INSERT INTO laslog.poll_deidentified_choices SELECT replacement,poll_id,option_id FROM laslog.poll_ballot_choices WHERE ballot_id=root;
   DELETE FROM laslog.poll_ballot_choices WHERE ballot_id=root;DELETE FROM laslog.poll_ballots WHERE ballot_id=root;total:=total+1;
  END;
 END LOOP;
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.poll_changes WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.poll_changes WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(event_id) INTO ids FROM(SELECT event_id FROM laslog.poll_investigation_access WHERE retain_until<=at_time ORDER BY retain_until,event_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 INSERT INTO laslog.poll_retention_context SELECT txid_current(),id FROM unnest(ids) id ON CONFLICT DO NOTHING;
 DELETE FROM laslog.poll_investigation_access WHERE event_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 SELECT array_agg(operation_id) INTO ids FROM(SELECT operation_id FROM laslog.poll_operations WHERE retain_until<=at_time ORDER BY retain_until,operation_id LIMIT batch FOR UPDATE SKIP LOCKED) selected;
 UPDATE laslog.poll_operation_keys SET operation_id=NULL,fingerprint=NULL WHERE operation_id=ANY(ids);DELETE FROM laslog.poll_operations WHERE operation_id=ANY(ids);GET DIAGNOSTICS changed=ROW_COUNT;total:=total+changed;
 UPDATE laslog.poll_operation_keys SET fingerprint=NULL WHERE (actor_id,key_digest) IN(SELECT actor_id,key_digest FROM laslog.poll_operation_keys WHERE fingerprint IS NOT NULL AND replay_until<=at_time ORDER BY replay_until,actor_id,key_digest LIMIT batch);
 DELETE FROM laslog.poll_retention_context WHERE transaction_id=txid_current();RETURN total;
END;$$;
CREATE FUNCTION laslog.poll_evidence_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' AND (EXISTS(SELECT 1 FROM laslog.poll_retention_context WHERE transaction_id=txid_current() AND record_id=OLD.event_id) OR EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=OLD.poll_id)) THEN RETURN OLD;END IF;RAISE EXCEPTION 'Immutable poll evidence';
END;$$;
CREATE TRIGGER poll_changes_immutable BEFORE UPDATE OR DELETE ON laslog.poll_changes FOR EACH ROW EXECUTE FUNCTION laslog.poll_evidence_guard();
CREATE TRIGGER poll_investigation_immutable BEFORE UPDATE OR DELETE ON laslog.poll_investigation_access FOR EACH ROW EXECUTE FUNCTION laslog.poll_evidence_guard();
ALTER FUNCTION laslog.purge_business_text(timestamptz,integer) RENAME TO purge_business_text_v56;
CREATE FUNCTION laslog.purge_business_text(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$ BEGIN RETURN laslog.purge_business_text_v56(at_time,batch)+laslog.purge_poll_retention(at_time,batch);END;$$;
CREATE TABLE laslog.poll_files(file_id uuid PRIMARY KEY REFERENCES laslog.content_files(file_id),poll_id uuid NOT NULL REFERENCES laslog.polls(poll_id),display_name text NOT NULL,media_type varchar(32) NOT NULL,UNIQUE(poll_id,file_id));
CREATE FUNCTION laslog.poll_file_contract_guard() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF EXISTS(SELECT 1 FROM laslog.polls WHERE poll_id=COALESCE(NEW.poll_id,OLD.poll_id) AND ever_opened) AND NOT EXISTS(SELECT 1 FROM laslog.poll_purge_context WHERE transaction_id=txid_current() AND poll_id=COALESCE(NEW.poll_id,OLD.poll_id)) THEN RAISE EXCEPTION 'Opened poll attachment set is immutable';END IF;
 IF TG_OP='DELETE' THEN RETURN OLD;ELSE RETURN NEW;END IF;
END;$$;
CREATE TRIGGER poll_file_contract_immutable BEFORE INSERT OR UPDATE OR DELETE ON laslog.poll_files FOR EACH ROW EXECUTE FUNCTION laslog.poll_file_contract_guard();
