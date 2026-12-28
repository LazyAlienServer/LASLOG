ALTER TABLE laslog.works ADD COLUMN generated_summary varchar(240), ADD COLUMN first_published_at timestamptz;

CREATE TABLE laslog.work_tags (
    tag_key varchar(32) COLLATE "C" PRIMARY KEY
);
CREATE TABLE laslog.work_tag_links (
    work_id uuid NOT NULL REFERENCES laslog.works(work_id) ON DELETE CASCADE,
    tag_key varchar(32) COLLATE "C" NOT NULL REFERENCES laslog.work_tags(tag_key),
    label varchar(32) NOT NULL,
    position smallint NOT NULL CHECK (position BETWEEN 0 AND 4),
    PRIMARY KEY (work_id, tag_key),
    UNIQUE (work_id, position) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX work_tag_visible_lookup ON laslog.work_tag_links(tag_key, work_id);

-- No global display spelling or unused private term survives its last association.
CREATE FUNCTION laslog.prune_work_tags() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    PERFORM t.tag_key FROM laslog.work_tags t JOIN (SELECT DISTINCT tag_key FROM removed) d USING(tag_key)
      ORDER BY t.tag_key FOR UPDATE OF t;
    DELETE FROM laslog.work_tags t USING (SELECT DISTINCT tag_key FROM removed) d
      WHERE t.tag_key=d.tag_key AND NOT EXISTS (SELECT FROM laslog.work_tag_links l WHERE l.tag_key=t.tag_key);
    RETURN NULL;
END;
$$;
CREATE TRIGGER prune_work_tags AFTER DELETE ON laslog.work_tag_links
    REFERENCING OLD TABLE AS removed FOR EACH STATEMENT EXECUTE FUNCTION laslog.prune_work_tags();

-- Retain the fail-closed owner inventory while letting the work FK remove its links.
DO $$ DECLARE definition text; BEGIN
    SELECT pg_get_functiondef('laslog.purge_work_contents(uuid)'::regprocedure) INTO definition;
    IF strpos(definition, '''work_consent_evidence''') = 0 THEN
        RAISE EXCEPTION 'Work purge owner inventory not found';
    END IF;
    EXECUTE replace(definition, '''work_consent_evidence''', '''work_consent_evidence'', ''work_tag_links''');
END; $$;
