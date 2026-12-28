package org.las.log.platform.governance;

/** Serialized authority revisions in the caller's transaction, including scheduled cleanup. */
public interface AuthorityRevision {
    record Gate(boolean initialized, long revision) {}

    Gate lockGate();

    int advanceGate();
}
