-- Human reads use confirmed stored ownership/retained actual admission, never current UUID links or gateway scope.
CREATE INDEX gateway_connection_human_owner_page ON laslog.gateway_game_connections(principal_id,created_at DESC,connection_id DESC) WHERE confirmed_at IS NOT NULL;
CREATE INDEX gateway_admission_human_server_history ON laslog.gateway_admission_decisions(server_id,connection_id,issued_at DESC) WHERE decision='ALLOW';
CREATE INDEX platform_principal_picker_issuer ON laslog.platform_principals(issuer,principal_id);
