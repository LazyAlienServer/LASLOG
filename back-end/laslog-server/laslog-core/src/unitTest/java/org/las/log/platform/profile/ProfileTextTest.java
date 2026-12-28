package org.las.log.platform.profile;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;

class ProfileTextTest {
    @Test
    void normalizesOptionalUnicodeWhitespaceAndBiographyLineEndings() {
        assertThat(ProfileText.normalize(null, 64, false)).isNull();
        assertThat(ProfileText.normalize("\u2003\u00a0", 64, false)).isNull();
        assertThat(ProfileText.normalize("\u2003LAS 名字\u00a0", 64, false)).isEqualTo("LAS 名字");
        assertThat(ProfileText.normalize("first\r\nsecond\rthird", 500, true))
                .isEqualTo("first\nsecond\nthird");
    }

    @Test
    void limitsCodePointsWithoutSplittingSupplementaryCharacters() {
        assertThat(ProfileText.normalize("😀".repeat(64), 64, false)).hasSize(128);
        assertThatThrownBy(() -> ProfileText.normalize("😀".repeat(65), 64, false))
                .isInstanceOf(ApiException.class);
        assertThat(ProfileText.normalize("界".repeat(500), 500, true)).hasSize(500);
        assertThatThrownBy(() -> ProfileText.normalize("界".repeat(501), 500, true))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsUnpairedSurrogatesControlsAndExcessiveProcessingButStoresMarkupAsPlainText() {
        for (String value :
                new String[] {
                    "a\u0000b", "a\uD800", "a\uDC00", "name\nline", "name\tpart", "x".repeat(4097)
                })
            assertThatThrownBy(() -> ProfileText.normalize(value, 64, false))
                    .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> ProfileText.normalize("bio\tpart", 500, true))
                .isInstanceOf(ApiException.class);
        assertThat(ProfileText.normalize("<script>not code</script>", 500, true))
                .isEqualTo("<script>not code</script>");
    }
}
