-- Decouple password reauthentication return paths from hardcoded UI route enums while preserving safe local UI path boundaries.
ALTER TABLE laslog.local_password_reauthentication
    ALTER COLUMN return_path TYPE varchar(256);

ALTER TABLE laslog.local_password_reauthentication
    DROP CONSTRAINT local_password_reauthentication_return_path_check;

ALTER TABLE laslog.local_password_reauthentication
    ADD CONSTRAINT local_password_reauthentication_return_path_check CHECK (
        char_length(return_path) BETWEEN 1 AND 256
        AND (
            return_path = '/'
            OR return_path ~ '^(/[A-Za-z0-9_-]+)+$'
        )
        AND return_path NOT IN ('/api', '/oauth2', '/login', '/logged-out', '/internal', '/actuator', '/minecraft-confirm')
        AND return_path NOT LIKE '/api/%'
        AND return_path NOT LIKE '/oauth2/%'
        AND return_path NOT LIKE '/login/%'
        AND return_path NOT LIKE '/logged-out/%'
        AND return_path NOT LIKE '/internal/%'
        AND return_path NOT LIKE '/actuator/%'
        AND return_path NOT LIKE '/minecraft-confirm/%'
    );
