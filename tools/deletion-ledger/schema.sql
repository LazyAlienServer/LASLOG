-- Explicitly provision only the independent operator-owned ledger database.
-- psql -v ledger_id=<UUID> -v ledger_role=<preprovisioned-runtime-role> -f schema.sql
BEGIN;
CREATE SCHEMA deletion_ledger;
REVOKE ALL ON SCHEMA deletion_ledger FROM PUBLIC;
CREATE TABLE deletion_ledger.identity(ledger_id uuid PRIMARY KEY,singleton boolean NOT NULL UNIQUE DEFAULT true CHECK(singleton),head bigint NOT NULL DEFAULT 0 CHECK(head>=0),format_version integer NOT NULL DEFAULT 3 CHECK(format_version=3));
INSERT INTO deletion_ledger.identity(ledger_id) VALUES(:'ledger_id');
CREATE TABLE deletion_ledger.roots(
 kind text NOT NULL CHECK(kind IN('SERVER','PROJECT','WORK','PRINCIPAL_WORKS')),root_id uuid NOT NULL,sequence bigint NOT NULL UNIQUE CHECK(sequence>0),deleted_at timestamptz NOT NULL,
 scope_version integer NOT NULL CHECK(scope_version=1),audit_id uuid NOT NULL,execution_id uuid NOT NULL,owner_type text,
 PRIMARY KEY(kind,root_id),UNIQUE(kind,audit_id),UNIQUE(kind,execution_id),
 CHECK((kind='WORK' AND owner_type IS NOT NULL AND owner_type IN('PERSONAL','PROJECT')) OR(kind<>'WORK' AND owner_type IS NULL))
);
CREATE FUNCTION deletion_ledger.reject_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Deletion ledger is append-only';END;$$;
CREATE TRIGGER roots_append_only BEFORE UPDATE OR DELETE ON deletion_ledger.roots FOR EACH ROW EXECUTE FUNCTION deletion_ledger.reject_change();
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
REVOKE ALL ON ALL TABLES IN SCHEMA deletion_ledger FROM PUBLIC;
REVOKE ALL ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text) FROM PUBLIC;
GRANT USAGE ON SCHEMA deletion_ledger TO :"ledger_role";
GRANT SELECT ON deletion_ledger.identity,deletion_ledger.roots TO :"ledger_role";
GRANT EXECUTE ON FUNCTION deletion_ledger.append_root(text,uuid,timestamptz,integer,uuid,uuid,text) TO :"ledger_role";
COMMIT;
