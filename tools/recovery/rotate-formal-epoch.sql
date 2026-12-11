\set ON_ERROR_STOP on
BEGIN;
SET LOCAL lock_timeout = '2s';
SET LOCAL statement_timeout = '30s';
SET LOCAL synchronous_commit = on;
SET LOCAL search_path = pg_catalog, pg_temp;

-- psql must supply all values. Quoted substitution is deliberately outside the dollar-quoted code.
CREATE TEMP TABLE recovery_input ON COMMIT DROP AS SELECT
    :'confirmation'::text AS confirmation,
    :'issuer'::text AS issuer, :'recipient'::text AS recipient,
    :'old_epoch'::text AS old_epoch, :'old_generation'::uuid AS old_generation,
    :'old_fence'::text AS old_fence, :'old_applied'::bigint AS old_applied,
    :'old_acknowledged'::bigint AS old_acknowledged, :'old_oldest'::bigint AS old_oldest,
    :'old_through'::bigint AS old_through, :'legacy_generation'::uuid AS legacy_generation,
    nullif(:'legacy_epoch', '')::text AS legacy_epoch,
    :'new_epoch'::text AS new_epoch, :'new_oldest'::bigint AS new_oldest, :'new_through'::bigint AS new_through,
    :'signing_key_sha256'::text AS signing_key_sha256, :'backup_sha256'::text AS backup_sha256,
    :'terminal_inventory_sha256'::text AS terminal_inventory_sha256, :'evidence_sha256'::text AS evidence_sha256,
    :'ledger_id'::uuid AS ledger_id, :'ledger_through'::bigint AS ledger_through;

DO $recovery$
DECLARE
    p pg_temp.recovery_input%ROWTYPE;
    stream laslog.formal_streams%ROWTYPE;
    legacy laslog.sso_access_epoch_barrier%ROWTYPE;
    archive laslog.formal_retired_epochs%ROWTYPE;
    inventory bytea;
    hex_sha256 constant text := '^[0-9a-f]{64}$';
