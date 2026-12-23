package org.las.log.project;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.las.log.api.ApiErrorCode;
import org.las.log.api.ApiException;
import org.las.log.project.ProjectRoleService.AssignmentCommand;
import org.las.log.project.ProjectRoleService.Guard;
import org.las.log.project.ProjectRoleService.RoleCommand;
import org.las.log.server.ServerText;

/** Canonical role write inputs only. Actor and target authorization belong to each workflow. */
final class ProjectRoleWriteRules {
    static final Set<String> WORK_CAPABILITIES =
            Set.of(
                    "project.work.create",
                    "project.work.edit",
                    "project.work.publish",
                    "project.work.archive",
                    "project.work.attribution.manage",
                    "project.work.draft.delete");
    static final Set<String> ADMINISTRATOR_CAPABILITIES =
            Set.of(
                    "project.announcement.manage",
                    "project.poll.manage",
                    "project.member.manage",
                    "project.role_assignment.manage",
                    "project.profile.update",
                    "project.work.create",
                    "project.work.edit",
                    "project.work.publish",
                    "project.work.archive",
                    "project.work.attribution.manage",
                    "project.work.draft.delete");

    private ProjectRoleWriteRules() {}

    static String roleName(String value) {
        return ServerText.text(value, 64, true, false);
    }

    static List<String> capabilities(List<String> values, boolean administrator) {
        Set<String> allowed = administrator ? ADMINISTRATOR_CAPABILITIES : WORK_CAPABILITIES;
        if (values == null || values.size() > allowed.size()) invalid();
        var seen = new HashSet<String>();
        for (String value : values) {
            if (value == null || !allowed.contains(value) || !seen.add(value)) invalid();
        }
        return values.stream().sorted().toList();
    }

    static Guard guard(RoleCommand command) {
        if (command == null) invalid();
        return new Guard(
                command.confirmed(), command.managementVersion(), command.ownerSetVersion());
    }

    static Guard assignmentCommand(AssignmentCommand command, boolean administrator) {
        if (command == null
                || command.principalId() == null
                || (administrator ? command.roleId() != null : command.roleId() == null)) invalid();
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
