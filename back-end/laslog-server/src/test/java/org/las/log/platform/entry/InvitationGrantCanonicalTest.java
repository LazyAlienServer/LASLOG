package org.las.log.platform.entry;

import static org.assertj.core.api.Assertions.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;

class InvitationGrantCanonicalTest {
    @Test void canonicalizesOrderAndMicrosecondDeadlineWithoutChangingScopeMeaning(){
        UUID server=UUID.randomUUID();UUID poll=UUID.randomUUID();var a=new InvitationGrant("server.content.read",server,null);var b=new InvitationGrant("poll.read",poll,Instant.parse("2026-12-31T00:00:00.123456789Z"));
        assertThat(InvitationGrantService.canonical(List.of(a,b))).isEqualTo(InvitationGrantService.canonical(List.of(b,a)));
        assertThat(InvitationGrantService.canonical(List.of(a,b)).getFirst().expiresAt()).isEqualTo(Instant.parse("2026-12-31T00:00:00.123456Z"));
    }
    @Test void unknownDuplicateNullAndUnboundedSnapshotsCannotAuthorize(){
        UUID id=UUID.randomUUID();var grant=new InvitationGrant("poll.read",id,null);
        assertThatThrownBy(()->InvitationGrantService.canonical(List.of(grant,grant))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->InvitationGrantService.canonical(List.of(new InvitationGrant("platform.administrator.manage",id,null)))).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->InvitationGrantService.canonical(null)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->InvitationGrantService.canonical(java.util.Collections.nCopies(11,grant))).isInstanceOf(ApiException.class);
    }
}
