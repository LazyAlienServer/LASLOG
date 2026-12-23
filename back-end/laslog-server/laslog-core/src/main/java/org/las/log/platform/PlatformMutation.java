package org.las.log.platform;

/** Capabilities for commands that must lock authority and record evidence in one unit of work. */
public interface PlatformMutation extends BrowserGate, PlatformJournal {}
