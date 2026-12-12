ALTER TABLE laslog.platform_profiles
    ADD COLUMN display_name varchar(64),
    ADD COLUMN bio varchar(500),
    ADD COLUMN profile_updated_at timestamptz;
ALTER TABLE laslog.platform_profiles ADD CONSTRAINT platform_profile_text_update_time
    CHECK ((display_name IS NULL AND bio IS NULL) OR profile_updated_at IS NOT NULL);
COMMENT ON COLUMN laslog.platform_profiles.display_name IS 'Optional LASLOG-owned presentation only; never SSO login name, unique identity or authority.';
COMMENT ON COLUMN laslog.platform_profiles.bio IS 'Optional own-profile plain text, no executable markup or identity/permission source.';
