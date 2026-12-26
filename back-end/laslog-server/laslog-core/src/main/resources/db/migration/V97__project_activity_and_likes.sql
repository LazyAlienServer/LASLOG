ALTER TABLE laslog.project_operations RENAME COLUMN task_notification_recorded TO notification_recorded;

CREATE TABLE laslog.project_posts (
    post_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id) ON DELETE CASCADE,
    author_id uuid NOT NULL REFERENCES laslog.platform_principals(principal_id),
    body text NOT NULL CHECK (char_length(body) BETWEEN 1 AND 2000),
    published_at timestamptz NOT NULL,
    edited_at timestamptz CHECK (edited_at >= published_at),
    revision bigint NOT NULL DEFAULT 0 CHECK (revision >= 0),
    pinned boolean NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX project_one_pinned_post ON laslog.project_posts(project_id) WHERE pinned;
CREATE INDEX project_post_timeline ON laslog.project_posts(project_id, published_at DESC, post_id DESC);

CREATE TABLE laslog.project_activity_events (
    event_id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES laslog.projects(project_id) ON DELETE CASCADE,
    kind varchar(24) NOT NULL CHECK (kind IN ('PROJECT_STARTED','PROJECT_COMPLETED','STAGE_COMPLETED','MILESTONE_COMPLETED')),
    progress_id uuid,
    occurred_at timestamptz NOT NULL,
    CHECK ((progress_id IS NOT NULL) = (kind IN ('STAGE_COMPLETED','MILESTONE_COMPLETED')))
);
CREATE INDEX project_activity_event_timeline ON laslog.project_activity_events(project_id, occurred_at DESC, event_id DESC);

-- These are work-owned source rows, not a second copy of work content or work authority.
-- The project reader must hold its authorized parent scope, prove visitor admission if used,
-- and lock/re-read the selected work IDs as a batch before disclosing them.
CREATE VIEW laslog.work_project_activity_source AS
SELECT w.project_id, w.work_id, w.first_published_at
FROM laslog.works w
WHERE w.project_id IS NOT NULL AND w.state = 'PUBLISHED' AND w.first_published_at IS NOT NULL
  AND NOT EXISTS (SELECT 1 FROM laslog.work_suppression_roots s WHERE s.work_id = w.work_id)
  AND NOT EXISTS (SELECT 1 FROM laslog.work_deletion_requests d WHERE d.work_id = w.work_id
        AND d.state IN ('WAITING','HELD','EXECUTING'));
CREATE VIEW laslog.work_project_activity_card AS
SELECT w.work_id, w.title, w.summary,
       (SELECT file_id FROM laslog.work_file_uses f WHERE f.work_id=w.work_id AND f.purpose='COVER') AS cover_id
FROM laslog.work_project_activity_source s JOIN laslog.works w USING (work_id);
CREATE INDEX work_project_first_publication ON laslog.works(project_id, first_published_at DESC, work_id DESC)
    WHERE state = 'PUBLISHED' AND first_published_at IS NOT NULL AND project_id IS NOT NULL;

CREATE TABLE laslog.content_likes (
    liked_work uuid REFERENCES laslog.works(work_id) ON DELETE CASCADE,
    liked_post uuid REFERENCES laslog.project_posts(post_id) ON DELETE CASCADE,
    liker_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id) ON DELETE CASCADE,
    liked_at timestamptz NOT NULL,
    CHECK (num_nonnulls(liked_work, liked_post) = 1),
    UNIQUE NULLS NOT DISTINCT (liked_work, liked_post, liker_id)
);
CREATE INDEX work_likers_by_time ON laslog.content_likes(liked_work, liked_at DESC, liker_id DESC) WHERE liked_work IS NOT NULL;
CREATE INDEX post_likers_by_time ON laslog.content_likes(liked_post, liked_at DESC, liker_id DESC) WHERE liked_post IS NOT NULL;
CREATE INDEX principal_likes ON laslog.content_likes(liker_id);

-- Producer-only immutable window marker; generic inbox and read state are not updated.
CREATE TABLE laslog.content_like_windows (
    liked_work uuid REFERENCES laslog.works(work_id) ON DELETE CASCADE,
    liked_post uuid REFERENCES laslog.project_posts(post_id) ON DELETE CASCADE,
    recipient_id uuid NOT NULL REFERENCES laslog.platform_profiles(principal_id) ON DELETE CASCADE,
    window_start timestamptz NOT NULL,
    event_id uuid NOT NULL UNIQUE,
    CHECK (num_nonnulls(liked_work, liked_post) = 1),
    UNIQUE NULLS NOT DISTINCT (liked_work, liked_post, recipient_id, window_start)
);
CREATE INDEX post_like_windows ON laslog.content_like_windows(liked_post) WHERE liked_post IS NOT NULL;
CREATE INDEX recipient_like_windows ON laslog.content_like_windows(recipient_id);
CREATE INDEX expired_like_windows ON laslog.content_like_windows(window_start, event_id);

CREATE VIEW laslog.community_notice_members AS
SELECT p.principal_id, i.issuer
FROM laslog.platform_profiles p JOIN laslog.platform_principals i USING (principal_id)
JOIN laslog.observed_sso_access o ON o.issuer=i.issuer AND o.subject=i.subject
JOIN laslog.sso_access_epoch_barrier e ON e.issuer=o.issuer
WHERE p.member AND NOT p.suspended AND NOT i.terminal AND NOT laslog.profile_is_suppressed(i.principal_id)
  AND laslog.people_ready(i.principal_id) AND o.decision='ALLOWED' AND NOT o.conflicted
  AND o.security_effects_eligible AND NOT e.blocked AND e.current_epoch=o.state_epoch;

