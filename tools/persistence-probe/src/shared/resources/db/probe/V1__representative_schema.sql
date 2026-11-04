CREATE SCHEMA probe;
CREATE TYPE probe.visibility AS ENUM ('MEMBER_VISIBLE', 'PROJECT_PRIVATE');

CREATE TABLE probe.principals (
    id uuid PRIMARY KEY,
    platform_member boolean NOT NULL,
    platform_admin boolean NOT NULL DEFAULT false,
    suspended boolean NOT NULL DEFAULT false
);
CREATE TABLE probe.projects (
    id uuid PRIMARY KEY,
    name text NOT NULL,
    visibility probe.visibility NOT NULL,
    lifecycle text NOT NULL CHECK (lifecycle IN ('ACTIVE', 'ARCHIVED', 'SUSPENDED')),
    visitor_admission boolean NOT NULL,
    version bigint NOT NULL CHECK (version >= 0),
    changed_at timestamptz NOT NULL,
    expires_at timestamptz,
    metadata jsonb NOT NULL
);
CREATE TABLE probe.project_members (
    project_id uuid NOT NULL REFERENCES probe.projects(id),
    principal_id uuid NOT NULL REFERENCES probe.principals(id),
    active boolean NOT NULL,
    PRIMARY KEY (project_id, principal_id)
);
CREATE TABLE probe.visitor_grants (
    id uuid PRIMARY KEY,
    project_id uuid NOT NULL REFERENCES probe.projects(id),
    principal_id uuid NOT NULL REFERENCES probe.principals(id),
    valid_until timestamptz,
    revoked boolean NOT NULL DEFAULT false
);
CREATE TABLE probe.applications (
    id uuid PRIMARY KEY,
    server_id uuid NOT NULL,
    applicant_id uuid NOT NULL REFERENCES probe.principals(id),
    state text NOT NULL,
    statement text NOT NULL,
    review_note text,
    restricted_evidence text NOT NULL
);
CREATE TABLE probe.server_admins (
    server_id uuid NOT NULL,
    principal_id uuid NOT NULL REFERENCES probe.principals(id),
    active boolean NOT NULL,
    PRIMARY KEY (server_id, principal_id)
);
CREATE TABLE probe.invitations (
    id uuid PRIMARY KEY,
    capacity integer NOT NULL CHECK (capacity > 0),
    redeemed integer NOT NULL DEFAULT 0 CHECK (redeemed >= 0 AND redeemed <= capacity),
    expires_at timestamptz NOT NULL
);
CREATE TABLE probe.redemptions (
    id uuid PRIMARY KEY,
    invitation_id uuid NOT NULL REFERENCES probe.invitations(id),
    principal_id uuid NOT NULL REFERENCES probe.principals(id),
    UNIQUE (invitation_id, principal_id)
);
CREATE TABLE probe.identity_links (
    id uuid PRIMARY KEY,
    mode text NOT NULL CHECK (mode IN ('PREMIUM', 'OFFLINE')),
    minecraft_uuid uuid NOT NULL,
    owner_id uuid NOT NULL REFERENCES probe.principals(id),
    active boolean NOT NULL DEFAULT true
);
CREATE UNIQUE INDEX single_active_owner ON probe.identity_links(mode, minecraft_uuid) WHERE active;
CREATE TABLE probe.audit (
    id uuid PRIMARY KEY,
    operation text NOT NULL,
    target_id uuid NOT NULL
);
CREATE TABLE probe.outbox (
    id uuid PRIMARY KEY,
    operation text NOT NULL,
    target_id uuid NOT NULL,
    state text NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING', 'CLAIMED'))
);
