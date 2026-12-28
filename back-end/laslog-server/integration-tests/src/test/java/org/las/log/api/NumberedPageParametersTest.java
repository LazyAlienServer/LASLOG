package org.las.log.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import org.junit.jupiter.api.Test;

class NumberedPageParametersTest {

    @Test
    void onlyAbsentValuesDefaultAndLargePagesUseLongOffsets() {
        assertThat(NumberedPageParameters.parse(null, null).offset()).isZero();
        assertThat(NumberedPageParameters.parse("2", null).offset()).isEqualTo(20);
        assertThat(NumberedPageParameters.parse("2147483647", "100").offset())
                .isEqualTo(214_748_364_600L);
    }

    @Test
    void rejectsNonCanonicalNumbersAndBoundsInsteadOfSilentlyDefaulting() {
        for (String value : List.of("", "0", "01", " 1", "+1", "-1", "１", "1.0", "2147483648")) {
            rejects(value, null);
            rejects(null, value);
        }
        rejects(null, "101");
    }

    private static void rejects(String page, String limit) {
        assertThatExceptionOfType(ApiException.class)
                .isThrownBy(() -> NumberedPageParameters.parse(page, limit))
                .satisfies(
                        exception ->
                                assertThat(exception.code())
                                        .isEqualTo(ApiErrorCode.VALIDATION_FAILED));
    }
}
