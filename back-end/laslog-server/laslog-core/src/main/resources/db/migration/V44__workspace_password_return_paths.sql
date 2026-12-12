-- New UI routes are navigation only;password evidence stays bound to the same initiating login.
ALTER TABLE laslog.local_password_reauthentication DROP CONSTRAINT local_password_reauthentication_return_path_check;
ALTER TABLE laslog.local_password_reauthentication ADD CONSTRAINT local_password_reauthentication_return_path_check
    CHECK(return_path IN ('/','/workspace','/servers','/onboarding','/notifications','/setup',
        '/me/profile','/me/access','/me/security','/manage/servers','/admin/invitations','/admin/members',
        '/admin/administrators','/admin/visitor-access','/admin/gateways','/admin/operations','/admin/audit'));
