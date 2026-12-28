-- V94 records historical consent but did not prevent new cross-role duplicates.
LOCK TABLE laslog.works, laslog.work_attribution_requests, laslog.work_attributions
    IN SHARE ROW EXCLUSIVE MODE;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM laslog.work_attributions
        GROUP BY work_id, principal_id HAVING count(*) > 1
    ) OR EXISTS (
        SELECT 1 FROM laslog.work_attributions a
        JOIN laslog.work_attribution_requests r ON r.request_id = a.accepted_request_id
        WHERE r.state <> 'ACCEPTED'
           OR (r.work_id, r.principal_id, r.type) <> (a.work_id, a.principal_id, a.type)
    ) THEN
        RAISE EXCEPTION 'V103 blocked by unresolved current work credit; run the isolated work-credit review';
    END IF;

    IF EXISTS (
        SELECT 1 FROM laslog.work_attribution_requests r
        JOIN laslog.work_attributions a USING (work_id, principal_id)
        WHERE r.state = 'PENDING' AND r.expires_at > statement_timestamp()
          AND NOT (r.author_edit_for IS NOT DISTINCT FROM a.attribution_id
                   AND r.author_edit_for_revision = a.revision
                   AND a.type = 'AUTHOR')
    ) OR EXISTS (
        SELECT 1 FROM laslog.work_attribution_requests
        WHERE state = 'PENDING' AND expires_at > statement_timestamp()
        GROUP BY work_id, principal_id HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION 'V103 blocked by conflicting live work invitations; review them without replacing consent';
    END IF;

    IF EXISTS (
        SELECT 1 FROM laslog.work_attribution_requests
        WHERE state = 'PENDING'
        GROUP BY work_id, principal_id HAVING count(*) > 1
    ) THEN
        RAISE EXCEPTION 'V103 blocked by unprocessed expired invitations; finish normal expiry on V94 before cutover';
    END IF;
END $$;

ALTER TABLE laslog.work_attributions
    ADD CONSTRAINT work_attribution_one_principal UNIQUE (work_id, principal_id),
    DROP CONSTRAINT work_attributions_work_id_principal_id_type_key,
    ADD COLUMN creator_at_creation boolean NOT NULL DEFAULT false,
    ALTER COLUMN accepted_request_id DROP NOT NULL,
    ADD CONSTRAINT work_attribution_origin CHECK (
        (creator_at_creation AND type = 'AUTHOR' AND position = 0 AND accepted_request_id IS NULL)
        OR (NOT creator_at_creation AND accepted_request_id IS NOT NULL)
    );

-- A time-dependent predicate is not safe in a unique index. Current writes expire due
-- invitations under the work lock before reserving this slot. Terminal history is unaffected.
CREATE UNIQUE INDEX work_pending_credit_principal ON laslog.work_attribution_requests (work_id, principal_id)
    WHERE state = 'PENDING';
DROP INDEX laslog.work_pending_consent;
