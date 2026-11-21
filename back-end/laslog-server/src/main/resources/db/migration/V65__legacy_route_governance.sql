-- One durable revision covers present and absent legacy name state; names are ASCII casefold keys.
CREATE TABLE laslog.minecraft_route_heads(name_key varchar(16) PRIMARY KEY CHECK(name_key~'^[a-z0-9_]{1,16}$'),revision bigint NOT NULL CHECK(revision>=0));
INSERT INTO laslog.minecraft_route_heads SELECT name_key,generation FROM laslog.minecraft_name_routes;
CREATE FUNCTION laslog.protect_minecraft_route_head() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='DELETE' OR NEW.name_key<>OLD.name_key OR NEW.revision<>OLD.revision+1 THEN RAISE EXCEPTION 'Route head cannot rewind or disappear';END IF;RETURN NEW;
END $$;
CREATE TRIGGER minecraft_route_head_guard BEFORE UPDATE OR DELETE ON laslog.minecraft_route_heads FOR EACH ROW EXECUTE FUNCTION laslog.protect_minecraft_route_head();
ALTER TABLE laslog.gateway_login_attempts ADD COLUMN legacy_revision bigint;
CREATE FUNCTION laslog.stamp_legacy_route_revision() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.routing_method='LEGACY_NAME' THEN
  PERFORM pg_advisory_xact_lock(hashtextextended('minecraft-route:'||NEW.name_key,0));
  INSERT INTO laslog.minecraft_route_heads VALUES(NEW.name_key,0) ON CONFLICT DO NOTHING;
  SELECT revision INTO NEW.legacy_revision FROM laslog.minecraft_route_heads WHERE name_key=NEW.name_key;
 END IF;RETURN NEW;
END $$;
CREATE TRIGGER legacy_route_attempt_stamp BEFORE INSERT ON laslog.gateway_login_attempts FOR EACH ROW EXECUTE FUNCTION laslog.stamp_legacy_route_revision();
CREATE TABLE laslog.minecraft_preserved_route_connections(connection_id uuid PRIMARY KEY,route_generation bigint NOT NULL);
CREATE TRIGGER preserved_route_connection_immutable BEFORE UPDATE OR DELETE ON laslog.minecraft_preserved_route_connections FOR EACH ROW EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE FUNCTION laslog.legacy_attempt_current(id uuid) RETURNS boolean LANGUAGE sql STABLE AS $$
 SELECT a.routing_method='UUID_HINT' OR a.legacy_revision=h.revision FROM laslog.gateway_login_attempts a LEFT JOIN laslog.minecraft_route_heads h ON h.name_key=a.name_key WHERE a.attempt_id=id
$$;
CREATE FUNCTION laslog.establish_legacy_route(key text,mode text) RETURNS bigint LANGUAGE plpgsql AS $$ DECLARE rev bigint;BEGIN
 PERFORM pg_advisory_xact_lock(hashtextextended('minecraft-route:'||key,0));
 IF EXISTS(SELECT 1 FROM laslog.minecraft_name_routes WHERE name_key=key) THEN RAISE EXCEPTION 'Route already exists';END IF;
 INSERT INTO laslog.minecraft_route_heads VALUES(key,0) ON CONFLICT DO NOTHING;
 UPDATE laslog.minecraft_route_heads SET revision=revision+1 WHERE name_key=key AND revision<9223372036854775807 RETURNING revision INTO rev;
 IF rev IS NULL THEN RAISE EXCEPTION 'Route revision unavailable';END IF;
 INSERT INTO laslog.minecraft_name_routes VALUES(key,mode,rev);RETURN rev;
END $$;
-- Deterministic java UUID.nameUUIDFromBytes: MD5 bytes, version3 and IETF variant bits.
CREATE FUNCTION laslog.legacy_owner_conflict(key text,premium uuid) RETURNS boolean LANGUAGE sql STABLE AS $$
 WITH RECURSIVE variants(value,pos) AS (
  SELECT ''::text COLLATE "C",1 UNION ALL
  SELECT v.value||c.ch,v.pos+1 FROM variants v CROSS JOIN LATERAL (
   SELECT substr(key,v.pos,1) COLLATE "C" ch UNION SELECT upper(substr(key,v.pos,1) COLLATE "C")
  ) c WHERE v.pos<=length(key)
 ), digests AS (SELECT md5('OfflinePlayer:'||value) d FROM variants WHERE pos=length(key)+1),
 ids AS (SELECT (substr(d,1,12)||'3'||substr(d,14,3)||substr('89ab',((('x'||substr(d,17,1))::bit(4)::int & 3)+1),1)||substr(d,18))::uuid id FROM digests),
 owners AS (SELECT l.principal_id FROM laslog.minecraft_identity_links l WHERE l.state='ACTIVE' AND ((l.mode='OFFLINE' AND l.identity_uuid IN(SELECT id FROM ids)) OR (l.mode='PREMIUM' AND l.identity_uuid=premium)))
 SELECT count(DISTINCT principal_id)>1 FROM owners
$$;
CREATE TABLE laslog.legacy_route_operations(operation_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,retain_until timestamptz NOT NULL CHECK(retain_until=((created_at AT TIME ZONE 'UTC')+interval '2 years') AT TIME ZONE 'UTC'),CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL));
CREATE TABLE laslog.legacy_route_receipts(receipt_id uuid PRIMARY KEY,actor_principal_id uuid NOT NULL,idempotency_key varchar(128) NOT NULL,payload text,payload_erased boolean NOT NULL DEFAULT false,created_at timestamptz NOT NULL,expires_at timestamptz NOT NULL CHECK(expires_at=created_at+interval '24 hours'),UNIQUE(actor_principal_id,idempotency_key),CHECK(payload IS NOT NULL OR payload_erased),CHECK(NOT payload_erased OR payload IS NULL));
ALTER FUNCTION laslog.business_text_catalogue() RENAME TO business_text_catalogue_v64;
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text) LANGUAGE sql IMMUTABLE AS $$ SELECT * FROM laslog.business_text_catalogue_v64() UNION ALL SELECT 'legacy_route_receipts','receipt_id','payload','RECEIPT','payload','t.expires_at','true' UNION ALL SELECT 'legacy_route_operations','operation_id','payload','LEGACY_ROUTE','payload','t.retain_until','true' $$;
DO $$ DECLARE s record;q text='';BEGIN FOR s IN SELECT * FROM laslog.business_text_catalogue() LOOP
 IF q<>'' THEN q=q||' UNION ALL ';END IF;
 q=q||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',s.relation_name,s.id_column,s.field_name,s.resource_kind,s.public_field,s.id_column,s.deadline_sql,s.field_name,s.field_name||'_erased',s.relation_name,s.filter_sql,s.field_name||'_erased');
 END LOOP;EXECUTE 'CREATE OR REPLACE VIEW laslog.business_text_fields AS '||q;END $$;
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.legacy_route_operations FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER legacy_route_operation_immutable BEFORE UPDATE OR DELETE ON laslog.legacy_route_operations FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('legacy_route_operations',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.legacy_route_receipts FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags();
CREATE TRIGGER legacy_route_receipt_immutable BEFORE UPDATE OR DELETE ON laslog.legacy_route_receipts FOR EACH ROW WHEN(NOT laslog.business_text_change_allowed('legacy_route_receipts',to_jsonb(OLD))) EXECUTE FUNCTION laslog.reject_platform_audit_change();
