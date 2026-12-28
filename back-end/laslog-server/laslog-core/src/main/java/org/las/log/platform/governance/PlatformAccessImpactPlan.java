package org.las.log.platform.governance;

import java.util.List;
import org.las.log.platform.governance.infrastructure.GovernanceMapper.Profile;

/** Canonical target effects shared by the preview and the guarded access change. */
record PlatformAccessImpactPlan(
        List<PlatformResponsibilityParticipant.Impact> impacts, String digest) {
    static PlatformAccessImpactPlan preview(
            PlatformAccessAction action,
            long revision,
            Profile target,
            PlatformResponsibilityRegistry responsibilities) {
        var impacts =
                new java.util.ArrayList<PlatformResponsibilityParticipant.Impact>(
                        responsibilities.preview(target.id(), action));
        if (action == PlatformAccessAction.DEMOTE) {
            if (target.member())
                impacts.add(
                        new PlatformResponsibilityParticipant.Impact(
                                "platform",
                                target.id(),
                                "END_MEMBERSHIP",
                                Long.toString(target.revision())));
            if (target.administrator())
                impacts.add(
                        new PlatformResponsibilityParticipant.Impact(
                                "platform",
                                target.id(),
                                "REVOKE_PLATFORM_ADMINISTRATOR",
                                Long.toString(target.revision())));
        } else if (action == PlatformAccessAction.SUSPEND && !target.suspended())
            impacts.add(
                    new PlatformResponsibilityParticipant.Impact(
                            "platform",
                            target.id(),
                            "BLOCK_PROTECTED_ACCESS",
                            Long.toString(target.revision())));
        else if (action == PlatformAccessAction.RESTORE_ACCESS && target.suspended())
            impacts.add(
                    new PlatformResponsibilityParticipant.Impact(
                            "platform",
                            target.id(),
                            "RESTORE_PROTECTED_ACCESS",
                            Long.toString(target.revision())));
        var ordered =
                impacts.stream()
                        .sorted(
                                java.util.Comparator.comparing(
                                                PlatformResponsibilityParticipant.Impact::domain)
                                        .thenComparing(i -> i.resourceId().toString())
                                        .thenComparing(
                                                PlatformResponsibilityParticipant.Impact::effect))
                        .toList();
        String canonical =
                action.name()
                        + "|"
                        + revision
                        + "|"
                        + target.id()
                        + "|"
                        + target.issuer()
                        + "|"
                        + target.subject()
                        + "|"
                        + target.revision()
                        + "|"
                        + target.member()
                        + "|"
                        + target.suspended()
                        + "|"
                        + target.administrator()
                        + "|domains="
                        + String.join(",", responsibilities.domains())
                        + ordered.stream()
                                .map(
                                        i ->
                                                "|"
                                                        + i.domain()
                                                        + ":"
                                                        + i.resourceId()
                                                        + ":"
                                                        + i.effect()
                                                        + ":"
                                                        + i.version())
                                .collect(java.util.stream.Collectors.joining());
        String digest;
        try {
            digest =
                    java.util.HexFormat.of()
                            .formatHex(
                                    java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(
                                                    canonical.getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException();
        }
        return new PlatformAccessImpactPlan(ordered, digest);
    }
}
