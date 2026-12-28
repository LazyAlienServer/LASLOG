package org.las.log.server;

import java.util.*;
import java.util.stream.Stream;
import org.las.log.api.*;
import org.las.log.platform.retention.BusinessTextProjection;
import org.las.log.server.EntitlementGovernanceService.*;
import org.las.log.server.infrastructure.EntitlementGovernanceMapper;
import org.las.log.server.infrastructure.MemberInvitationMapper;
import org.las.log.server.infrastructure.WhitelistReviewMapper;

/** Same redacted representation for authorized history, detail and conditional writes. */
final class EntitlementDetails {
    private final EntitlementGovernanceMapper mapper;
    private final MemberInvitationMapper invitations;
    private final BusinessTextProjection text;

    EntitlementDetails(
            EntitlementGovernanceMapper mapper,
            MemberInvitationMapper invitations,
            BusinessTextProjection text) {
        this.mapper = mapper;
        this.invitations = Objects.requireNonNull(invitations);
        this.text = text;
    }

    List<Extension> extensions(UUID id) {
        return mapper.extensions(id).stream()
                .map(
                        row -> {
                            boolean hidden =
                                    text.hidden(
                                            row.reasonExpiresAt(),
                                            row.reason() != null,
                                            row.reasonErased());
                            return new Extension(
                                    row.extensionId(),
                                    Long.toString(row.revision()),
                                    row.actorPrincipalId(),
                                    row.previousExpiresAt(),
                                    row.expiresAt(),
                                    hidden ? null : row.reason(),
                                    row.extendedAt(),
                                    hidden);
                        })
                .toList();
    }

    List<String> expired(WhitelistReviewMapper.Entitlement row) {
        return expired(
                row,
                row.source().equals("MEMBER_INVITATION")
                        ? invitations.attribution(row.id())
                        : null);
    }

    private List<String> expired(
            WhitelistReviewMapper.Entitlement row, MemberInvitationMapper.Attribution source) {
        var fields = text.fields("ENTITLEMENT", row.id());
        if (!row.source().equals("MEMBER_INVITATION")) return fields;
        if (source == null) unavailable();
        if (!text.fields("MEMBER_INVITATION", source.invitationId()).contains("reason"))
            return fields;
        return Stream.concat(fields.stream(), Stream.of("invitation.reason")).sorted().toList();
    }

    Detail view(WhitelistReviewMapper.Entitlement row) {
        if (row == null) unavailable();
        var grant = mapper.grant(row.id());
        var ending = mapper.ending(row.id());
        if (row.source().equals("DIRECT_GRANT") && grant == null) unavailable();
        if (Set.of("ADMINISTRATIVE_REMOVAL", "VOLUNTARY_SURRENDER").contains(row.state())
                && ending == null) unavailable();
        var source = invitations.attribution(row.id());
        if (row.source().equals("MEMBER_INVITATION") != (source != null)) unavailable();
        var expired = expired(row, source);
        return new Detail(
                row.id(),
                row.serverId(),
                row.principalId(),
                row.applicationId(),
                row.source(),
                row.state(),
                Long.toString(row.revision()),
                row.createdAt(),
                row.expiresAt(),
                row.endedAt(),
                grant == null
                        ? null
                        : new Grant(
                                grant.grantorPrincipalId(),
                                expired.contains("grant.reason") ? null : grant.reason(),
                                grant.selfGrant(),
                                grant.grantedAt()),
                ending == null
                        ? null
                        : new Ending(
                                ending.actorPrincipalId(),
                                ending.action(),
                                expired.contains("ending.reason") ? null : ending.reason(),
                                ending.endedAt(),
                                ending.emailStatus()),
                row.eligibility(),
                source == null
                        ? null
                        : new Invitation(
                                source.invitationId(),
                                source.issuerPrincipalId(),
                                expired.contains("invitation.reason") ? null : source.reason(),
                                source.rulesId(),
                                Long.toString(source.rulesVersion()),
                                source.grantedAt()),
                expired);
    }

    private static void unavailable() {
        throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
    }
}
