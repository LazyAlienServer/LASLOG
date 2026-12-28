package org.las.log.project;

import static org.assertj.core.api.Assertions.*;
import static org.las.log.project.ProjectTaskQueries.Priority.HIGH;

import java.time.Instant;
import org.assertj.core.api.ThrowableAssert;
import org.junit.jupiter.api.Test;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.project.ProjectTaskCommands.TaskSpec;

class ProjectTaskSpecTest {
    @Test
    void markdownKeepsItsLineStructureAndDeadlinesRoundTripAtDatabasePrecision() {
        var value =
                new TaskSpec(
                        "  设计复核  ",
                        "First\r\n\r\n- **Second**",
                        HIGH,
                        null,
                        Instant.parse("2027-01-02T03:04:05.123456999Z"),
                        null);
        assertThat(value.title()).isEqualTo("设计复核");
        assertThat(value.description()).isEqualTo("First\n\n- **Second**");
        assertThat(value.deadline()).isEqualTo(Instant.parse("2027-01-02T03:04:05.123456Z"));
    }

    @Test
    void aNonemptyCapCannotBeZeroAndTaskTitlesCannotInjectLines() {
        invalid(() -> new TaskSpec("Cable", null, HIGH, null, null, 0));
        invalid(() -> new TaskSpec("Cable\nNext row", null, HIGH, null, null, null));
    }

    private static void invalid(ThrowableAssert.ThrowingCallable command) {
        assertThatThrownBy(command)
                .isInstanceOfSatisfying(
                        ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ApiErrorCode.INVALID_REQUEST));
    }
}
