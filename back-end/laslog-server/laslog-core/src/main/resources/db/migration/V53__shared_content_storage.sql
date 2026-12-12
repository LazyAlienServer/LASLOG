-- One physical volume and inventory for every content domain. Domain references and limits stay local.
ALTER TABLE laslog.work_file_store RENAME TO content_file_store;
ALTER TABLE laslog.work_file_deletions RENAME TO content_file_deletions;
CREATE TABLE laslog.content_files(
 file_id uuid PRIMARY KEY,owner_kind varchar(16) NOT NULL CHECK(owner_kind IN('WORK','ANNOUNCEMENT')),
 owner_id uuid NOT NULL,store_id uuid NOT NULL REFERENCES laslog.content_file_store(store_id),
 size bigint NOT NULL CHECK(size>=0),sha256 varchar(64) NOT NULL CHECK(sha256 ~ '^[0-9a-f]{64}$'),
 state varchar(16) NOT NULL CHECK(state IN('ACTIVE','DELETING')),created_at timestamptz NOT NULL
);
INSERT INTO laslog.content_files SELECT file_id,'WORK',work_id,store_id,size,sha256,state,created_at FROM laslog.work_files;
CREATE FUNCTION laslog.sync_work_content_file() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' THEN
  INSERT INTO laslog.content_files VALUES(NEW.file_id,'WORK',NEW.work_id,NEW.store_id,NEW.size,NEW.sha256,NEW.state,NEW.created_at);RETURN NEW;
 ELSIF TG_OP='UPDATE' THEN
  UPDATE laslog.content_files SET state=NEW.state WHERE file_id=NEW.file_id AND owner_kind='WORK' AND owner_id=NEW.work_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Missing shared work file inventory';END IF;RETURN NEW;
 ELSE
  DELETE FROM laslog.content_files WHERE file_id=OLD.file_id AND owner_kind='WORK' AND owner_id=OLD.work_id;
  IF NOT FOUND THEN RAISE EXCEPTION 'Missing shared work file inventory';END IF;RETURN OLD;
 END IF;
END;$$;
CREATE TRIGGER work_content_inventory AFTER INSERT OR UPDATE OR DELETE ON laslog.work_files FOR EACH ROW EXECUTE FUNCTION laslog.sync_work_content_file();
-- PostgreSQL tracks relation dependencies, but PL/pgSQL source statements must be migrated explicitly.
DO $$ DECLARE definition text; BEGIN
 SELECT pg_get_functiondef('laslog.purge_work_contents(uuid)'::regprocedure) INTO definition;
 EXECUTE replace(definition,'laslog.work_file_deletions','laslog.content_file_deletions');
END;$$;
