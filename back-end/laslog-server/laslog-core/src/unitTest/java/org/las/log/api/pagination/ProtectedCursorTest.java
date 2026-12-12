package org.las.log.api.pagination;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;
import org.las.log.identity.session.SecurityStateProperties;
import org.las.log.time.TimeAuthority;

class ProtectedCursorTest {
    @Test void cursorBindsCallerPurposeAndAbsoluteOriginalExpiryWithoutExposingInternalIds(){
        var wall=new AtomicReference<>(Instant.parse("2026-11-05T00:00:00Z"));var nanos=new AtomicLong();
        Clock source=new Clock(){public Instant instant(){return wall.get();}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}};
        var time=new TimeAuthority(source,nanos::get);var codec=new ProtectedCursor(new SecurityStateProperties(true,"fixture",Map.of("fixture","AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")),time);
        UUID login=UUID.randomUUID();var context=new ProtectedCursor.Context("BROWSER_SESSIONS",UUID.randomUUID(),login,UUID.randomUUID(),"SELF","","CREATED_DESC",1);
        var first=codec.first(context);String token=codec.next(context,first,"2026-11-04T00:00:00Z",UUID.randomUUID());
        assertThat(token).matches("[A-Za-z0-9_-]{1,2048}");assertThat(new String(Base64.getUrlDecoder().decode(token),java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain(login.toString());
        wall.updateAndGet(value->value.plusSeconds(299));nanos.addAndGet(Duration.ofSeconds(299).toNanos());var page=codec.read(context,token);String next=codec.next(context,page,"2026-11-03T00:00:00Z",UUID.randomUUID());
        assertThat(codec.read(context,next).expiresAt()).isEqualTo(first.expiresAt());
        var other=new ProtectedCursor.Context("MC_IDENTITIES",context.principal(),login,context.processGeneration(),"SELF","","CREATED_DESC",1);
        assertThatThrownBy(()->codec.read(other,token)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->codec.read(context,token.substring(0,token.length()-1)+(token.endsWith("A")?"B":"A"))).isInstanceOf(ApiException.class);
        wall.updateAndGet(value->value.plusSeconds(1));nanos.addAndGet(Duration.ofSeconds(1).toNanos());assertThatThrownBy(()->codec.read(context,next)).isInstanceOf(ApiException.class);
    }
}
