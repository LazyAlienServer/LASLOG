-- Stop all writers and independently back up the existing ledger before owner execution.
-- v1 first runs upgrade-server-roots.sql; this script accepts only its format 2 result.
-- psql -v ledger_id=<existing-UUID> -v ledger_role=<existing-runtime-role> -f upgrade-content-roots.sql
BEGIN;
LOCK TABLE deletion_ledger.identity IN ACCESS EXCLUSIVE MODE;
LOCK TABLE deletion_ledger.roots IN ACCESS EXCLUSIVE MODE;
CREATE TEMP TABLE expected_content_ledger(ledger_id uuid NOT NULL) ON COMMIT DROP;
INSERT INTO expected_content_ledger VALUES(:'ledger_id');
DO $$ BEGIN
 IF (SELECT count(*) FROM deletion_ledger.identity)<>1 OR NOT EXISTS(SELECT 1 FROM deletion_ledger.identity i JOIN expected_content_ledger e USING(ledger_id) WHERE i.singleton AND i.format_version=2) THEN RAISE EXCEPTION 'Existing format 2 ledger identity mismatch';END IF;
 IF EXISTS(SELECT 1 FROM deletion_ledger.identity i WHERE i.head<>(SELECT count(*) FROM deletion_ledger.roots) OR i.head<>COALESCE((SELECT max(sequence) FROM deletion_ledger.roots),0)) THEN RAISE EXCEPTION 'Existing ledger prefix incomplete';END IF;
END;$$;
REVOKE ALL ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid) FROM PUBLIC;
REVOKE ALL ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid) FROM :"ledger_role";
DROP FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid);
ALTER TABLE deletion_ledger.roots ADD COLUMN owner_type text;
ALTER TABLE deletion_ledger.roots DROP CONSTRAINT roots_kind_check;
ALTER TABLE deletion_ledger.roots ADD CONSTRAINT roots_kind_check CHECK(kind IN('SERVER','PROJECT','WORK','PRINCIPAL_WORKS'));
ALTER TABLE deletion_ledger.roots ADD CONSTRAINT roots_owner_type_check CHECK((kind='WORK' AND owner_type IS NOT NULL AND owner_type IN('PERSONAL','PROJECT')) OR(kind<>'WORK' AND owner_type IS NULL));
ALTER TABLE deletion_ledger.identity DROP CONSTRAINT identity_format_version_check;
UPDATE deletion_ledger.identity SET format_version=3 WHERE singleton;
ALTER TABLE deletion_ledger.identity ALTER COLUMN format_version SET DEFAULT 3;
ALTER TABLE deletion_ledger.identity ADD CONSTRAINT identity_format_version_check CHECK(format_version=3);
CREATE FUNCTION deletion_ledger.append_root(root_kind text,root uuid,at_time timestamptz,version integer,audit uuid,execution uuid,root_owner_type text)
RETURNS SETOF deletion_ledger.roots LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,deletion_ledger AS $$
DECLARE existing deletion_ledger.roots%ROWTYPE;next_sequence bigint;
BEGIN
 PERFORM 1 FROM deletion_ledger.identity WHERE singleton AND format_version=3 FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Format 3 ledger identity missing';END IF;
 SELECT * INTO existing FROM deletion_ledger.roots WHERE kind=root_kind AND root_id=root;
 IF FOUND THEN
  IF ROW(existing.deleted_at,existing.scope_version,existing.audit_id,existing.execution_id,existing.owner_type) IS DISTINCT FROM ROW(at_time,version,audit,execution,root_owner_type) THEN RAISE EXCEPTION 'Conflicting suppression root';END IF;
  RETURN NEXT existing;RETURN;
 END IF;
 UPDATE deletion_ledger.identity SET head=head+1 WHERE singleton AND head<9223372036854775807 RETURNING head INTO next_sequence;IF next_sequence IS NULL THEN RAISE EXCEPTION 'Ledger head write missing';END IF;
 INSERT INTO deletion_ledger.roots(kind,root_id,sequence,deleted_at,scope_version,audit_id,execution_id,owner_type) VALUES(root_kind,root,next_sequence,at_time,version,audit,execution,root_owner_type);IF NOT FOUND THEN RAISE EXCEPTION 'Ledger root write missing';END IF;
 RETURN QUERY SELECT * FROM deletion_ledger.roots WHERE kind=root_kind AND root_id=root;
END;$$;
REVOKE ALL ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text) FROM PUBLIC;
GRANT USAGE ON SCHEMA deletion_ledger TO :"ledger_role";
GRANT SELECT ON deletion_ledger.identity,deletion_ledger.roots TO :"ledger_role";
GRANT EXECUTE ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text) TO :"ledger_role";
COMMIT;
