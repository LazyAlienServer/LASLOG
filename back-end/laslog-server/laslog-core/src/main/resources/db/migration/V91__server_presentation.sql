ALTER TABLE laslog.managed_servers
    ADD COLUMN connection_address_override text CHECK (length(connection_address_override) BETWEEN 1 AND 261),
    ADD COLUMN display_fields jsonb NOT NULL DEFAULT '[]'::jsonb
        CHECK (CASE WHEN jsonb_typeof(display_fields) = 'array' THEN jsonb_array_length(display_fields) <= 6 ELSE false END);
