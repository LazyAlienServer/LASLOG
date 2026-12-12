ALTER TABLE laslog.retention_progress DROP CONSTRAINT retention_progress_lane_check;
ALTER TABLE laslog.retention_progress ADD CONSTRAINT retention_progress_lane_check CHECK(lane IN('SHARED','SECURITY','BUSINESS'));
INSERT INTO laslog.retention_progress(lane) VALUES('BUSINESS');

CREATE FUNCTION laslog.entitlement_text_until(resource uuid) RETURNS timestamptz LANGUAGE sql STABLE SET TimeZone='UTC' AS $$
    SELECT CASE WHEN e.state='ACTIVE' OR EXISTS(SELECT 1 FROM laslog.whitelist_applications a WHERE a.renewal_entitlement_id=e.entitlement_id AND a.state='SUBMITTED') THEN NULL
        ELSE greatest(e.ended_at,(SELECT max(a.ended_at) FROM laslog.whitelist_applications a WHERE a.renewal_entitlement_id=e.entitlement_id))+interval '2 years' END
    FROM laslog.whitelist_entitlements e WHERE e.entitlement_id=resource
$$;
CREATE FUNCTION laslog.application_text_until(resource uuid) RETURNS timestamptz LANGUAGE sql STABLE SET TimeZone='UTC' AS $$
    SELECT CASE WHEN a.state='SUBMITTED' OR (a.state='APPROVED' AND (r.entitlement_id IS NULL OR laslog.entitlement_text_until(r.entitlement_id) IS NULL)) THEN NULL
        ELSE greatest(a.ended_at+interval '2 years',laslog.entitlement_text_until(r.entitlement_id)) END
    FROM laslog.whitelist_applications a LEFT JOIN laslog.whitelist_application_reviews r USING(application_id) WHERE a.application_id=resource
$$;
CREATE FUNCTION laslog.ban_text_until(resource uuid) RETURNS timestamptz LANGUAGE sql STABLE SET TimeZone='UTC' AS $$
    SELECT CASE WHEN b.state='ACTIVE' OR EXISTS(SELECT 1 FROM laslog.server_ban_appeals a WHERE a.ban_id=b.ban_id AND a.state='SUBMITTED') THEN NULL
        ELSE greatest(b.ended_at,(SELECT max(a.ended_at) FROM laslog.server_ban_appeals a WHERE a.ban_id=b.ban_id))+interval '2 years' END
    FROM laslog.server_bans b WHERE b.ban_id=resource
$$;
CREATE FUNCTION laslog.member_invitation_text_until(resource uuid) RETURNS timestamptz LANGUAGE sql STABLE SET TimeZone='UTC' AS $$
    SELECT CASE WHEN EXISTS(SELECT 1 FROM laslog.member_invitation_entitlements s JOIN laslog.whitelist_entitlements e USING(entitlement_id)
        WHERE s.invitation_id=i.invitation_id AND laslog.entitlement_text_until(e.entitlement_id) IS NULL) THEN NULL
        ELSE greatest((CASE i.state WHEN 'REVOKED' THEN i.revoked_at WHEN 'EXHAUSTED' THEN (SELECT max(r.redeemed_at) FROM laslog.invitation_redemptions r WHERE r.invitation_id=i.invitation_id) ELSE i.expires_at END)+interval '2 years',
            (SELECT max(laslog.entitlement_text_until(e.entitlement_id)) FROM laslog.member_invitation_entitlements s JOIN laslog.whitelist_entitlements e USING(entitlement_id) WHERE s.invitation_id=i.invitation_id)) END
    FROM laslog.onboarding_invitations i WHERE i.invitation_id=resource
$$;

