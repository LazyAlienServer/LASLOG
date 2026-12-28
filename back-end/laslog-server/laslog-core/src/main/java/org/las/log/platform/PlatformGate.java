package org.las.log.platform;

/** Locks the authority gate in the caller's transaction, before subordinate authority rows. */
public interface PlatformGate {
    boolean shareGate();

    boolean exclusiveGate();
}
