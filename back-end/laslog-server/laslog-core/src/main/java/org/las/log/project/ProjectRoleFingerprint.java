package org.las.log.project;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import org.las.log.project.ProjectRoleInterventionService.Intervention;
import org.las.log.project.ProjectRoleService.AssignmentCommand;
import org.las.log.project.ProjectRoleService.Guard;

/** Persisted idempotency keys use different field sequences but the same typed byte framing. */
final class ProjectRoleFingerprint {
    private ProjectRoleFingerprint() {}

    static List<String> assignment(AssignmentCommand command) {
        var expiry = command.expiresAt();
        return Arrays.asList(
                command.principalId().toString(),
                null, // Preserve the old administrator fingerprint's absent ordinary-role slot.
                expiry == null ? null : expiry.truncatedTo(ChronoUnit.MICROS).toString());
    }

    static String governance(
            UUID project,
            String action,
            UUID target,
            Guard guard,
            String expected,
            List<?> payload) {
        return digest(
                Arrays.asList(
                        project,
                        action,
                        target,
                        guard.managementVersion(),
                        guard.ownerSetVersion(),
                        expected,
                        payload));
    }

    static String intervention(
            UUID project,
            String action,
            UUID target,
            Guard guard,
            String match,
            Intervention intent,
            List<?> fields) {
        return digest(
                Arrays.asList(
                        "PROJECT_ROLE_INTERVENTION",
                        project,
                        action,
                        target,
                        guard,
                        match,
                        intent.context(),
                        intent.reason(),
                        fields));
    }

    static String digest(List<?> values) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            part(digest, values);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void part(MessageDigest digest, Object value) {
        if (value instanceof List<?> list) {
            digest.update((byte) 1);
            for (Object item : list) part(digest, item);
            digest.update((byte) 2);
        } else {
            digest.update((byte) (value == null ? 3 : 4));
            if (value != null) {
                byte[] bytes = value.toString().getBytes(StandardCharsets.UTF_8);
                int length = bytes.length;
                digest.update((byte) (length >>> 24));
                digest.update((byte) (length >>> 16));
                digest.update((byte) (length >>> 8));
                digest.update((byte) length);
                digest.update(bytes);
            }
        }
    }
}
