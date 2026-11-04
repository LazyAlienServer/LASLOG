-- Run explicitly in the independently backed-up ledger database, NEVER the LASLOG business database.
-- psql -v ledger_id=<externally-generated-UUID> -v ledger_role=<preprovisioned-runtime-role> -f schema.sql
BEGIN;
CREATE SCHEMA deletion_ledger;
REVOKE ALL ON SCHEMA deletion_ledger FROM PUBLIC;
CREATE TABLE deletion_ledger.identity(ledger_id uuid PRIMARY KEY, singleton boolean NOT NULL UNIQUE DEFAULT true CHECK(singleton), head bigint NOT NULL DEFAULT 0 CHECK(head>=0));
INSERT INTO deletion_ledger.identity(ledger_id) VALUES(:'ledger_id');
CREATE TABLE deletion_ledger.server_roots(
    root_id uuid PRIMARY KEY, sequence bigint NOT NULL UNIQUE CHECK(sequence>0), deleted_at timestamptz NOT NULL,
    scope_version integer NOT NULL CHECK(scope_version=1), audit_id uuid NOT NULL UNIQUE, execution_id uuid NOT NULL UNIQUE
);
CREATE FUNCTION deletion_ledger.reject_change() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'Deletion ledger is append-only'; END $$;
CREATE TRIGGER server_roots_append_only BEFORE UPDATE OR DELETE ON deletion_ledger.server_roots FOR EACH ROW EXECUTE FUNCTION deletion_ledger.reject_change();
CREATE FUNCTION deletion_ledger.append_server(root uuid, at_time timestamptz, version integer, audit uuid, execution uuid)
RETURNS SETOF deletion_ledger.server_roots LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,deletion_ledger AS $$
DECLARE existing deletion_ledger.server_roots%ROWTYPE; next_sequence bigint;
BEGIN
    PERFORM 1 FROM deletion_ledger.identity WHERE singleton FOR UPDATE;
    IF NOT FOUND THEN RAISE EXCEPTION 'Ledger identity missing'; END IF;
    SELECT * INTO existing FROM deletion_ledger.server_roots WHERE root_id=root;
    IF FOUND THEN
        IF ROW(existing.deleted_at,existing.scope_version,existing.audit_id,existing.execution_id) IS DISTINCT FROM ROW(at_time,version,audit,execution) THEN RAISE EXCEPTION 'Conflicting suppression root'; END IF;
        RETURN NEXT existing; RETURN;
    END IF;
    UPDATE deletion_ledger.identity SET head=head+1 WHERE singleton RETURNING head INTO next_sequence;
    IF next_sequence IS NULL THEN RAISE EXCEPTION 'Ledger head write missing'; END IF;
    INSERT INTO deletion_ledger.server_roots VALUES(root,next_sequence,at_time,version,audit,execution);
    IF NOT FOUND THEN RAISE EXCEPTION 'Ledger root write missing'; END IF;
    RETURN QUERY SELECT * FROM deletion_ledger.server_roots WHERE root_id=root;
END $$;
REVOKE ALL ON ALL TABLES IN SCHEMA deletion_ledger FROM PUBLIC;
REVOKE ALL ON FUNCTION deletion_ledger.append_server(uuid,timestamptz,integer,uuid,uuid) FROM PUBLIC;
GRANT USAGE ON SCHEMA deletion_ledger TO :"ledger_role";
GRANT SELECT ON deletion_ledger.identity,deletion_ledger.server_roots TO :"ledger_role";
GRANT EXECUTE ON FUNCTION deletion_ledger.append_server(uuid,timestamptz,integer,uuid,uuid) TO :"ledger_role";
COMMIT;
