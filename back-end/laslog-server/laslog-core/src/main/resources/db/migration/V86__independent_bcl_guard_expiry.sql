-- Cleanup uses the original guard deadline, never the OAuth grant lifetime or the stream ACK.
CREATE INDEX independent_bcl_guard_expiry ON laslog.independent_bcl_sid_guards(revoked_until,issuer,recipient,sid);
