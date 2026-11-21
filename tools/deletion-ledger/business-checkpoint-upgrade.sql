-- Parent integration fragment for the one T09 business migration; not an independent migration.
-- Preserve the existing ledger UUID/global sequence rather than creating a project-only lane.
ALTER TABLE laslog.server_suppression_checkpoint RENAME TO suppression_checkpoint;
