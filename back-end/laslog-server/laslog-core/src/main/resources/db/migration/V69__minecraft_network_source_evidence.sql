-- Exact attempt source evidence. Original age is server-known attempt issue time, not report arrival.
CREATE TABLE laslog.minecraft_network_sources(
 attempt_id uuid PRIMARY KEY,gateway_id uuid NOT NULL,native_handle uuid NOT NULL,
 age_anchor timestamptz NOT NULL,provenance text NOT NULL CHECK(provenance IN('DIRECT','TRUSTED_PROXY')),
 authority_id varchar(64) NOT NULL,masked_source varchar(64) NOT NULL,
 key_id varchar(128),nonce bytea,ciphertext bytea,fingerprint char(64),
 CHECK((key_id IS NULL AND nonce IS NULL AND ciphertext IS NULL AND fingerprint IS NULL) OR
  (key_id IS NOT NULL AND octet_length(nonce)=12 AND ciphertext IS NOT NULL AND fingerprint~'^[0-9a-f]{64}$'))
);
CREATE TABLE laslog.minecraft_source_purge_context(transaction_id bigint PRIMARY KEY,at_time timestamptz NOT NULL);
REVOKE ALL ON laslog.minecraft_source_purge_context FROM PUBLIC;
CREATE FUNCTION laslog.protect_minecraft_network_source() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='UPDATE' AND (NEW.attempt_id,NEW.gateway_id,NEW.native_handle,NEW.age_anchor,NEW.provenance,NEW.authority_id,NEW.masked_source) IS NOT DISTINCT FROM (OLD.attempt_id,OLD.gateway_id,OLD.native_handle,OLD.age_anchor,OLD.provenance,OLD.authority_id,OLD.masked_source)
  AND NEW.key_id IS NULL AND NEW.nonce IS NULL AND NEW.ciphertext IS NULL AND NEW.fingerprint IS NULL
  AND EXISTS(SELECT 1 FROM laslog.minecraft_source_purge_context x WHERE x.transaction_id=txid_current() AND x.at_time>=OLD.age_anchor+interval '720 hours') THEN RETURN NEW;END IF;
 IF TG_OP='DELETE' AND EXISTS(SELECT 1 FROM laslog.minecraft_source_purge_context x WHERE x.transaction_id=txid_current() AND x.at_time>=OLD.age_anchor+interval '2160 hours') THEN RETURN OLD;END IF;
 RAISE EXCEPTION 'Network source is immutable outside exact owning expiry';
END $$;
CREATE TRIGGER minecraft_network_source_immutable BEFORE UPDATE OR DELETE ON laslog.minecraft_network_sources FOR EACH ROW EXECUTE FUNCTION laslog.protect_minecraft_network_source();
CREATE FUNCTION laslog.purge_minecraft_network_sources(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE changed integer;total integer=0;BEGIN
 IF at_time IS NULL OR batch<1 OR batch>100 THEN RAISE EXCEPTION 'Invalid source retention batch';END IF;
 PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 INSERT INTO laslog.minecraft_source_purge_context VALUES(txid_current(),at_time);
 UPDATE laslog.minecraft_network_sources SET key_id=NULL,nonce=NULL,ciphertext=NULL,fingerprint=NULL WHERE attempt_id IN(SELECT attempt_id FROM laslog.minecraft_network_sources WHERE ciphertext IS NOT NULL AND age_anchor+interval '720 hours'<=at_time ORDER BY age_anchor,attempt_id LIMIT batch FOR UPDATE SKIP LOCKED);
 GET DIAGNOSTICS changed=ROW_COUNT;total=total+changed;
 DELETE FROM laslog.minecraft_network_sources WHERE attempt_id IN(SELECT attempt_id FROM laslog.minecraft_network_sources WHERE age_anchor+interval '2160 hours'<=at_time ORDER BY age_anchor,attempt_id LIMIT batch FOR UPDATE SKIP LOCKED);
 GET DIAGNOSTICS changed=ROW_COUNT;total=total+changed;
 DELETE FROM laslog.minecraft_source_purge_context WHERE transaction_id=txid_current();RETURN total;
END $$;
ALTER FUNCTION laslog.purge_shared_history(timestamptz,integer) RENAME TO purge_shared_history_v68;
CREATE FUNCTION laslog.purge_shared_history(at_time timestamptz,batch integer)
RETURNS TABLE(anchored integer,inbox_deleted integer,outbox_deleted integer,audits_deleted integer,reasons_deleted integer,host_deleted integer,exports_deleted integer)
LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$ DECLARE source_work integer;BEGIN
 source_work=laslog.purge_minecraft_network_sources(at_time,batch);
 RETURN QUERY SELECT old.anchored+source_work,old.inbox_deleted,old.outbox_deleted,old.audits_deleted,old.reasons_deleted,old.host_deleted,old.exports_deleted FROM laslog.purge_shared_history_v68(at_time,batch) old;
END $$;
REVOKE ALL ON laslog.minecraft_network_sources FROM PUBLIC;
REVOKE ALL ON FUNCTION laslog.purge_minecraft_network_sources(timestamptz,integer) FROM PUBLIC;
REVOKE ALL ON FUNCTION laslog.purge_shared_history(timestamptz,integer) FROM PUBLIC;
