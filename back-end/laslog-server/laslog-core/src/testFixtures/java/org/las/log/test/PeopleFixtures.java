package org.las.log.test;

import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Arrange an already initialized business actor. Not a substitute for testing initialization. */
public final class PeopleFixtures {
    private PeopleFixtures() {}

    public static void ready(JdbcClient jdbc, UUID id) {
        int rows = jdbc.sql("""
                WITH person AS (
                    SELECT p.principal_id, i.issuer, p.member FROM laslog.platform_profiles p
                    JOIN laslog.platform_principals i USING (principal_id)
                    WHERE p.principal_id = :id FOR UPDATE OF p
                ), claim AS (
                    INSERT INTO laslog.profile_handle_claims (issuer, canonical_handle, principal_id, is_current)
                    SELECT issuer, replace(principal_id::text, '-', ''), principal_id, true FROM person
                    WHERE NOT EXISTS (SELECT FROM laslog.profile_handle_claims WHERE principal_id = :id AND is_current)
                ), contact AS (
                    INSERT INTO laslog.profile_contacts (principal_id, qq)
                    SELECT principal_id, '123456' FROM person WHERE member ON CONFLICT DO NOTHING
                )
                UPDATE laslog.platform_profiles SET handle_changed_at = COALESCE(handle_changed_at, entered_at)
                FROM person WHERE platform_profiles.principal_id = person.principal_id
                """).param("id", id).update();
        if (rows != 1) throw new IllegalStateException("Expected an entered profile in this fixture");
    }
}