BEGIN
    SELECT * INTO STRICT p FROM pg_temp.recovery_input;
    IF p.confirmation <> 'OFFLINE-Reconciled-Formal-Epoch' OR p.issuer !~ '^https://[!-~]+$' OR length(p.issuer)>512
        OR p.recipient !~ '^[A-Za-z0-9._~-]{1,100}$' OR p.new_epoch !~ '^[A-Za-z0-9._~-]{1,64}$'
        OR p.new_epoch=p.old_epoch OR p.new_through NOT BETWEEN 0 AND 9223372036854775806
        OR p.new_oldest<1 OR p.ledger_through<0
        OR p.signing_key_sha256 !~ hex_sha256 OR p.backup_sha256 !~ hex_sha256
        OR p.terminal_inventory_sha256 !~ hex_sha256 OR p.evidence_sha256 !~ hex_sha256 THEN
        RAISE EXCEPTION 'Explicit offline confirmation and complete externally reconciled evidence required';
    END IF;
    IF p.new_oldest>p.new_through+1 THEN RAISE EXCEPTION 'Invalid independently witnessed new HEAD'; END IF;
    IF pg_is_in_recovery() OR EXISTS (SELECT FROM pg_stat_activity WHERE datname=current_database()
        AND backend_type='client backend' AND pid<>pg_backend_pid()) THEN
        RAISE EXCEPTION 'Target not isolated: stop writers, disconnect all other clients and fence reconnects first';
    END IF;

    -- Same lock order as formal publication and existing observation operations.
    SELECT * INTO STRICT legacy FROM laslog.sso_access_epoch_barrier WHERE issuer=p.issuer FOR UPDATE;
    SELECT * INTO STRICT stream FROM laslog.formal_streams WHERE issuer=p.issuer AND recipient=p.recipient FOR UPDATE;
    IF stream.fence IS NULL OR stream.epoch<>p.old_epoch OR stream.admission_generation<>p.old_generation
        OR stream.fence<>p.old_fence OR stream.applied_through<>p.old_applied
        OR stream.acknowledged_through<>p.old_acknowledged OR stream.upstream_oldest<>p.old_oldest
        OR stream.upstream_through<>p.old_through OR stream.recovery_through IS NOT NULL
        OR legacy.generation<>p.legacy_generation OR legacy.current_epoch IS DISTINCT FROM p.legacy_epoch
        OR (legacy.current_epoch IS NOT NULL AND legacy.current_epoch<>p.old_epoch) THEN
        RAISE EXCEPTION 'Fenced old checkpoint or legacy recovery generation changed';
    END IF;
    IF EXISTS(SELECT FROM laslog.formal_retired_epochs WHERE issuer=p.issuer AND epoch=p.new_epoch)
        OR EXISTS(SELECT FROM laslog.sso_retired_access_epochs WHERE issuer=p.issuer AND state_epoch=p.new_epoch) THEN
        RAISE EXCEPTION 'Independently supplied epoch is already retired';
    END IF;
    IF EXISTS(SELECT FROM laslog.formal_retired_epochs WHERE issuer=p.issuer AND recipient=p.recipient AND epoch=p.old_epoch) THEN
        RAISE EXCEPTION 'Local epoch is retired: possible RP rollback';
    END IF;

    -- Reconcile the independent ledger through its established owners first. An old matched ledger is not evidence.
    IF NOT EXISTS(SELECT FROM laslog.suppression_checkpoint WHERE singleton AND ledger_id=p.ledger_id
            AND sequence=p.ledger_through) THEN
        RAISE EXCEPTION 'Independent suppression ledger replay checkpoint does not match verified head';
    END IF;
    SELECT sha256(convert_to(coalesce(string_agg(subject::text || E'\n', '' ORDER BY subject), ''), 'UTF8'))
    INTO STRICT inventory FROM laslog.project_trusted_deleted_subjects WHERE issuer=p.issuer;
    IF inventory<>decode(p.terminal_inventory_sha256,'hex') OR EXISTS (
        SELECT FROM laslog.project_trusted_deleted_subjects t WHERE t.issuer=p.issuer AND (
            NOT EXISTS (SELECT FROM laslog.sso_deleted_principals d WHERE d.issuer=t.issuer AND d.subject=t.subject)
            OR EXISTS (SELECT FROM laslog.platform_principals a WHERE a.issuer=t.issuer AND a.subject=t.subject
                AND NOT EXISTS (SELECT FROM laslog.work_principal_purge_requests w WHERE w.principal_id=a.principal_id)
                AND NOT EXISTS (SELECT FROM laslog.personal_work_suppression_roots r WHERE r.principal_id=a.principal_id)))
    ) OR EXISTS (
        SELECT FROM laslog.formal_stream_facts f WHERE f.stream_id=stream.stream_id AND f.kind='ACCOUNT_DELETED'
            AND NOT EXISTS (SELECT FROM laslog.project_trusted_deleted_subjects t WHERE t.issuer=p.issuer AND t.subject=f.scope_ref)
    ) THEN
        RAISE EXCEPTION 'Reconciled account deletion inventory or required owner roots are missing';
    END IF;

    INSERT INTO laslog.formal_retired_epochs (issuer,recipient,epoch,next_epoch,admission_generation,fence,
        applied_through,acknowledged_through,upstream_oldest,upstream_through,new_upstream_oldest,new_upstream_through,
        signing_key_sha256,backup_sha256,terminal_inventory_sha256,evidence_sha256,ledger_id,ledger_through)
    VALUES (p.issuer,p.recipient,p.old_epoch,p.new_epoch,p.old_generation,p.old_fence,
        p.old_applied,p.old_acknowledged,p.old_oldest,p.old_through,p.new_oldest,p.new_through,
        decode(p.signing_key_sha256,'hex'),decode(p.backup_sha256,'hex'),inventory,decode(p.evidence_sha256,'hex'),
        p.ledger_id,p.ledger_through) RETURNING * INTO STRICT archive;
    INSERT INTO laslog.formal_retired_terminals (issuer,recipient,epoch,kind,scope_ref,authoritative_version)
    SELECT p.issuer,p.recipient,p.old_epoch,kind,scope_ref,authoritative_version FROM laslog.formal_stream_facts
    WHERE stream_id=stream.stream_id AND kind IN ('ACCOUNT_DELETED','PARTICIPATION_REVOKED');

    -- The access barrier trigger normally calls the native invalidation owner. A previously empty
    -- placeholder has no trigger-side invalidation; explicitly run the same owner and hold its old epoch.
    UPDATE laslog.sso_access_epoch_barrier SET blocked=true, generation=gen_random_uuid(),current_epoch=p.old_epoch
    WHERE issuer=p.issuer;
    IF legacy.current_epoch IS NULL THEN
        PERFORM laslog.invalidate_local_sso_security(p.issuer::varchar,NULL::uuid,'SSO_EPOCH_CHANGED'::varchar);
    END IF;
    IF EXISTS (SELECT FROM laslog.local_login_sessions WHERE issuer=p.issuer AND state='ACTIVE') THEN
        RAISE EXCEPTION 'Old issuer login survived its security barrier';
    END IF;

    DELETE FROM laslog.formal_stream_receipts WHERE stream_id=stream.stream_id;
    DELETE FROM laslog.formal_stream_facts WHERE stream_id=stream.stream_id;
    UPDATE laslog.formal_streams SET epoch=p.new_epoch, admission_generation=gen_random_uuid(), caught_up=false,
        applied_through=0, acknowledged_through=0, receipt_floor=1, snapshot_id=NULL,snapshot_cut=NULL,recovery_through=NULL,
        upstream_oldest=p.new_oldest, upstream_through=p.new_through,
        fence=CASE WHEN p.new_oldest>1 THEN 'HISTORY_LOST' ELSE NULL END
    WHERE stream_id=stream.stream_id;
    RAISE NOTICE 'Retired old formal generation at %; new epoch has zero applied/ACK and is not admissible', archive.retired_at;
END;
$recovery$;
COMMIT;
