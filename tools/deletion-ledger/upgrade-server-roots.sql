-- Explicit owner-only upgrade of the original server_roots ledger, not application startup SQL.
-- Stop all ledger writers; independently back up first. No new ledger ID, reset, copy or sequence allocation.
-- psql -v ledger_id=<existing-UUID> -v ledger_role=<existing-runtime-role> -f upgrade-server-roots.sql
BEGIN;
LOCK TABLE deletion_ledger.identity IN ACCESS EXCLUSIVE MODE;
LOCK TABLE deletion_ledger.server_roots IN ACCESS EXCLUSIVE MODE;
CREATE TEMP TABLE expected_ledger(ledger_id uuid NOT NULL) ON COMMIT DROP;
INSERT INTO expected_ledger VALUES(:'ledger_id');
DO $$ BEGIN
    IF (SELECT count(*) FROM deletion_ledger.identity)<>1 OR NOT EXISTS(SELECT 1 FROM deletion_ledger.identity i JOIN expected_ledger e USING(ledger_id) WHERE i.singleton) THEN RAISE EXCEPTION 'Existing ledger identity mismatch'; END IF;
    IF EXISTS(SELECT 1 FROM deletion_ledger.identity i WHERE i.head<>(SELECT count(*) FROM deletion_ledger.server_roots) OR i.head<>COALESCE((SELECT max(sequence) FROM deletion_ledger.server_roots),0)) THEN RAISE EXCEPTION 'Existing ledger prefix incomplete'; END IF;
END $$;
DROP FUNCTION deletion_ledger.append_server(uuid,timestamptz,integer,uuid,uuid);
ALTER TABLE deletion_ledger.server_roots RENAME TO roots;
ALTER TABLE deletion_ledger.roots ADD COLUMN kind text NOT NULL DEFAULT 'SERVER' CHECK(kind IN('SERVER','PROJECT'));
ALTER TABLE deletion_ledger.roots ALTER COLUMN kind DROP DEFAULT;
ALTER TABLE deletion_ledger.roots DROP CONSTRAINT server_roots_pkey;
ALTER TABLE deletion_ledger.roots DROP CONSTRAINT server_roots_audit_id_key;
ALTER TABLE deletion_ledger.roots DROP CONSTRAINT server_roots_execution_id_key;
ALTER TABLE deletion_ledger.roots ADD PRIMARY KEY(kind,root_id), ADD UNIQUE(kind,audit_id), ADD UNIQUE(kind,execution_id);
ALTER INDEX deletion_ledger.server_roots_sequence_key RENAME TO roots_sequence_key;
ALTER TABLE deletion_ledger.roots RENAME CONSTRAINT server_roots_sequence_check TO roots_sequence_check;
ALTER TABLE deletion_ledger.roots RENAME CONSTRAINT server_roots_scope_version_check TO roots_scope_version_check;
ALTER TRIGGER server_roots_append_only ON deletion_ledger.roots RENAME TO roots_append_only;
ALTER TABLE deletion_ledger.identity ADD COLUMN format_version integer NOT NULL DEFAULT 2 CHECK(format_version=2);
CREATE FUNCTION deletion_ledger.append_root(root_kind text, root uuid, at_time timestamptz, version integer, audit uuid, execution uuid)
RETURNS SETOF deletion_ledger.roots LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,deletion_ledger AS $$
DECLARE existing deletion_ledger.roots%ROWTYPE; next_sequence bigint;
BEGIN
    PERFORM 1 FROM deletion_ledger.identity WHERE singleton AND format_version=2 FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Typed ledger identity missing'; END IF;
    SELECT * INTO existing FROM deletion_ledger.roots WHERE kind=root_kind AND root_id=root;
    IF FOUND THEN
        IF ROW(existing.deleted_at,existing.scope_version,existing.audit_id,existing.execution_id) IS DISTINCT FROM ROW(at_time,version,audit,execution) THEN RAISE EXCEPTION 'Conflicting suppression root'; END IF;
        RETURN NEXT existing; RETURN;
    END IF;
    UPDATE deletion_ledger.identity SET head=head+1 WHERE singleton RETURNING head INTO next_sequence;
    IF next_sequence IS NULL THEN RAISE EXCEPTION 'Ledger head write missing'; END IF;
    INSERT INTO deletion_ledger.roots(kind,root_id,sequence,deleted_at,scope_version,audit_id,execution_id) VALUES(root_kind,root,next_sequence,at_time,version,audit,execution);
    IF NOT FOUND THEN RAISE EXCEPTION 'Ledger root write missing'; END IF;
    RETURN QUERY SELECT * FROM deletion_ledger.roots WHERE kind=root_kind AND root_id=root;
END $$;
REVOKE ALL ON ALL TABLES IN SCHEMA deletion_ledger FROM PUBLIC;
REVOKE ALL ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid) FROM PUBLIC;
GRANT USAGE ON SCHEMA deletion_ledger TO :"ledger_role";
GRANT SELECT ON deletion_ledger.identity,deletion_ledger.roots TO :"ledger_role";
GRANT EXECUTE ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid) TO :"ledger_role";
COMMIT;
