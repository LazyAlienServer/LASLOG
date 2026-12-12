package org.las.log.api;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ResourceVersionTest {

    @Test
    void parsesStrongListTagsWithoutTreatingWildcardOrWeakAsEditAuthority() {
        var version = new ResourceVersion(7);
        assertThatCode(() -> version.requireIfMatch("\"other,tag\", \"v7\"")).doesNotThrowAnyException();
        for (String header : new String[]{"*", "W/\"v7\"", "\"v8\""}) {
            assertThatThrownBy(() -> version.requireIfMatch(header)).isInstanceOf(ApiException.class)
                    .extracting(failure -> ((ApiException) failure).code()).isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
        }
        for (String header : new String[]{"", "v7", "\"v7\",", "junk \"v7\""}) {
            assertThatThrownBy(() -> version.requireIfMatch(header)).isInstanceOf(ApiException.class)
                    .extracting(failure -> ((ApiException) failure).code()).isEqualTo(ApiErrorCode.INVALID_REQUEST);
        }
    }
}
