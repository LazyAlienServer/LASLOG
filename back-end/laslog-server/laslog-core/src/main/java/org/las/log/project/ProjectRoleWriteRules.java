package org.las.log.project;

import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.project.ProjectRoleService.AssignmentCommand;
import org.las.log.project.ProjectRoleService.Guard;

/** Canonical role write inputs only. Actor and target authorization belong to each workflow. */
final class ProjectRoleWriteRules {
    private ProjectRoleWriteRules() {}

    static Guard assignmentCommand(AssignmentCommand command) {
        if (command == null || command.principalId() == null) invalid();
        Guard guard =
                new Guard(
                        command.confirmed(),
                        command.managementVersion(),
                        command.ownerSetVersion());
        validate(guard);
        return guard;
    }

    static void validate(Guard guard) {
        if (guard == null
                || !guard.confirmed()
                || !decimal(guard.managementVersion())
                || !decimal(guard.ownerSetVersion())) invalid();
    }

    static void validKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{8,128}")) invalid();
    }

    private static boolean decimal(String value) {
        if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) return false;
        try {
            return Long.parseLong(value) >= 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    private static void invalid() {
        throw new ApiException(ApiErrorCode.INVALID_REQUEST);
    }
}
