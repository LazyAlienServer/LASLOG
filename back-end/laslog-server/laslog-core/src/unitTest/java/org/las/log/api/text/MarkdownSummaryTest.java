package org.las.log.api.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MarkdownSummaryTest {
    @Test
    void keepsProseAndOmitsProtectedReferencesAndNonProse() {
        assertThat(
                        MarkdownSummary.extract(
                                """
                # 车站 **设计**

                正文 [说明](https://example.invalid/token) ![private alt](https://example.invalid/img)
                [Private title](/api/v1/works/hidden) `private command` 结尾。

                ```text
                private block
                ```

                <div>private HTML block</div>
                """))
                .isEqualTo("车站 设计 正文 说明 结尾。");
        assertThat(MarkdownSummary.extract("![no text](image.png) `code`")).isNull();
    }

    @Test
    void boundsUnicodeWithoutBreakingACharacter() {
        assertThat(MarkdownSummary.extract("😀".repeat(241))).isEqualTo("😀".repeat(240));
    }
}
