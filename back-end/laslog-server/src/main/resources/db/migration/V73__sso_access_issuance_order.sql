CREATE SEQUENCE laslog.sso_access_issuance_order AS bigint CACHE 1;

-- Existing rows share a baseline below every issued query. The constant default
-- avoids firing security-effect triggers or changing original observation times.
ALTER TABLE laslog.observed_sso_access
    ADD COLUMN issuance_order bigint NOT NULL DEFAULT 0 CHECK (issuance_order >= 0);

-- Single-writer cutover: require new writes to supply their pre-query order.
ALTER TABLE laslog.observed_sso_access ALTER COLUMN issuance_order DROP DEFAULT;
