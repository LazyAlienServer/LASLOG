-- Record per-browser persistent cookie preference for local login sessions (browser-side persistence only; process restarts still follow ADR-0024).
ALTER TABLE laslog.local_login_sessions
    ADD COLUMN persistent boolean NOT NULL DEFAULT false;
