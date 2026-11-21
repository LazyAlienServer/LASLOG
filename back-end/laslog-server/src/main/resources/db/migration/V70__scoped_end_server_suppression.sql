-- SERVER suppression must settle local operations without issuing native work.
CREATE TABLE laslog.scoped_end_server_purge_context (
 transaction_id bigint NOT NULL, operation_id uuid NOT NULL, root_id uuid NOT NULL,
 PRIMARY KEY(transaction_id, operation_id)
);
REVOKE ALL ON laslog.scoped_end_server_purge_context FROM PUBLIC;

DO $$ DECLARE definition text; token text := 'AND OLD.retain_until<=(SELECT cutoff_at FROM laslog.retention_purge_context WHERE transaction_id=txid_current())'; BEGIN
 SELECT pg_get_functiondef('laslog.protect_scoped_end()'::regprocedure) INTO definition;
 IF cardinality(string_to_array(definition,token))<>2 THEN RAISE EXCEPTION 'Expected scoped retention guard not found exactly once'; END IF;
 EXECUTE replace(definition,token,'AND (OLD.retain_until<=(SELECT cutoff_at FROM laslog.retention_purge_context WHERE transaction_id=txid_current()) OR EXISTS (SELECT 1 FROM laslog.scoped_end_server_purge_context c JOIN laslog.server_suppression_roots r ON r.server_id=c.root_id AND r.scope_version=1 WHERE c.transaction_id=txid_current() AND c.operation_id=OLD.operation_id AND c.root_id=OLD.server_id))');
END $$;

CREATE FUNCTION laslog.purge_server_scoped_ends(root uuid) RETURNS integer LANGUAGE plpgsql SET search_path=pg_catalog,laslog AS $$
DECLARE item record; receipt uuid; affected integer:=0;
BEGIN
 PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;
 IF NOT FOUND
    OR NOT EXISTS(SELECT 1 FROM laslog.server_suppression_roots WHERE server_id=root AND scope_version=1)
    OR NOT EXISTS(SELECT 1 FROM laslog.server_purge_context WHERE transaction_id=txid_current() AND server_id=root) THEN
  RAISE EXCEPTION 'Verified scoped END server root required';
 END IF;
 FOR item IN SELECT operation_id,actor_principal_id,state FROM laslog.scoped_connection_end_operations WHERE server_id=root ORDER BY operation_id FOR UPDATE LOOP
  -- Current receipt format is digest|operation UUID. An already erased receipt is already a tombstone.
  SELECT receipt_id INTO receipt FROM laslog.scoped_connection_end_receipts
   WHERE actor_principal_id=item.actor_principal_id AND split_part(payload,'|',2)=item.operation_id::text;
  IF item.state='PENDING' THEN
   PERFORM laslog.transition_scoped_end(item.operation_id,'NO_ACTION','AUTHORITY_LOST',NULL);
  ELSIF item.state='CLAIMED' THEN
   PERFORM laslog.transition_scoped_end(item.operation_id,'UNCERTAIN','UNCERTAIN',NULL);
  END IF;

  INSERT INTO laslog.scoped_end_server_purge_context VALUES(txid_current(),item.operation_id,root);
  INSERT INTO laslog.scoped_end_purge_context VALUES(txid_current(),item.operation_id);
  UPDATE laslog.scoped_connection_end_operations SET actor_issuer=NULL,actor_subject=NULL,login_id=NULL,
   login_generation=NULL,sso_epoch=NULL,assignment_id=NULL,server_id=NULL,connection_id=NULL,gateway_id=NULL,native_handle=NULL,transfer_id=NULL
   WHERE operation_id=item.operation_id AND server_id=root;
  DELETE FROM laslog.scoped_end_purge_context WHERE transaction_id=txid_current() AND operation_id=item.operation_id;
  DELETE FROM laslog.scoped_end_server_purge_context WHERE transaction_id=txid_current() AND operation_id=item.operation_id;

  INSERT INTO laslog.business_text_context VALUES(txid_current(),'scoped_connection_end_operations','payload',item.operation_id);
  UPDATE laslog.scoped_connection_end_operations SET payload=NULL,payload_erased=true WHERE operation_id=item.operation_id AND payload IS NOT NULL;
  DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current() AND relation_name='scoped_connection_end_operations' AND field_name='payload' AND record_id=item.operation_id;
  IF receipt IS NOT NULL THEN
   INSERT INTO laslog.business_text_context VALUES(txid_current(),'scoped_connection_end_receipts','payload',receipt);
   UPDATE laslog.scoped_connection_end_receipts SET payload=NULL,payload_erased=true WHERE receipt_id=receipt AND payload IS NOT NULL;
   DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current() AND relation_name='scoped_connection_end_receipts' AND field_name='payload' AND record_id=receipt;
  END IF;
  affected:=affected+1;
 END LOOP;
 RETURN affected;
END $$;
REVOKE ALL ON FUNCTION laslog.purge_server_scoped_ends(uuid) FROM PUBLIC;

DO $$ DECLARE definition text; owners text := 'ARRAY[''polls'',''announcements'',''managed_servers''';
 dispatch text := 'total:=total+laslog.purge_parent_announcements(''SERVER'',root)+laslog.purge_parent_polls(''SERVER'',root);'; BEGIN
 SELECT pg_get_functiondef('laslog.purge_suppressed_server(uuid)'::regprocedure) INTO definition;
 IF cardinality(string_to_array(definition,owners))<>2 OR cardinality(string_to_array(definition,dispatch))<>2 THEN
  RAISE EXCEPTION 'Expected SERVER purge ownership and dispatch tokens not found exactly once';
 END IF;
 definition:=replace(definition,owners,'ARRAY[''scoped_connection_end_operations'',''polls'',''announcements'',''managed_servers''');
 EXECUTE replace(definition,dispatch,dispatch||' total:=total+laslog.purge_server_scoped_ends(root);');
END $$;
