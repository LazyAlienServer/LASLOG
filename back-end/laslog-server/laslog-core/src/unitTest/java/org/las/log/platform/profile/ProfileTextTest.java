package org.las.log.platform.profile;

import static org.assertj.core.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiException;

class ProfileTextTest {
    @Test void normalizesOptionalUnicodeWhitespaceAndBiographyLineEndings() {
        assertThat(PlatformProfileService.text(null,64,false)).isNull();
        assertThat(PlatformProfileService.text("\u2003\u00a0",64,false)).isNull();
        assertThat(PlatformProfileService.text("\u2003LAS 名字\u00a0",64,false)).isEqualTo("LAS 名字");
        assertThat(PlatformProfileService.text("first\r\nsecond\rthird",500,true)).isEqualTo("first\nsecond\nthird");
    }
    @Test void limitsCodePointsWithoutSplittingSupplementaryCharacters() {
        assertThat(PlatformProfileService.text("😀".repeat(64),64,false)).hasSize(128);
        assertThatThrownBy(()->PlatformProfileService.text("😀".repeat(65),64,false)).isInstanceOf(ApiException.class);
        assertThat(PlatformProfileService.text("界".repeat(500),500,true)).hasSize(500);
        assertThatThrownBy(()->PlatformProfileService.text("界".repeat(501),500,true)).isInstanceOf(ApiException.class);
    }
    @Test void rejectsUnpairedSurrogatesControlsAndExcessiveProcessingButStoresMarkupAsPlainText() {
        for(String value:new String[]{"a\u0000b","a\uD800","a\uDC00","name\nline","name\tpart","x".repeat(4097)})
            assertThatThrownBy(()->PlatformProfileService.text(value,64,false)).isInstanceOf(ApiException.class);
        assertThatThrownBy(()->PlatformProfileService.text("bio\tpart",500,true)).isInstanceOf(ApiException.class);
        assertThat(PlatformProfileService.text("<script>not code</script>",500,true)).isEqualTo("<script>not code</script>");
    }
}
