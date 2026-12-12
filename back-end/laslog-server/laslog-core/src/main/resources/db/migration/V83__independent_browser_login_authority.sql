ALTER TABLE laslog.local_login_sessions
    ADD COLUMN security_epoch varchar(512),
    ADD COLUMN browser_binding uuid,
    ADD COLUMN browser_generation uuid,
    ADD CONSTRAINT independent_login_binding_complete CHECK (
        (security_epoch IS NULL AND browser_binding IS NULL AND browser_generation IS NULL)
        OR (security_epoch IS NOT NULL AND security_epoch <> '' AND browser_binding IS NOT NULL
            AND browser_generation IS NOT NULL AND sso_registration_id IS NOT NULL
            AND sso_client_id IS NOT NULL AND sso_sid IS NOT NULL));

CREATE UNIQUE INDEX independent_login_browser_binding ON laslog.local_login_sessions(browser_binding)
    WHERE browser_binding IS NOT NULL;
CREATE UNIQUE INDEX independent_login_participation ON laslog.local_login_sessions(issuer,sso_client_id,security_epoch,sso_sid)
    WHERE security_epoch IS NOT NULL;
CREATE INDEX independent_login_live_scope ON laslog.local_login_sessions(issuer,sso_client_id,sso_sid,login_id)
    WHERE security_epoch IS NOT NULL AND state='ACTIVE';

-- BCL deduplication remains in oidc_logout_replay. The durable no-match guard is
-- scoped by the public client ID, not the local Spring registration nickname.
CREATE TABLE laslog.independent_bcl_sid_guards (
    issuer varchar(2048) NOT NULL,
    recipient varchar(512) NOT NULL,
    sid varchar(512) NOT NULL,
    revoked_until timestamptz NOT NULL,
    PRIMARY KEY (issuer,recipient,sid)
);
