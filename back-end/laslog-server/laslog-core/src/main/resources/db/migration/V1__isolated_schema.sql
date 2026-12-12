-- Foundation namespace only. Domain tables and authority are designed in D1/D2/D3.
-- Flyway's own history remains in public, in the independent LASLOG database.
CREATE SCHEMA laslog;
COMMENT ON SCHEMA laslog IS 'LASLOG V1 business namespace; independent of SSO and archived applications';
