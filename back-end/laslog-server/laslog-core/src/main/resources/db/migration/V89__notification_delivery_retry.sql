-- Failure evidence belongs to the same pending intent. No recipient or audit data is copied.
ALTER TABLE laslog.platform_notification_outbox
    ADD COLUMN failure_count bigint NOT NULL DEFAULT 0,
    ADD COLUMN last_failure_at timestamptz,
    ADD COLUMN failure_code varchar(24),
    ADD COLUMN retry_at timestamptz,
    ADD CONSTRAINT notification_retry_shape CHECK (
        (failure_count = 0 AND last_failure_at IS NULL AND failure_code IS NULL AND retry_at IS NULL)
        OR (state = 'PENDING' AND failure_count > 0 AND last_failure_at IS NOT NULL
            AND failure_code IS NOT NULL AND failure_code IN ('INVALID_KIND','INBOX_CONFLICT','DATA_CONSTRAINT','EVENT_TIME')
            AND ((failure_count = 1 AND retry_at IS NULL)
                OR (failure_count >= 2 AND retry_at IS NOT NULL AND retry_at > last_failure_at)))
    );
