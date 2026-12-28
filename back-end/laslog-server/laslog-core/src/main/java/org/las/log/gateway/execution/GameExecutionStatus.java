package org.las.log.gateway.execution;

import org.las.log.api.*;

/** Cumulative scope status,not an operation receipt or an admission grant. */
public record GameExecutionStatus(String state, String pendingCommands, String appliedCommands) {
    public static GameExecutionStatus from(GameExecutionQuery.Counts row) {
        // Never turn an unresolvable historical owner into a clean subject result or expose
        // unrelated command counts to an exact holder/scoped manager.
        if (row == null || row.pending() < 0 || row.applied() < 0 || row.unattributed() != 0)
            throw new ApiException(ApiErrorCode.AUTHORIZATION_STATE_UNAVAILABLE);
        return new GameExecutionStatus(
                row.pending() > 0
                        ? "ENFORCEMENT_PENDING"
                        : row.applied() > 0 ? "APPLIED" : "NOT_REQUIRED",
                Long.toString(row.pending()),
                Long.toString(row.applied()));
    }

    /**
     * Missing historical ownership must not undo a new restriction. Its HTTP outcome uses only the
     * conservative pending header;explicit subject inspection still fails unavailable.
     */
    public static GameExecutionStatus forMutation(GameExecutionQuery.Counts row) {
        if (row != null && row.unattributed() > 0 && row.pending() >= 0 && row.applied() >= 0)
            return new GameExecutionStatus(
                    "ENFORCEMENT_PENDING",
                    Long.toString(row.pending()),
                    Long.toString(row.applied()));
        return from(row);
    }

    public record Outcome<T>(T data, GameExecutionStatus execution) {}
}
