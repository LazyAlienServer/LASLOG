CREATE FUNCTION laslog.valid_project_post_image_order(ids uuid[])
RETURNS boolean LANGUAGE sql IMMUTABLE STRICT PARALLEL SAFE SET search_path=pg_catalog AS $$
    SELECT COALESCE(array_ndims(ids), 1) = 1
      AND COALESCE(array_lower(ids, 1), 1) = 1
      AND cardinality(ids) <= 9
      AND cardinality(ids) = (SELECT count(DISTINCT image) FROM unnest(ids) AS images(image));
$$;

ALTER TABLE laslog.project_posts
    ADD COLUMN image_ids uuid[] NOT NULL DEFAULT '{}'::uuid[],
    ADD CONSTRAINT project_post_image_order CHECK (laslog.valid_project_post_image_order(image_ids));

CREATE INDEX project_posts_with_images ON laslog.project_posts(project_id,post_id)
    WHERE cardinality(image_ids) > 0;
