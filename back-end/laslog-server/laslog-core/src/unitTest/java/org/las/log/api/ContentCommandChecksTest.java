package org.las.log.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import org.junit.jupiter.api.Test;

class ContentCommandChecksTest {
    @Test
    void fingerprintsRemainCompatibleWithStoredReceiptsAndPreserveFieldBoundaries() {
        assertThat(ContentCommandChecks.hash("é", null, ""))
                .isEqualTo("01830254dabb5cdd6564ca0190f64e9eca82e5c1853fffd892daf3d02e1052ce");
        assertThat(ContentCommandChecks.hash("a", "bc"))
                .isNotEqualTo(ContentCommandChecks.hash("ab", "c"));
        assertThat(ContentCommandChecks.hash("é", null, ""))
                .isNotEqualTo(ContentCommandChecks.hash("é", "", null));
    }

    @Test
    void aCurrentHeaderCannotAuthorizeAnEditWithAStaleBodyVersion() {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> ContentCommandChecks.version(7, 6, "\"v7\""))
                .extracting(ApiException::code)
                .isEqualTo(ApiErrorCode.PRECONDITION_FAILED);
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> ContentCommandChecks.version(7, 7, null))
                .extracting(ApiException::code)
                .isEqualTo(ApiErrorCode.PRECONDITION_REQUIRED);
    }
}
