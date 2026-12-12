package org.las.log.identity.session;

/** Opaque at-rest material. Defensive copies prevent callers changing an accepted snapshot. */
public record EncryptedTokenSnapshot(String keyId, byte[] nonce, byte[] ciphertext) {
    public EncryptedTokenSnapshot {
        if (keyId == null || keyId.isBlank() || keyId.length() > 128 || nonce == null || nonce.length != 12
                || ciphertext == null || ciphertext.length < 17 || ciphertext.length > 262144) {
            throw new SecurityStateException();
        }
        nonce = nonce.clone();
        ciphertext = ciphertext.clone();
    }

    @Override public byte[] nonce() { return nonce.clone(); }
    @Override public byte[] ciphertext() { return ciphertext.clone(); }
    @Override public String toString() { return "EncryptedTokenSnapshot[REDACTED]"; }
}