-- Compile-time owning catalogue; no human-supplied relation, column, cutoff or delete selector.
CREATE FUNCTION laslog.business_text_catalogue() RETURNS TABLE(relation_name text,id_column text,field_name text,resource_kind text,public_field text,deadline_sql text,filter_sql text)
LANGUAGE sql IMMUTABLE AS $$ VALUES
    ('whitelist_applications','application_id','statement','APPLICATION','statement','laslog.application_text_until(t.application_id)','true'),
    ('whitelist_application_reviews','application_id','note','APPLICATION','review.note','laslog.application_text_until(t.application_id)','t.actor_kind=''HUMAN'''),
    ('whitelist_direct_grants','entitlement_id','reason','ENTITLEMENT','grant.reason','laslog.entitlement_text_until(t.entitlement_id)','true'),
    ('whitelist_entitlement_endings','entitlement_id','reason','ENTITLEMENT','ending.reason','laslog.entitlement_text_until(t.entitlement_id)','true'),
    ('whitelist_entitlement_extensions','extension_id','reason','EXTENSION','reason','laslog.entitlement_text_until(t.entitlement_id)','t.reason IS DISTINCT FROM ''RENEWAL_APPROVAL'''),
    ('member_invitation_seals','invitation_id','reason','MEMBER_INVITATION','reason','laslog.member_invitation_text_until(t.invitation_id)','true'),
    ('server_bans','ban_id','reason','BAN','reason','laslog.ban_text_until(t.ban_id)','true'),
    ('server_bans','ban_id','ending_reason','BAN','endingReason','laslog.ban_text_until(t.ban_id)','t.ending_reason IS DISTINCT FROM ''APPEAL_ACCEPTED'''),
    ('server_ban_appeals','appeal_id','statement','APPEAL','statement','laslog.ban_text_until(t.ban_id)','t.state<>''SUBMITTED'''),
    ('server_ban_appeals','appeal_id','note','APPEAL','note','laslog.ban_text_until(t.ban_id)','t.state<>''SUBMITTED'''),
    ('server_lifecycle_changes','event_id','reason','SERVER_LIFECYCLE','reason','t.retain_until','true'),
    ('server_administrator_changes','event_id','reason','SERVER_ROLE_CHANGE','reason','t.retain_until','t.actor_kind=''HUMAN'''),
    ('visitor_assignment_changes','event_id','reason','VISITOR_CHANGE','reason','t.retain_until','t.actor_subject IS NOT NULL'),
    ('platform_access_changes','event_id','reason','PLATFORM_ACCESS_CHANGE','reason','t.retain_until','true'),
    ('server_deletion_changes','event_id','reason','SERVER_DELETION_CHANGE','reason','t.retain_until','true'),
    ('whitelist_cooldown_overrides','override_id','reason','COOLDOWN_OVERRIDE','reason','(t.ended_at AT TIME ZONE ''UTC''+interval ''2 years'') AT TIME ZONE ''UTC''','true'),
    ('whitelist_submission_receipts','application_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('whitelist_direct_grant_receipts','entitlement_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_ban_receipts','ban_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_appeal_receipts','appeal_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('invitation_issue_receipts','invitation_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true'),
    ('server_creation_receipts','server_id','fingerprint','RECEIPT','fingerprint','t.expires_at','true')
$$;
CREATE TABLE laslog.business_text_context(transaction_id bigint NOT NULL,relation_name text NOT NULL,field_name text NOT NULL,record_id uuid NOT NULL,PRIMARY KEY(transaction_id,relation_name,field_name,record_id));
REVOKE ALL ON laslog.business_text_context FROM PUBLIC;
CREATE FUNCTION laslog.business_text_change_allowed(relation text,row_data jsonb) RETURNS boolean LANGUAGE sql STABLE SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
    SELECT EXISTS(SELECT 1 FROM laslog.business_text_context c JOIN laslog.business_text_catalogue() s USING(relation_name,field_name)
        WHERE c.transaction_id=txid_current() AND c.relation_name=relation AND c.record_id::text=row_data->>s.id_column)
$$;
DO $$ DECLARE spec record; constraint_row record; definition text; trigger_row record; required boolean; query text=''; BEGIN
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        EXECUTE format('ALTER TABLE laslog.%I ADD COLUMN %I boolean NOT NULL DEFAULT false',spec.relation_name,spec.field_name||'_erased');
        SELECT attnotnull INTO required FROM pg_attribute WHERE attrelid=format('laslog.%I',spec.relation_name)::regclass AND attname=spec.field_name;
        EXECUTE format('ALTER TABLE laslog.%I ALTER COLUMN %I DROP NOT NULL',spec.relation_name,spec.field_name);
        FOR constraint_row IN SELECT conname,pg_get_constraintdef(oid) definition FROM pg_constraint WHERE conrelid=format('laslog.%I',spec.relation_name)::regclass AND contype='c' LOOP
            IF constraint_row.definition ~ format('\m%s\M IS NOT NULL',spec.field_name) THEN
                definition=regexp_replace(constraint_row.definition,format('\m%s\M IS NOT NULL',spec.field_name),format('(%I IS NOT NULL OR %I)',spec.field_name,spec.field_name||'_erased'),'g');
                EXECUTE format('ALTER TABLE laslog.%I DROP CONSTRAINT %I',spec.relation_name,constraint_row.conname);
                EXECUTE format('ALTER TABLE laslog.%I ADD CONSTRAINT %I %s',spec.relation_name,constraint_row.conname,definition);
            END IF;
        END LOOP;
        IF required THEN EXECUTE format('ALTER TABLE laslog.%I ADD CHECK(%I IS NOT NULL OR %I)',spec.relation_name,spec.field_name,spec.field_name||'_erased'); END IF;
        -- Originally optional null stays optional, but a wiped field is always null.
        EXECUTE format('ALTER TABLE laslog.%I ADD CHECK(NOT %I OR %I IS NULL)',spec.relation_name,spec.field_name||'_erased',spec.field_name);
        IF query<>'' THEN query=query||' UNION ALL '; END IF;
        query=query||format('SELECT %L::text relation_name,%L::text id_column,%L::text field_name,%L::text resource_kind,%L::text public_field,t.%I record_id,t.ctid::text row_token,(%s)::timestamptz expires_at,t.%I IS NOT NULL has_text,t.%I erased FROM laslog.%I t WHERE (%s) OR t.%I',
            spec.relation_name,spec.id_column,spec.field_name,spec.resource_kind,spec.public_field,spec.id_column,spec.deadline_sql,spec.field_name,spec.field_name||'_erased',spec.relation_name,spec.filter_sql,spec.field_name||'_erased');
    END LOOP;
    EXECUTE 'CREATE VIEW laslog.business_text_fields AS '||query;
    FOR trigger_row IN SELECT t.tgname,t.tgrelid,r.relname FROM pg_trigger t JOIN pg_class r ON r.oid=t.tgrelid JOIN pg_namespace n ON n.oid=r.relnamespace
        WHERE n.nspname='laslog' AND NOT t.tgisinternal AND (t.tgtype::int & 2)=2 AND (t.tgtype::int & 8)=8
            AND r.relname IN(SELECT relation_name FROM laslog.business_text_catalogue()) LOOP
        definition=pg_get_triggerdef((SELECT oid FROM pg_trigger WHERE tgrelid=trigger_row.tgrelid AND tgname=trigger_row.tgname));
        EXECUTE format('DROP TRIGGER %I ON %s',trigger_row.tgname,trigger_row.tgrelid::regclass);
        -- Retain the exact original event set, function and N root predicate.
        IF position(' WHEN (' IN definition)>0 THEN
            definition=replace(definition,' WHEN (',format(' WHEN (NOT laslog.business_text_change_allowed(%L,to_jsonb(OLD)) AND ',trigger_row.relname));
        ELSE
            definition=replace(definition,' FOR EACH ROW ',format(' FOR EACH ROW WHEN (NOT laslog.business_text_change_allowed(%L,to_jsonb(OLD))) ',trigger_row.relname));
        END IF;
        EXECUTE definition;
    END LOOP;
END $$;

CREATE FUNCTION laslog.protect_business_text_flags() RETURNS trigger LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE spec record; old_data jsonb; new_data jsonb; stripped_old jsonb; stripped_new jsonb; controlled boolean; field_allowed boolean;
BEGIN
    IF TG_OP='DELETE' THEN
        IF laslog.business_text_change_allowed(TG_TABLE_NAME,to_jsonb(OLD)) THEN RAISE EXCEPTION 'Text erasure cannot delete business facts'; END IF;
        IF EXISTS(SELECT 1 FROM laslog.business_text_catalogue() WHERE relation_name=TG_TABLE_NAME AND resource_kind='RECEIPT') AND NOT laslog.server_purge_allowed(to_jsonb(OLD)) THEN RAISE EXCEPTION 'Idempotency tombstones cannot be removed'; END IF;
        RETURN OLD;
    END IF;
    new_data=to_jsonb(NEW);IF TG_OP='UPDATE' THEN old_data=to_jsonb(OLD);END IF;
    controlled=TG_OP='UPDATE' AND laslog.business_text_change_allowed(TG_TABLE_NAME,old_data);
    IF TG_OP='UPDATE' AND NOT controlled AND EXISTS(SELECT 1 FROM laslog.business_text_catalogue() WHERE relation_name=TG_TABLE_NAME AND resource_kind='RECEIPT') THEN RAISE EXCEPTION 'Idempotency outcomes are immutable'; END IF;
    stripped_old=old_data;stripped_new=new_data;
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() WHERE relation_name=TG_TABLE_NAME LOOP
        IF TG_OP='INSERT' AND (new_data->>(spec.field_name||'_erased'))::boolean THEN RAISE EXCEPTION 'Erasure flags cannot be inserted'; END IF;
        IF TG_OP='UPDATE' THEN
            SELECT EXISTS(SELECT 1 FROM laslog.business_text_context c WHERE c.transaction_id=txid_current() AND c.relation_name=TG_TABLE_NAME AND c.field_name=spec.field_name AND c.record_id::text=old_data->>spec.id_column) INTO field_allowed;
            IF (old_data->>(spec.field_name||'_erased'))::boolean AND (NOT (new_data->>(spec.field_name||'_erased'))::boolean OR new_data->>spec.field_name IS NOT NULL) THEN RAISE EXCEPTION 'Erased text cannot revive'; END IF;
            IF old_data->(spec.field_name||'_erased') IS DISTINCT FROM new_data->(spec.field_name||'_erased') AND NOT field_allowed THEN RAISE EXCEPTION 'Controlled erasure required'; END IF;
            IF controlled AND (old_data->spec.field_name IS DISTINCT FROM new_data->spec.field_name OR old_data->(spec.field_name||'_erased') IS DISTINCT FROM new_data->(spec.field_name||'_erased'))
                AND (NOT field_allowed OR old_data->>spec.field_name IS NULL OR new_data->>spec.field_name IS NOT NULL OR NOT (new_data->>(spec.field_name||'_erased'))::boolean) THEN RAISE EXCEPTION 'Only exact field erasure allowed'; END IF;
        END IF;
        stripped_old=stripped_old-spec.field_name-(spec.field_name||'_erased');stripped_new=stripped_new-spec.field_name-(spec.field_name||'_erased');
    END LOOP;
    IF controlled AND stripped_old IS DISTINCT FROM stripped_new THEN RAISE EXCEPTION 'Text erasure cannot alter business facts'; END IF;
    RETURN NEW;
END $$;
DO $$ DECLARE relation text; BEGIN
    FOR relation IN SELECT DISTINCT relation_name FROM laslog.business_text_catalogue() LOOP
        EXECUTE format('CREATE TRIGGER business_text_flags BEFORE INSERT OR UPDATE OR DELETE ON laslog.%I FOR EACH ROW EXECUTE FUNCTION laslog.protect_business_text_flags()',relation);
    END LOOP;
END $$;

CREATE FUNCTION laslog.purge_business_text(at_time timestamptz,batch integer) RETURNS integer LANGUAGE plpgsql SECURITY DEFINER SET search_path=pg_catalog,laslog AS $$
DECLARE spec record; ids tid[]; records uuid[]; changed integer; total integer=0;
BEGIN
    IF batch<1 OR batch>100 OR at_time IS NULL THEN RAISE EXCEPTION 'Invalid business text batch'; END IF;
    PERFORM 1 FROM laslog.platform_authority_gate WHERE singleton FOR UPDATE;IF NOT FOUND THEN RAISE EXCEPTION 'Missing business text gate'; END IF;
    FOR spec IN SELECT * FROM laslog.business_text_catalogue() LOOP
        EXECUTE format('SELECT array_agg(row_tid),array_agg(record_id) FROM(SELECT t.ctid row_tid,t.%I record_id FROM laslog.%I t WHERE t.%I IS NOT NULL AND EXISTS(SELECT 1 FROM laslog.business_text_fields f WHERE f.relation_name=%L AND f.field_name=%L AND f.row_token=t.ctid::text AND f.expires_at<=$1) ORDER BY t.%I,t.ctid LIMIT $2 FOR UPDATE OF t SKIP LOCKED) selected',spec.id_column,spec.relation_name,spec.field_name,spec.relation_name,spec.field_name,spec.id_column) INTO ids,records USING at_time,batch;
        INSERT INTO laslog.business_text_context SELECT txid_current(),spec.relation_name,spec.field_name,id FROM unnest(records) id ON CONFLICT DO NOTHING;
        EXECUTE format('UPDATE laslog.%I SET %I=NULL,%I=true WHERE ctid=ANY($1)',spec.relation_name,spec.field_name,spec.field_name||'_erased') USING ids;
        GET DIAGNOSTICS changed=ROW_COUNT;IF changed<>COALESCE(cardinality(ids),0) THEN RAISE EXCEPTION 'Incomplete business text erasure'; END IF;total=total+changed;
    END LOOP;
    DELETE FROM laslog.business_text_context WHERE transaction_id=txid_current();RETURN total;
END $$;