CREATE FUNCTION laslog.project_post_like_creators(target_post uuid, at_time timestamptz) RETURNS TABLE(principal_id uuid, issuer text)
LANGUAGE sql STABLE AS $$
    SELECT i.principal_id, i.issuer::text FROM laslog.project_posts p
    JOIN laslog.projects j USING (project_id)
    JOIN laslog.community_notice_members i ON i.principal_id=p.author_id
    WHERE p.post_id=target_post AND NOT j.deletion_executing
      AND NOT EXISTS (SELECT FROM laslog.project_suppression_roots s WHERE s.project_id=j.project_id)
      AND NOT (j.suspension_imposed AND (j.suspension_until IS NULL OR j.suspension_until>at_time))
      AND (j.visibility='MEMBER_VISIBLE' OR EXISTS (SELECT FROM laslog.project_memberships m
           WHERE m.project_id=j.project_id AND m.principal_id=p.author_id AND m.ended_at IS NULL))
$$;

CREATE FUNCTION laslog.work_like_creators(target_work uuid, at_time timestamptz) RETURNS TABLE(principal_id uuid, issuer text)
LANGUAGE sql STABLE AS $$
    SELECT i.principal_id, i.issuer::text FROM laslog.works w
    JOIN LATERAL (
        SELECT a.principal_id FROM laslog.work_attributions a WHERE a.work_id=w.work_id
        UNION SELECT w.owner_principal_id WHERE w.owner_type='PERSONAL'
    ) c ON true
    JOIN laslog.community_notice_members i USING (principal_id)
    LEFT JOIN laslog.projects j ON j.project_id=w.project_id
    LEFT JOIN laslog.platform_administrators a ON a.principal_id=i.principal_id AND a.active
    WHERE w.work_id=target_work AND w.state IN ('PUBLISHED','ARCHIVED')
      AND NOT EXISTS (SELECT FROM laslog.work_suppression_roots s WHERE s.work_id=w.work_id)
      AND NOT EXISTS (SELECT FROM laslog.work_deletion_requests d WHERE d.work_id=w.work_id AND d.state IN ('WAITING','HELD','EXECUTING'))
      AND (
        (w.owner_type='PERSONAL' AND (w.visibility='MEMBER_VISIBLE' OR w.owner_principal_id=i.principal_id OR a.principal_id IS NOT NULL)
          AND NOT EXISTS (SELECT FROM laslog.personal_work_suppression_roots s WHERE s.principal_id=w.owner_principal_id)
          AND NOT EXISTS (SELECT FROM laslog.work_principal_purge_requests d WHERE d.principal_id=w.owner_principal_id AND NOT d.completed))
        OR (w.owner_type='PROJECT' AND NOT j.deletion_executing
          AND NOT EXISTS (SELECT FROM laslog.project_suppression_roots s WHERE s.project_id=j.project_id)
          AND ((NOT j.suspension_imposed OR (j.suspension_until IS NOT NULL AND j.suspension_until<=at_time))
              OR a.principal_id IS NOT NULL
              OR EXISTS (SELECT FROM laslog.project_owners o WHERE o.project_id=w.project_id AND o.principal_id=i.principal_id))
          AND (j.visibility='MEMBER_VISIBLE' OR a.principal_id IS NOT NULL
              OR EXISTS (SELECT FROM laslog.project_owners o WHERE o.project_id=w.project_id AND o.principal_id=i.principal_id)
              OR EXISTS (SELECT FROM laslog.project_memberships m WHERE m.project_id=w.project_id AND m.principal_id=i.principal_id AND m.ended_at IS NULL)))
      )
$$;

ALTER FUNCTION laslog.erase_suppressed_profile(uuid) RENAME TO erase_suppressed_profile_v96;
CREATE FUNCTION laslog.erase_suppressed_profile(id uuid) RETURNS void LANGUAGE plpgsql AS $$
BEGIN
    PERFORM laslog.erase_suppressed_profile_v96(id);
    DELETE FROM laslog.content_likes WHERE liker_id=id;
    DELETE FROM laslog.content_like_windows WHERE recipient_id=id;
END;
$$;

ALTER FUNCTION laslog.purge_business_text(timestamptz, integer) RENAME TO purge_business_text_v96;
CREATE FUNCTION laslog.purge_business_text(at_time timestamptz, batch integer) RETURNS integer
LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE total integer; windows integer;
BEGIN
    total := laslog.purge_business_text_v96(at_time,batch);
    DELETE FROM laslog.content_like_windows WHERE event_id IN (
        SELECT event_id FROM laslog.content_like_windows
        WHERE window_start <= at_time - interval '90 days'
        ORDER BY window_start,event_id LIMIT batch FOR UPDATE SKIP LOCKED
    );
    GET DIAGNOSTICS windows = ROW_COUNT;
    RETURN total + windows;
END;
$$;

-- Register owner tables in the live fail-closed manifest, preserving every other owner.
DO $$
DECLARE
    definition text;
    anchor CONSTANT text := 'manifest text[]:=ARRAY[''works'',';
BEGIN
    SELECT pg_get_functiondef('laslog.purge_suppressed_project(uuid)'::regprocedure) INTO definition;
    IF strpos(definition, anchor) = 0 THEN RAISE EXCEPTION 'Expected project purge manifest'; END IF;
    EXECUTE replace(definition, anchor, anchor || '''project_posts'',''project_activity_events'',');
END;
$$;
